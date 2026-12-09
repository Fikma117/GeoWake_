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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import kotlin.math.max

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

    private val prefs by lazy {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshAlarms()
            handler.postDelayed(this, REFRESH_INTERVAL_MILLIS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        AlarmNotifier.createChannels(this)
        locationManager = getSystemService(LocationManager::class.java)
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
        return START_STICKY
    }

    private fun refreshAlarms() {
        scope.launch {
            val repository = (application as App).alarmRepository
            alarms = repository.getActiveOnce()
                .filter { it.scheduleType == ScheduleType.GEO }
            updateNotification()
            if (alarms.isEmpty()) {
                stopSelf()
            } else {
                // Новый будильник мог появиться, пока сервис уже работал:
                // сразу проверяем его по последней известной точке.
                lastLocation?.let { location ->
                    val now = System.currentTimeMillis()
                    alarms.forEach { evaluateAlarm(it, location, now) }
                }
            }
        }
    }

    private fun updateNotification() {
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

        val providers = buildList {
            // Fused даёт самый быстрый и экономичный фикс на современных устройствах.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.hasProvider(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }.distinct()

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
                val provider = providersForCurrentRequest().firstOrNull() ?: return@postDelayed
                requestCurrentLocation(provider)
            }
        }, delayMs)
    }

    private fun bestLastKnownLocation(): Location? {
        return providersForCurrentRequest()
            .mapNotNull { runCatching { locationManager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    private fun providersForCurrentRequest(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            locationManager.hasProvider(LocationManager.FUSED_PROVIDER)
        ) {
            add(LocationManager.FUSED_PROVIDER)
        }
        if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
        if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        if (locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)) add(LocationManager.PASSIVE_PROVIDER)
    }.distinct()

    override fun onLocationChanged(location: Location) {
        lastLocation = location
        if (alarms.isEmpty()) return

        val now = System.currentTimeMillis()
        alarms.forEach { alarm ->
            evaluateAlarm(alarm, location, now)
        }
    }

    private fun evaluateAlarm(alarm: AlarmEntity, location: Location, now: Long) {
        if (!AlarmTimeCalculator.isDayAllowed(alarm, now)) return
        if (!AlarmTimeCalculator.isInTimeWindow(alarm, now)) return

        val results = FloatArray(1)
        Location.distanceBetween(
            location.latitude,
            location.longitude,
            alarm.lat,
            alarm.lon,
            results
        )
        val distance = results[0]
        val inside = distance <= alarm.radius
        val insideKey = keyInside(alarm.id)

        // Первое измерение запоминает состояние. Если будильник создан,
        // когда пользователь уже находится внутри зоны входа, условие
        // «я на месте» уже выполнено — срабатываем сразу, иначе такой
        // будильник не сработает никогда, пока не выйти и не вернуться.
        if (!prefs.contains(insideKey)) {
            prefs.edit().putBoolean(insideKey, inside).apply()
            resetPreAlertsIfNeeded(alarm.id, distance, alarm.radius)
            if (inside && alarm.triggerType == TriggerType.ENTER) {
                val cooldownKey = keyTriggered(alarm.id)
                val lastTriggered = prefs.getLong(cooldownKey, 0L)
                if (now - lastTriggered > TRIGGER_COOLDOWN_MILLIS) {
                    prefs.edit().putLong(cooldownKey, now).apply()
                    AlarmLauncher.trigger(this, alarm, 0)
                    clearPreAlerts(alarm.id)
                }
            }
            return
        }

        val wasInside = prefs.getBoolean(insideKey, false)
        if (inside != wasInside) {
            prefs.edit().putBoolean(insideKey, inside).apply()
            prefs.edit().putBoolean(keyPre(alarm.id, -1), false).apply()

            val matches = when (alarm.triggerType) {
                TriggerType.ENTER -> inside
                TriggerType.EXIT -> !inside
            }

            val cooldownKey = keyTriggered(alarm.id)
            val lastTriggered = prefs.getLong(cooldownKey, 0L)
            if (matches && now - lastTriggered > TRIGGER_COOLDOWN_MILLIS) {
                prefs.edit().putLong(cooldownKey, now).apply()
                AlarmLauncher.trigger(this, alarm, 0)
                clearPreAlerts(alarm.id)
            }
        }

        if (!inside) {
            notifyApproach(alarm, distance, location)
        } else {
            clearPreAlerts(alarm.id)
        }
    }

    /**
     * Предупреждение «за N минут»: оцениваем, сколько метров осталось
     * до границы зоны при текущей скорости.
     */
        /**
     * Предупреждение о приближении: по ETA (в минутах) или по расстоянию.
     * ETA считается по текущей скорости GPS; если скорость недоступна —
     * по смещению между двумя последними точками; иначе берётся разумный
     * городской fallback.
     */
    private fun notifyApproach(alarm: AlarmEntity, distance: Float, location: Location) {
        if (alarm.triggerType != TriggerType.ENTER) return

        val outsideBy = distance - alarm.radius
        if (outsideBy <= 0f) {
            clearPreAlerts(alarm.id)
            return
        }

        when (alarm.reminderMode) {
            ReminderMode.DISTANCE -> notifyApproachByDistance(alarm, outsideBy)
            ReminderMode.TIME -> notifyApproachByEta(alarm, outsideBy, location)
        }
    }

    private fun notifyApproachByDistance(alarm: AlarmEntity, outsideBy: Float) {
        val thresholdMeters = alarm.reminderDistanceMeters.coerceIn(100, 10000).toFloat()
        val key = keyPre(alarm.id, thresholdMeters.toInt())
        val alreadyNotified = prefs.getBoolean(key, false)

        if (outsideBy <= thresholdMeters && !alreadyNotified) {
            prefs.edit().putBoolean(key, true).apply()
            AlarmNotifier.show(
                this,
                AlarmNotifier.preNotificationId(alarm.id, thresholdMeters.toInt()),
                AlarmNotifier.preAlertNotificationByDistance(this, alarm, outsideBy, thresholdMeters.toInt())
            )
        } else if (outsideBy > thresholdMeters * 1.25f && alreadyNotified) {
            prefs.edit().putBoolean(key, false).apply()
        }
    }

    private fun notifyApproachByEta(alarm: AlarmEntity, outsideBy: Float, location: Location) {
        val minutes = alarm.reminderMinutes.filter { it > 0 }.maxOrNull() ?: return
        val speedMps = resolveSpeedMps(alarm.id, location)
        val etaMinutes = outsideBy / (speedMps * 60f)
        val key = keyPre(alarm.id, minutes)
        val alreadyNotified = prefs.getBoolean(key, false)

        if (etaMinutes <= minutes && !alreadyNotified) {
            prefs.edit().putBoolean(key, true).apply()
            AlarmNotifier.show(
                this,
                AlarmNotifier.preNotificationId(alarm.id, minutes),
                AlarmNotifier.preAlertNotificationByEta(this, alarm, etaMinutes, minutes)
            )
        } else if (etaMinutes > minutes * 1.25f && alreadyNotified) {
            // Пользователь отдалился/скорость изменилась — разрешаем новое предупреждение.
            prefs.edit().putBoolean(key, false).apply()
        }
    }

    /**
     * Скорость в м/с: GPS -> оценка по перемещению -> последний известный fallback.
     * Это даёт более честную ETA, чем фиксированная скорость.
     */
    private fun resolveSpeedMps(alarmId: Long, location: Location): Float {
        val now = System.currentTimeMillis()
        val lastLatKey = "last_lat_$alarmId"
        val lastLonKey = "last_lon_$alarmId"
        val lastTimeKey = "last_time_$alarmId"

        val hasLast = prefs.contains(lastLatKey) && prefs.contains(lastLonKey) && prefs.contains(lastTimeKey)
        val lastLat = prefs.getFloat(lastLatKey, 0f).toDouble()
        val lastLon = prefs.getFloat(lastLonKey, 0f).toDouble()
        val lastTime = prefs.getLong(lastTimeKey, 0L)

        var derivedSpeed: Float? = null
        if (hasLast && now > lastTime) {
            val results = FloatArray(1)
            Location.distanceBetween(lastLat, lastLon, location.latitude, location.longitude, results)
            val dtSec = ((now - lastTime).coerceAtLeast(1L)) / 1000f
            val moved = results[0]
            // Игнорируем микродрожание GPS (< 15 м), чтобы ETA не скакала.
            if (moved >= 15f) {
                derivedSpeed = (moved / dtSec).coerceIn(0.5f, 45f)
            }
        }

        prefs.edit()
            .putFloat(lastLatKey, location.latitude.toFloat())
            .putFloat(lastLonKey, location.longitude.toFloat())
            .putLong(lastTimeKey, now)
            .apply()

        val gpsSpeed = if (location.hasSpeed() && location.speed >= 0.5f) {
            location.speed.coerceIn(0.5f, 45f)
        } else {
            null
        }

        return gpsSpeed ?: derivedSpeed ?: DEFAULT_SPEED_METERS_PER_SECOND
    }

    private fun resetPreAlertsIfNeeded(alarmId: Long, distance: Float, radius: Int) {
        if (distance > radius * 2f) {
            clearPreAlerts(alarmId)
        }
    }

    private fun clearPreAlerts(alarmId: Long) {
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it.startsWith("pre_${alarmId}_") }
            .forEach { key ->
                editor.putBoolean(key, false)
                // Сбрасываем не только флаг, но и уже показанное уведомление.
                key.substringAfterLast('_').toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { offset ->
                        AlarmNotifier.cancel(
                            this,
                            AlarmNotifier.preNotificationId(alarmId, offset)
                        )
                    }
            }
        editor.apply()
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
        handler.removeCallbacksAndMessages(null)
        runCatching { locationManager.removeUpdates(this) }
        receiverRegistered = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) = Unit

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
        private const val MIN_SPEED_METERS_PER_SECOND = 1.0f
        private const val DEFAULT_SPEED_METERS_PER_SECOND = 6.94f // ~25 км/ч, городской fallback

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
