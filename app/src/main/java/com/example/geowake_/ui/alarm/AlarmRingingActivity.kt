package com.example.geowake_.ui.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.geowake_.App
import com.example.geowake_.R
import com.example.geowake_.alarm.AlarmContract
import com.example.geowake_.alarm.AlarmService
import com.example.geowake_.databinding.ActivityAlarmRingingBinding
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.ScheduleType
import kotlinx.coroutines.launch

/** Полноэкранный экран звонка с кнопками «Остановить» и «Отложить». */
class AlarmRingingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmRingingBinding
    private var alarmId: Long = 0L
    private var snoozeMinutes: Int = 5
    private var gpsWarning: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAlarmRingingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        showOverLockScreen()
        disableBack()

        alarmId = intent.getLongExtra(AlarmContract.EXTRA_ALARM_ID, 0L)
        gpsWarning = intent.getBooleanExtra(AlarmContract.EXTRA_GPS_WARNING, false)
        val title = intent.getStringExtra(AlarmContract.EXTRA_TITLE) ?: getString(R.string.ringing_title)
        val text = intent.getStringExtra(AlarmContract.EXTRA_TEXT)
        val place = intent.getStringExtra(AlarmContract.EXTRA_PLACE)

        binding.ringingTime.text = AlarmTextFormatter.formatTime(System.currentTimeMillis())
        binding.ringingTitle.text = title
        binding.ringingDescription.text = when {
            gpsWarning -> getString(R.string.alarm_gps_weak_text)
            else -> text.orEmpty()
        }
        binding.snoozeButton.text = getString(R.string.ringing_snooze, snoozeMinutes)
        showPlace(place)

        binding.stopButton.setOnClickListener { stopAlarm() }
        binding.snoozeButton.setOnClickListener { snoozeAlarm() }

        loadAlarmDetails()
    }

    private fun showPlace(place: String?) {
        binding.ringingPlace.text = place?.takeIf { it.isNotBlank() }?.let {
            getString(R.string.ringing_place, it)
        }.orEmpty()
        binding.ringingPlace.visibility = if (place.isNullOrBlank()) {
            android.view.View.GONE
        } else {
            android.view.View.VISIBLE
        }
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun disableBack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
    }

    private fun loadAlarmDetails() {
        if (alarmId == 0L) return
        lifecycleScope.launch {
            val repository = (application as App).alarmRepository
            val alarm = repository.getById(alarmId) ?: return@launch

            // Экран мог открыться по showIntent из AlarmClockInfo, где
            // передаётся только id. Подтягиваем остальные данные из базы.
            binding.ringingTitle.text = alarm.title
            binding.ringingDescription.text = if (gpsWarning) {
                getString(R.string.alarm_gps_weak_text)
            } else {
                alarm.description.orEmpty()
            }
            // Для временного будильника показываем время, для геозоны — место.
            showPlace(
                if (alarm.scheduleType == ScheduleType.TIME) {
                    AlarmTextFormatter.timeLabel(this@AlarmRingingActivity, alarm)
                } else {
                    AlarmTextFormatter.placeLabel(alarm)
                }
            )

            snoozeMinutes = alarm.snoozeMinutes.coerceIn(1, 60)
            binding.snoozeButton.text = getString(R.string.ringing_snooze, snoozeMinutes)
        }
    }

    private fun stopAlarm() {
        val intent = Intent(this, AlarmService::class.java).apply {
            action = AlarmContract.ACTION_STOP
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarmId)
        }
        runCatching { startService(intent) }
        finish()
    }

    private fun snoozeAlarm() {
        val intent = Intent(this, AlarmService::class.java).apply {
            action = AlarmContract.ACTION_SNOOZE
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarmId)
        }
        runCatching { startService(intent) }
        finish()
    }
}
