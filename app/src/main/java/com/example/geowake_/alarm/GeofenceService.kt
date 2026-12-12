package com.example.geowake_.alarm

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.geowake_.App
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.ReminderMode
import com.geowake.data.entity.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import kotlin.math.abs

/**
 * Следит за геозонами, пока приложение в фоне.
 *
 * Сервис получает координаты от GPS/сети, сравнивает расстояние до центров
 * активных геозон и запускает будильник при входе/выходе. Для напоминаний
 * «за 5 / 3 минуты» используется текущая скорость: чем быстрее движение,
 * тем раньше приходит предупреждение.
 */
class GeofenceService : Service(), LocationListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var locationManager: LocationManager
    private var alarms: List<AlarmEntity> = emptyList()
    private var receiverRegistered = false
    private var lastLocation: Location? = null

    private var refreshJob: Job? = null
    private var lastNotifiedCount = -1
    private var serviceStartedAt: Long = 0L
    private var lastGoodFixAt: Long = 0L
    private var gpsLossFired: Boolean = false
    /** Когда пользователь выключил геолокацию; 0 — локация включена. */
    private var locationDisabledAt: Long = 0L

    /** Переиспользуемые буферы: distanceBetween не создаёт массив на каждый вызов. */
    private val distanceBuffer = FloatArray(1)
    private val speedDistanceBuffer = FloatArray(1)

    /** Последняя точка для оценки скорости — в памяти, без записи в prefs каждые 5 с. */
    private data class SpeedSample(val lat: Double, val lon: Double, val time: Long)
    private val speedSamples = HashMap<Long, SpeedSample>()

    /** Показанные pre-alert'ы: чтобы не сканировать весь prefs на каждый фикс. */
    private val preAlertOffsets = HashMap<Long, MutableSet<Int>>()
    private val preAlertsLoadedIds = HashSet<Long>()

    private val prefs by lazy {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshAlarms()
            handler.postDelayed(this, REFRESH_INTERVAL_MILLIS)
        }
    }

    private val gpsWatchdogRunnable = object : Runnable {
        override fun run() {
            checkGpsLoss()
            handler.postDelayed(this, GPS_WATCHDOG_INTERVAL_MILLIS)
        }
    }

    /** Повторная проверка после выключения геолокации. */
    private val locationOffCheckRunnable = Runnable { checkGpsLoss() }

    override fun onCreate() {
        super.onCreate()
        AlarmNotifier.createChannels(this)
        locationManager = getSystemService(LocationManager::class.java)
        serviceStartedAt = System.currentTimeMillis()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == AlarmContract.ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            AlarmContract.NOTIFICATION_ID_GEOFENCE,
            AlarmNotifier.geofenceNotification(this, getString(com.example.geowake_.R.string.geo_notification_starting))
        )
        // startForeground затёр текст уведомления на «запускается» —
        // разрешаем refreshAlarms обновить его, даже если число будильников не изменилось.
        lastNotifiedCount = -1

        if (!hasLocationPermission()) {
            AlarmNotifier.show(
                this,
                AlarmContract.NOTIFICATION_ID_GEOFENCE,
                AlarmNotifier.geofenceNotification(
                    this,
                    getString(com.example.geowake_.R.string.geo_notification_no_permission)
                )
            )
            stopSelf()
            return START_NOT_STICKY
        }

        refreshAlarms()
        startLocationUpdates()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MILLIS)
        handler.removeCallbacks(gpsWatchdogRunnable)
        handler.postDelayed(gpsWatchdogRunnable, GPS_WATCHDOG_INTERVAL_MILLIS)
        // Если геолокация уже выключена, не ждём первого тика watchdog'а:
        // сразу запоминаем момент выключения и сработаем после короткой паузы.
        if (!isLocationEnabled()) {
            checkGpsLoss()
        }
        return START_STICKY
    }

    private fun refreshAlarms() {
        // Отменяем предыдущее обновление, чтобы результаты не гонялись друг с другом.
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val repository = (application as App).alarmRepository
            alarms = repository.getActiveByTypeOnce(ScheduleType.GEO)

            pruneCaches()

            updateNotification()
            if (alarms.isEmpty()) {
                stopSelf()
            } else {
                // Геолокацию могли выключить до того, как список загрузился.
                if (!isLocationEnabled()) checkGpsLoss()

                // Новый будильник мог появиться, пока сервис уже работал:
                // сразу проверяем его по последней известной точке.
                lastLocation?.let { location ->
                    val now = System.currentTimeMillis()
                    alarms.forEach { evaluateAlarm(it, location, now) }
                }
            }
        }
    }

    /** Убирает из кэшей данные будильников, которых больше нет. */
    private fun pruneCaches() {
        if (speedSamples.isEmpty() && preAlertOffsets.isEmpty()) return
        val ids = alarms.mapTo(HashSet(alarms.size)) { it.id }
        speedSamples.keys.retainAll(ids)
        preAlertOffsets.keys.retainAll(ids)
        preAlertsLoadedIds.retainAll(ids)
    }

    private fun updateNotification() {
        // Счётчик меняется редко — не перестраиваем уведомление каждую минуту.
        if (alarms.size == lastNotifiedCount) return
        lastNotifiedCount = alarms.size

        val text = if (alarms.isEmpty()) {
            getString(com.example.geowake_.R.string.geo_notification_none)
        } else {
            resources.getQuantityString(
                com.example.geowake_.R.plurals.geo_notification_count,
                alarms.size,
                alarms.size
            )
        }
        AlarmNotifier.show(
            this,
            AlarmContract.NOTIFICATION_ID_GEOFENCE,
            AlarmNotifier.geofenceNotification(this, text)
        )
    }

    private fun startLocationUpdates() {
        if (receiverRegistered) return

        val providers = activeProviders()

        if (providers.isEmpty()) {
            AlarmNotifier.show(
                this,
                AlarmContract.NOTIFICATION_ID_GEOFENCE,
                AlarmNotifier.geofenceNotification(
                    this,
                    getString(com.example.geowake_.R.string.geo_notification_no_provider)
                )
            )
            return
        }

        providers.forEach { provider ->
            try {
                locationManager.requestLocationUpdates(
                    provider,
                    LOCATION_INTERVAL_MILLIS,
                    LOCATION_MIN_DISTANCE_METERS,
                    this,
                    Looper.getMainLooper()
                )
                val last = locationManager.getLastKnownLocation(provider)
                if (last != null) {
                    onLocationChanged(last)
                }
                requestCurrentLocation(provider)
            } catch (e: SecurityException) {
                Log.w(TAG, "Нет разрешения на геолокацию для $provider", e)
            } catch (e: Exception) {
                Log.w(TAG, "Провайдер $provider недоступен", e)
            }
        }
        receiverRegistered = true

        // Дополнительные быстрые перепроверки: на некоторых устройствах первый
        // фикс приходит с задержкой, а пользователь может уже быть в зоне.
        scheduleQuickRecheck(2_000L)
        scheduleQuickRecheck(8_000L)
    }

    /**
     * Один агрегирующий провайдер вместо четырёх одновременных подписок:
     * FUSED уже объединяет GPS, Wi-Fi и датчики. Это заметно экономит батарею.
     * Если FUSED недоступен — берём GPS + сеть, PASSIVE только как запасной.
     */
    private fun activeProviders(): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            locationManager.hasProvider(LocationManager.FUSED_PROVIDER)
        ) {
            return listOf(LocationManager.FUSED_PROVIDER)
        }

        val providers = mutableListOf<String>()
        if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            providers += LocationManager.GPS_PROVIDER
        }
        if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            providers += LocationManager.NETWORK_PROVIDER
        }
        if (providers.isEmpty() &&
            locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)
        ) {
            providers += LocationManager.PASSIVE_PROVIDER
        }
        return providers
    }

    /** Запрашивает актуальную точку, не дожидаясь следующего пассивного обновления. */
    private fun requestCurrentLocation(provider: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val executor = Executor { command -> handler.post(command) }
                locationManager.getCurrentLocation(
                    provider,
                    CancellationSignal(),
                    executor
                ) { location ->
                    if (location != null) onLocationChanged(location)
                }
            } else {
                @Suppress("DEPRECATION")
                locationManager.requestSingleUpdate(provider, this, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось запросить текущую локацию у $provider", e)
        }
    }

    private fun scheduleQuickRecheck(delayMs: Long) {
        handler.postDelayed({
            val location = lastLocation ?: bestLastKnownLocation()
            if (location != null) {
                onLocationChanged(location)
            } else {
                // Если точки всё ещё нет, пробуем запросить ещё раз.
                val provider = activeProviders().firstOrNull() ?: return@postDelayed
                requestCurrentLocation(provider)
            }
        }, delayMs)
    }

    private fun bestLastKnownLocation(): Location? {
        return activeProviders()
            .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    override fun onLocationChanged(location: Location) {
        // Отбрасываем устаревшие фиксы, пришедшие после более свежих.
        if (location.time < (lastLocation?.time ?: Long.MIN_VALUE)) return

        val now = System.currentTimeMillis()
        // lastKnownLocation может быть старым (например, после перезагрузки).
        // По такому фиксу нельзя судить о текущем положении и переходах зоны.
        if (now - location.time > MAX_FIX_AGE_MILLIS) {
            if (!gpsLossFired) checkGpsLoss(now)
            return
        }

        lastLocation = location

        val accuracy = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE
        if (accuracy <= GOOD_ACCURACY_METERS) {
            lastGoodFixAt = now
            gpsLossFired = false
        } else {
            // Неточный фикс: проверяем, не пора ли сработать по защите GPS.
            checkGpsLoss(now)
        }

        if (alarms.isEmpty()) return

        alarms.forEach { alarm ->
            evaluateAlarm(alarm, location, now)
        }
    }

    private fun evaluateAlarm(alarm: AlarmEntity, location: Location, now: Long) {
        // Старый фикс не отражает текущее положение — переход не фиксируем.
        if (now - location.time > MAX_FIX_AGE_MILLIS) return
        if (!AlarmTimeCalculator.isDayAllowed(alarm, now)) return
        if (!AlarmTimeCalculator.isInTimeWindow(alarm, now)) return

        Location.distanceBetween(
            location.latitude,
            location.longitude,
            alarm.lat,
            alarm.lon,
            distanceBuffer
        )
        val distance = distanceBuffer[0]
        val inside = distance <= alarm.radius

        // Если граница зоны попадает в погрешность GPS, вход/выход не фиксируем:
        // один неточный фикс иначе может дать ложное срабатывание.
        // Фикс без accuracy тоже считаем непригодным для смены состояния.
        val accuracy = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE
        if (abs(distance - alarm.radius) <= accuracy) return
        val insideKey = keyInside(alarm.id)

        // Первое измерение запоминает состояние. Если будильник создан,
        // когда пользователь уже находится внутри зоны входа, условие
        // «я на месте» уже выполнено — срабатываем сразу, иначе такой
        // будильник не сработает никогда, пока не выйти и не вернуться.
        if (!prefs.contains(insideKey)) {
            val editor = prefs.edit().putBoolean(insideKey, inside)
            resetPreAlertsIfNeeded(alarm.id, distance, alarm.radius)
            var triggeredNow = false
            if (inside && alarm.triggerType == TriggerType.ENTER) {
                val cooldownKey = keyTriggered(alarm.id)
                val lastTriggered = prefs.getLong(cooldownKey, 0L)
                if (now - lastTriggered > TRIGGER_COOLDOWN_MILLIS) {
                    editor.putLong(cooldownKey, now)
                    AlarmLauncher.trigger(this, alarm, 0)
                    clearPreAlerts(alarm.id)
                    triggeredNow = true
                }
            }
            editor.apply()
            if (triggeredNow && alarm.deleteAfterTrigger) {
                clearAlarmState(applicationContext, alarm.id)
                alarms = alarms.filterNot { it.id == alarm.id }
                updateNotification()
            }
            return
        }

        val wasInside = prefs.getBoolean(insideKey, false)
        if (inside != wasInside) {
            val editor = prefs.edit()
                .putBoolean(insideKey, inside)
                .putBoolean(keyPre(alarm.id, -1), false)

            val matches = when (alarm.triggerType) {
                TriggerType.ENTER -> inside
                TriggerType.EXIT -> !inside
            }

            val cooldownKey = keyTriggered(alarm.id)
            val lastTriggered = prefs.getLong(cooldownKey, 0L)
            var triggeredNow = false
            if (matches && now - lastTriggered > TRIGGER_COOLDOWN_MILLIS) {
                editor.putLong(cooldownKey, now)
                AlarmLauncher.trigger(this, alarm, 0)
                clearPreAlerts(alarm.id)
                triggeredNow = true
            }
            editor.apply()
            if (triggeredNow && alarm.deleteAfterTrigger) {
                clearAlarmState(applicationContext, alarm.id)
                alarms = alarms.filterNot { it.id == alarm.id }
                updateNotification()
            }
        }

        if (!inside) {
            notifyApproach(alarm, distance, location, now)
        } else {
            clearPreAlerts(alarm.id)
        }
    }

    /**
     * Предупреждение о приближении: по ETA (в минутах) или по расстоянию.
     * ETA считается только по реальной скорости (GPS/перемещение), без угадывания.
     * Для режима "по времени" при достижении порога запускается будильник.
     */
    private fun notifyApproach(alarm: AlarmEntity, distance: Float, location: Location, now: Long) {
        if (alarm.triggerType != TriggerType.ENTER) return

        val outsideBy = distance - alarm.radius
        if (outsideBy <= 0f) {
            clearPreAlerts(alarm.id)
            return
        }

        when (alarm.reminderMode) {
            ReminderMode.DISTANCE -> notifyApproachByDistance(alarm, outsideBy)
            ReminderMode.TIME -> notifyApproachByEta(alarm, outsideBy, location, now)
        }
    }

    private fun notifyApproachByDistance(alarm: AlarmEntity, outsideBy: Float) {
        val thresholdMeters = alarm.reminderDistanceMeters.coerceIn(100, 10000).toFloat()
        val key = keyPre(alarm.id, thresholdMeters.toInt())
        val alreadyNotified = prefs.getBoolean(key, false)

        if (outsideBy <= thresholdMeters && !alreadyNotified) {
            prefs.edit().putBoolean(key, true).apply()
            markPreAlertShown(alarm.id, thresholdMeters.toInt())
            AlarmNotifier.show(
                this,
                AlarmNotifier.preNotificationId(alarm.id, thresholdMeters.toInt()),
                AlarmNotifier.preAlertNotificationByDistance(this, alarm, outsideBy, thresholdMeters.toInt())
            )
        } else if (outsideBy > thresholdMeters * 1.25f && alreadyNotified) {
            prefs.edit().putBoolean(key, false).apply()
        }
    }

    private fun notifyApproachByEta(alarm: AlarmEntity, outsideBy: Float, location: Location, now: Long) {
        val minutes = alarm.reminderMinutes.filter { it > 0 }.maxOrNull() ?: return
        val speedMps = resolveSpeedMps(alarm.id, location) ?: return
        val etaMinutes = outsideBy / (speedMps * 60f)
        val key = keyPre(alarm.id, minutes)
        val alreadyNotified = prefs.getBoolean(key, false)

        if (etaMinutes <= minutes && !alreadyNotified) {
            val cooldownKey = keyTriggered(alarm.id)
            val lastTriggered = prefs.getLong(cooldownKey, 0L)
            if (now - lastTriggered <= TRIGGER_COOLDOWN_MILLIS) return

            prefs.edit()
                .putBoolean(key, true)
                .putLong(cooldownKey, now)
                .apply()
            markPreAlertShown(alarm.id, minutes)

            // По ETA пользователь просил именно будильник, а не уведомление.
            AlarmLauncher.trigger(this, alarm, 0)
            clearPreAlerts(alarm.id)

            if (alarm.deleteAfterTrigger) {
                clearAlarmState(applicationContext, alarm.id)
                alarms = alarms.filterNot { it.id == alarm.id }
                updateNotification()
            }
        } else if (etaMinutes > minutes * 1.25f && alreadyNotified) {
            // Пользователь отдалился/скорость изменилась — разрешаем новое предупреждение.
            prefs.edit().putBoolean(key, false).apply()
        }
    }

    /**
     * Скорость в м/с: GPS -> оценка по перемещению.
     * Возвращает null, если реальной скорости нет: угадывать ETA по fallback опасно,
     * потому что это даёт ложные срабатывания «через 1-4 минуты» сразу после создания.
     */
    private fun resolveSpeedMps(alarmId: Long, location: Location): Float? {
        val now = System.currentTimeMillis()
        val previous = speedSamples[alarmId]

        var derivedSpeed: Float? = null
        if (previous != null && now > previous.time) {
            Location.distanceBetween(
                previous.lat,
                previous.lon,
                location.latitude,
                location.longitude,
                speedDistanceBuffer
            )
            val dtSec = ((now - previous.time).coerceAtLeast(1L)) / 1000f
            val moved = speedDistanceBuffer[0]
            // Игнорируем микродрожание GPS (< 15 м), чтобы ETA не скакала.
            if (moved >= 15f) {
                derivedSpeed = (moved / dtSec).coerceIn(0.5f, 45f)
            }
        }

        speedSamples[alarmId] = SpeedSample(
            lat = location.latitude,
            lon = location.longitude,
            time = now
        )

        val gpsSpeed = if (location.hasSpeed() && location.speed >= 0.5f) {
            location.speed.coerceIn(0.5f, 45f)
        } else {
            null
        }

        return gpsSpeed ?: derivedSpeed
    }


    private fun checkGpsLoss(now: Long = System.currentTimeMillis()) {
        if (alarms.isEmpty() || gpsLossFired) return

        val locationEnabled = isLocationEnabled()
        if (!locationEnabled) {
            if (locationDisabledAt == 0L) {
                // Выключение геолокации — явный признак потери сигнала.
                // Не ждём обычные две минуты: подтверждаем короткой паузой,
                // чтобы случайное переключение не разбудило пользователя.
                locationDisabledAt = now
                handler.removeCallbacks(locationOffCheckRunnable)
                handler.postDelayed(
                    locationOffCheckRunnable,
                    GpsLossPolicy.LOCATION_OFF_CONFIRM_MILLIS
                )
                Log.i(TAG, "Геолокация выключена — жду подтверждения")
                return
            }
            if (now - locationDisabledAt < GpsLossPolicy.LOCATION_OFF_CONFIRM_MILLIS) return
        } else {
            locationDisabledAt = 0L
        }

        val lost = GpsLossPolicy.shouldReport(
            now = now,
            locationEnabled = locationEnabled,
            locationDisabledAt = locationDisabledAt,
            serviceStartedAt = serviceStartedAt,
            lastGoodFixAt = lastGoodFixAt
        )
        if (!lost) return

        gpsLossFired = true
        val sinceGoodFix = if (lastGoodFixAt == 0L) {
            "хороших фиксов ещё не было"
        } else {
            "с последнего хорошего фикса ${now - lastGoodFixAt} мс"
        }
        Log.i(
            TAG,
            "Потеря сигнала геолокации: locationEnabled=$locationEnabled, " +
                "с начала работы ${now - serviceStartedAt} мс, $sinceGoodFix"
        )
        // Сигнал потерян — срабатываем сразу, чтобы не пропустить будильник молча.
        // Учитываем дни/окно активности и тип перехода: ENTER срабатывает, пока
        // неизвестно, что пользователь уже внутри, EXIT — только если последний
        // известный фикс был внутри зоны (иначе выход уже случился).
        val snapshot = alarms.toList()
        snapshot.forEach { alarm ->
            if (!AlarmTimeCalculator.isDayAllowed(alarm, now)) return@forEach
            if (!AlarmTimeCalculator.isInTimeWindow(alarm, now)) return@forEach

            val wasInside = prefs.getBoolean(keyInside(alarm.id), false)
            val missedTransition = when (alarm.triggerType) {
                TriggerType.ENTER -> !wasInside
                TriggerType.EXIT -> wasInside
            }
            if (!missedTransition) return@forEach

            val cooldownKey = keyTriggered(alarm.id)
            val lastTriggered = prefs.getLong(cooldownKey, 0L)
            if (now - lastTriggered <= TRIGGER_COOLDOWN_MILLIS) return@forEach
            prefs.edit().putLong(cooldownKey, now).apply()
            Log.i(TAG, "Запуск будильника ${alarm.id} из-за потери GPS")
            AlarmLauncher.trigger(this, alarm, gpsWarning = true)
            clearPreAlerts(alarm.id)
        }
    }

    private fun resetPreAlertsIfNeeded(alarmId: Long, distance: Float, radius: Int) {
        if (distance > radius * 2f) {
            clearPreAlerts(alarmId)
        }
    }

    private fun markPreAlertShown(alarmId: Long, offset: Int) {
        shownOffsets(alarmId).add(offset)
    }

    private fun clearPreAlerts(alarmId: Long) {
        val shown = shownOffsets(alarmId)
        if (shown.isEmpty()) return

        val editor = prefs.edit()
        shown.forEach { offset ->
            editor.putBoolean(keyPre(alarmId, offset), false)
            // Сбрасываем не только флаг, но и уже показанное уведомление.
            if (offset > 0) {
                AlarmNotifier.cancel(this, AlarmNotifier.preNotificationId(alarmId, offset))
            }
        }
        editor.apply()
        shown.clear()
    }

    /**
     * Список показанных pre-alert'ов будильника. При первом обращении читается
     * из prefs один раз, дальше живёт в памяти и не требует перебора всех ключей.
     */
    private fun shownOffsets(alarmId: Long): MutableSet<Int> {
        preAlertOffsets[alarmId]?.let { return it }

        val offsets = if (preAlertsLoadedIds.add(alarmId)) {
            prefs.all.asSequence()
                .map { (key, _) -> key }
                .filter { it.startsWith("pre_${alarmId}_") }
                .mapNotNull { it.substringAfterLast('_').toIntOrNull() }
                .toMutableSet()
        } else {
            mutableSetOf()
        }
        preAlertOffsets[alarmId] = offsets
        return offsets
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    override fun onDestroy() {
        refreshJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        runCatching { locationManager.removeUpdates(this) }
        receiverRegistered = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) {
        // Новый провайдер появился — дадим шанс получить нормальный фикс.
        gpsLossFired = false
        locationDisabledAt = 0L
        handler.removeCallbacks(locationOffCheckRunnable)
    }

    override fun onProviderDisabled(provider: String) {
        handler.post { checkGpsLoss() }
    }

    /** Включён ли главный переключатель геолокации. */
    private fun isLocationEnabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return locationManager.isLocationEnabled
        }
        @Suppress("DEPRECATION")
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    private fun keyInside(id: Long) = "inside_$id"

    private fun keyPre(id: Long, offset: Int) = "pre_${id}_$offset"

    private fun keyTriggered(id: Long) = "triggered_$id"

    companion object {
        private const val TAG = "GeofenceService"
        internal const val PREFS_NAME = "geofence_state"
        private const val LOCATION_INTERVAL_MILLIS = 5_000L
        private const val LOCATION_MIN_DISTANCE_METERS = 10f
        private const val REFRESH_INTERVAL_MILLIS = 60_000L
        private const val TRIGGER_COOLDOWN_MILLIS = 5 * 60_000L
        private const val GPS_WATCHDOG_INTERVAL_MILLIS = 15_000L
        private const val GOOD_ACCURACY_METERS = 150f
        private const val MAX_FIX_AGE_MILLIS = 60_000L

        /** Сбрасывает сохранённое состояние геозоны для будильника (внутри/снаружи, кулдаун, pre-alert). */
        fun clearAlarmState(context: Context, alarmId: Long) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys
                .filter { it == "inside_$alarmId" || it == "triggered_$alarmId" || it.startsWith("pre_${alarmId}_") }
                .forEach { editor.remove(it) }
            editor.apply()
        }

        /** Запускает или останавливает слежение за геозонами. */
        fun sync(context: Context, shouldRun: Boolean) {
            if (!shouldRun) {
                context.stopService(Intent(context, GeofenceService::class.java))
                return
            }
            val intent = Intent(context, GeofenceService::class.java).apply {
                action = AlarmContract.ACTION_SYNC_GEOFENCES
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось запустить GeofenceService", e)
            }
        }

        fun requestRefresh(context: Context) {
            val intent = Intent(context, GeofenceService::class.java).apply {
                action = AlarmContract.ACTION_SYNC_GEOFENCES
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось обновить GeofenceService", e)
            }
        }
    }
}

