package com.example.geowake_.alarm

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.example.geowake_.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground-сервис звонка будильника. Держит звук и вибрацию,
 * показывает уведомление с кнопками «Стоп» и «Отложить».
 */
class AlarmService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var soundPlayer: AlarmSoundPlayer? = null
    private var stopRunnable: Runnable? = null
    private var currentAlarmId: Long = 0L

    override fun onCreate() {
        super.onCreate()
        AlarmNotifier.createChannels(this)
        soundPlayer = AlarmSoundPlayer(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            AlarmContract.ACTION_STOP -> handleStop(intent)
            AlarmContract.ACTION_SNOOZE -> handleSnooze(intent)
            else -> handleTrigger(intent)
        }
        return START_NOT_STICKY
    }

    private fun handleTrigger(intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmContract.EXTRA_ALARM_ID, 0L)
        val offset = intent.getIntExtra(AlarmContract.EXTRA_OFFSET_MINUTES, 0)
        val title = intent.getStringExtra(AlarmContract.EXTRA_TITLE) ?: "Будильник"
        val gpsWarning = intent.getBooleanExtra(AlarmContract.EXTRA_GPS_WARNING, false)
        currentAlarmId = alarmId

        val placeholder = AlarmLauncher.placeholder(alarmId, title, null, offset)
        startForeground(
            AlarmContract.NOTIFICATION_ID_RINGING,
            AlarmNotifier.ringingNotification(this, placeholder, offset, gpsWarning)
        )

        scope.launch {
            val repository = (application as App).alarmRepository
            val alarm = repository.getById(alarmId)
            if (alarm == null) {
                AlarmNotifier.cancel(this@AlarmService, AlarmContract.NOTIFICATION_ID_RINGING)
                stopSelf()
                return@launch
            }

            AlarmNotifier.show(
                this@AlarmService,
                AlarmContract.NOTIFICATION_ID_RINGING,
                AlarmNotifier.ringingNotification(this@AlarmService, alarm, offset, gpsWarning)
            )
            soundPlayer?.play(alarm)
            // Дублируем показ экрана звонка напрямую: так будильник
            // открывается даже без разрешения на full-screen intent.
            AlarmLauncher.openRingingScreen(this@AlarmService, alarm, gpsWarning)
            scheduleAutoStop()
        }
    }

    private fun scheduleAutoStop() {
        stopRunnable?.let { handler.removeCallbacks(it) }
        val runnable = Runnable { handleStop() }
        stopRunnable = runnable
        // Не даём будильнику звенеть бесконечно, если пользователь не реагирует.
        handler.postDelayed(runnable, AUTO_STOP_MILLIS)
    }

    private fun handleStop(intent: Intent? = null) {
        stopRunnable?.let { handler.removeCallbacks(it) }
        stopRunnable = null
        soundPlayer?.stop()
        AlarmNotifier.cancel(this, AlarmContract.NOTIFICATION_ID_RINGING)
        stopForeground(STOP_FOREGROUND_REMOVE)

        val id = intent?.getLongExtra(AlarmContract.EXTRA_ALARM_ID, 0L)?.takeIf { it != 0L }
            ?: currentAlarmId
        if (id == 0L) {
            stopSelf()
            return
        }

        scope.launch {
            runCatching {
                val app = application as App
                val alarm = app.alarmRepository.getById(id) ?: return@runCatching
                if (alarm.deleteAfterTrigger) {
                    app.alarmScheduler.cancel(alarm)
                    app.alarmRepository.deleteById(alarm.id)
                    if (alarm.scheduleType == com.geowake.data.entity.ScheduleType.GEO) {
                        GeofenceService.clearAlarmState(this@AlarmService, alarm.id)
                        GeofenceService.sync(
                            this@AlarmService,
                            app.alarmRepository.getActiveOnce().any { it.scheduleType == com.geowake.data.entity.ScheduleType.GEO }
                        )
                    }
                    return@runCatching
                }
                // После реального звонка одноразовые/гео-будильники выключаем,
                // чтобы они не оставались "активными" в списке.
                val shouldDeactivate = AlarmTimeCalculator.isOneTime(alarm) ||
                    alarm.scheduleType == com.geowake.data.entity.ScheduleType.GEO
                if (shouldDeactivate && alarm.isActive) {
                    app.alarmRepository.update(alarm.copy(isActive = false))
                    if (alarm.scheduleType == com.geowake.data.entity.ScheduleType.GEO) {
                        GeofenceService.sync(
                            this@AlarmService,
                            app.alarmRepository.getActiveOnce().any { it.scheduleType == com.geowake.data.entity.ScheduleType.GEO }
                        )
                    } else {
                        app.alarmScheduler.rescheduleAll()
                    }
                }
            }
            stopSelf()
        }
    }

    private fun handleSnooze(intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmContract.EXTRA_ALARM_ID, currentAlarmId)
        if (alarmId == 0L) {
            handleStop()
            return
        }

        scope.launch {
            val repository = (application as App).alarmRepository
            val alarm = repository.getById(alarmId)
            if (alarm != null) {
                AlarmScheduler(this@AlarmService, repository).snooze(alarm)
            }
            soundPlayer?.stop()
            AlarmNotifier.cancel(this@AlarmService, AlarmContract.NOTIFICATION_ID_RINGING)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopRunnable?.let { handler.removeCallbacks(it) }
        soundPlayer?.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val AUTO_STOP_MILLIS = 2 * 60 * 1000L
    }
}
