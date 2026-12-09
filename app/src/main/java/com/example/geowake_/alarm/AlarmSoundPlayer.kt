package com.example.geowake_.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.SoundMode

/**
 * Проигрывает звук будильника.
 *
 * Если подключены наушники (проводные, Bluetooth, USB), используется
 * медиа-поток: Android автоматически направит его в наушники. Без наушников
 * звук идёт через поток будильника, поэтому слышен даже в беззвучном режиме.
 */
class AlarmSoundPlayer(private val context: Context) {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var focusRequest: AudioFocusRequest? = null

    fun play(alarm: AlarmEntity) {
        stop()
        playSound(alarm)
        if (alarm.isVibrate) startVibration()
    }

    private fun playSound(alarm: AlarmEntity) {
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return
        val headphones = isHeadphonesConnected(audioManager)
        val usage = if (headphones) {
            AudioAttributes.USAGE_MEDIA
        } else {
            AudioAttributes.USAGE_ALARM
        }
        val attributes = AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        requestFocus(audioManager, attributes)

        val uri = resolveSoundUri(audioManager, alarm)
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setAudioAttributes(attributes)
            mediaPlayer.setDataSource(context, uri)
            mediaPlayer.isLooping = true

            val volume = when (alarm.soundMode) {
                SoundMode.DRIVER -> 1f
                SoundMode.STANDARD -> 0.85f
                SoundMode.GENTLE -> 0.35f
            }
            mediaPlayer.setVolume(volume, volume)

            if (!headphones && alarm.soundMode == SoundMode.DRIVER) {
                runCatching {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
                }
            }

            mediaPlayer.setOnPreparedListener { prepared ->
                // Пользователь мог уже нажать «Стоп» — тогда плеер уже чужой.
                if (player === prepared) {
                    runCatching { prepared.start() }
                }
            }
            mediaPlayer.setOnErrorListener { failed, _, _ ->
                if (player === failed) player = null
                runCatching { failed.release() }
                fallbackRingtone(audioManager, headphones)
                true
            }

            player = mediaPlayer
            // prepareAsync вместо prepare: разбор аудиофайла не блокирует main thread.
            mediaPlayer.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось воспроизвести звук будильника", e)
            if (player === mediaPlayer) player = null
            mediaPlayer.release()
            fallbackRingtone(audioManager, headphones)
        }
    }

    private fun fallbackRingtone(audioManager: AudioManager, headphones: Boolean) {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: Settings.System.DEFAULT_NOTIFICATION_URI
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (headphones) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mediaPlayer.setDataSource(context, uri)
            mediaPlayer.isLooping = true
            mediaPlayer.setOnPreparedListener { prepared ->
                if (player === prepared) {
                    runCatching { prepared.start() }
                }
            }
            mediaPlayer.setOnErrorListener { failed, _, _ ->
                if (player === failed) player = null
                runCatching { failed.release() }
                true
            }
            player = mediaPlayer
            mediaPlayer.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Fallback-звук тоже недоступен", e)
            if (player === mediaPlayer) player = null
            mediaPlayer.release()
        }
    }

    private fun resolveSoundUri(audioManager: AudioManager, alarm: AlarmEntity): Uri {
        alarm.soundUri?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.let { return it }
        }
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (alarmUri != null) return alarmUri
        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        if (ringtoneUri != null) return ringtoneUri
        return Settings.System.DEFAULT_NOTIFICATION_URI
    }

    private fun requestFocus(audioManager: AudioManager, attributes: AudioAttributes) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener { }
                .build()
            focusRequest = request
            runCatching { audioManager.requestAudioFocus(request) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.requestAudioFocus(
                    { },
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    private fun startVibration() {
        val vibrator = getVibrator() ?: return
        this.vibrator = vibrator
        val pattern = longArrayOf(0, 700, 500, 700, 900)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, 0)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0)
            }
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(VibratorManager::class.java)
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }

    private fun isHeadphonesConnected(audioManager: AudioManager): Boolean {
        val devices = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrDefault(emptyArray())

        return devices.any { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET -> true

                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null

        runCatching { vibrator?.cancel() }
        vibrator = null

        val audioManager = context.getSystemService(AudioManager::class.java)
        if (audioManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        }
        focusRequest = null
    }

    private companion object {
        const val TAG = "AlarmSoundPlayer"
    }
}
