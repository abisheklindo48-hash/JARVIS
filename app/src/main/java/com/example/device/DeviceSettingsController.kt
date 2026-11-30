package com.example.device

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

private const val TAG = "DeviceSettings"

enum class VolumeStream(val androidStream: Int, val label: String) {
    MEDIA(AudioManager.STREAM_MUSIC, "Media"),
    RING(AudioManager.STREAM_RING, "Ring"),
    ALARM(AudioManager.STREAM_ALARM, "Alarm"),
    NOTIFICATION(AudioManager.STREAM_NOTIFICATION, "Notification")
}

enum class DeviceRingerMode(val androidMode: Int, val label: String) {
    NORMAL(AudioManager.RINGER_MODE_NORMAL, "Normal"),
    VIBRATE(AudioManager.RINGER_MODE_VIBRATE, "Vibrate"),
    SILENT(AudioManager.RINGER_MODE_SILENT, "Silent")
}

enum class SystemSettingsPage(val action: String, val label: String) {
    WIFI(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi Settings"),
    BLUETOOTH(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth Settings"),
    DISPLAY(Settings.ACTION_DISPLAY_SETTINGS, "Display Settings"),
    SOUND(Settings.ACTION_SOUND_SETTINGS, "Sound Settings"),
    BATTERY(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery Saver"),
    LOCATION(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location Settings"),
    AIRPLANE(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Airplane Mode"),
    APPS(Settings.ACTION_APPLICATION_SETTINGS, "App Settings"),
    MAIN(Settings.ACTION_SETTINGS, "Device Settings")
}

enum class SpecialPermission(val label: String) {
    WRITE_SETTINGS("Modify System Settings"),
    DND_ACCESS("Do Not Disturb Access")
}

data class DeviceTelemetry(
    val mediaVolumePercent: Int = 50,
    val ringVolumePercent: Int = 50,
    val alarmVolumePercent: Int = 70,
    val ringerMode: DeviceRingerMode = DeviceRingerMode.NORMAL,
    val dndEnabled: Boolean = false,
    val brightnessPercent: Int = 50,
    val autoBrightness: Boolean = false,
    val flashlightOn: Boolean = false,
    val flashlightAvailable: Boolean = false,
    val wifiEnabled: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val canWriteSettings: Boolean = false,
    val hasDndAccess: Boolean = false
)

data class ActionExecutionResult(
    val label: String,
    val succeeded: Boolean,
    val needsPermission: SpecialPermission? = null
)

class DeviceSettingsController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val batteryManager =
        appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

    private val torchCameraId: String? = findFlashCameraId()

    private val _telemetry = MutableStateFlow(DeviceTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                _telemetry.update { it.copy(flashlightOn = enabled) }
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                _telemetry.update { it.copy(flashlightOn = false) }
            }
        }
    }

    init {
        if (torchCameraId != null) {
            try {
                cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
            } catch (e: Exception) {
                Log.w(TAG, "Unable to register torch callback", e)
            }
        }
        refreshTelemetry()
    }

    fun release() {
        try {
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
    }

    private fun findFlashCameraId(): String? {
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error finding flash camera", e)
            null
        }
    }

    fun refreshTelemetry() {
        val mediaPct = readStreamPercent(AudioManager.STREAM_MUSIC)
        val ringPct = readStreamPercent(AudioManager.STREAM_RING)
        val alarmPct = readStreamPercent(AudioManager.STREAM_ALARM)

        val ringerMode = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> DeviceRingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> DeviceRingerMode.VIBRATE
            else -> DeviceRingerMode.NORMAL
        }

        val dndEnabled = try {
            notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        } catch (_: Exception) {
            false
        }

        val rawBrightness = try {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) {
            128
        }
        val brightnessPct = ((rawBrightness.coerceIn(0, 255) / 255f) * 100f).roundToInt()

        val autoBright = try {
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE
            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (_: Exception) {
            false
        }

        val wifiOn = try {
            @Suppress("DEPRECATION")
            wifiManager?.isWifiEnabled ?: false
        } catch (_: Exception) {
            false
        }

        val btOn = try {
            bluetoothManager?.adapter?.isEnabled ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }

        val batteryIntent = appContext.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val batteryPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
            ?: run {
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else 100
            }
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        _telemetry.update { current ->
            current.copy(
                mediaVolumePercent = mediaPct,
                ringVolumePercent = ringPct,
                alarmVolumePercent = alarmPct,
                ringerMode = ringerMode,
                dndEnabled = dndEnabled,
                brightnessPercent = brightnessPct,
                autoBrightness = autoBright,
                flashlightAvailable = torchCameraId != null,
                wifiEnabled = wifiOn,
                bluetoothEnabled = btOn,
                batteryPercent = batteryPct,
                isCharging = charging,
                canWriteSettings = Settings.System.canWrite(appContext),
                hasDndAccess = notificationManager.isNotificationPolicyAccessGranted
            )
        }
    }

    private fun readStreamPercent(stream: Int): Int {
        val max = audioManager.getStreamMaxVolume(stream).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(stream).coerceIn(0, max)
        return ((current.toFloat() / max.toFloat()) * 100f).roundToInt()
    }

    fun setFlashlight(enabled: Boolean): ActionExecutionResult {
        val camId = torchCameraId
            ?: return ActionExecutionResult("No flashlight hardware detected", succeeded = false)
        return try {
            cameraManager.setTorchMode(camId, enabled)
            _telemetry.update { it.copy(flashlightOn = enabled) }
            ActionExecutionResult(
                if (enabled) "Flashlight ON" else "Flashlight OFF",
                succeeded = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle flashlight", e)
            ActionExecutionResult("Flashlight unavailable", succeeded = false)
        }
    }

    fun setVolume(stream: VolumeStream, percent: Int): ActionExecutionResult {
        val clamped = percent.coerceIn(0, 100)
        return try {
            val max = audioManager.getStreamMaxVolume(stream.androidStream).coerceAtLeast(1)
            val targetIndex = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
            audioManager.setStreamVolume(stream.androidStream, targetIndex, 0)
            refreshTelemetry()
            ActionExecutionResult("${stream.label} volume $clamped%", succeeded = true)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException setting volume (DND active?)", e)
            ActionExecutionResult(
                "Grant DND access to change ${stream.label} volume",
                succeeded = false,
                needsPermission = SpecialPermission.DND_ACCESS
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set volume", e)
            ActionExecutionResult("Failed to set ${stream.label} volume", succeeded = false)
        }
    }

    fun adjustVolume(stream: VolumeStream, deltaPercent: Int): ActionExecutionResult {
        val current = when (stream) {
            VolumeStream.MEDIA -> _telemetry.value.mediaVolumePercent
            VolumeStream.RING -> _telemetry.value.ringVolumePercent
            VolumeStream.ALARM -> _telemetry.value.alarmVolumePercent
            VolumeStream.NOTIFICATION -> readStreamPercent(AudioManager.STREAM_NOTIFICATION)
        }
        return setVolume(stream, (current + deltaPercent).coerceIn(0, 100))
    }

    fun setBrightness(percent: Int): ActionExecutionResult {
        val clamped = percent.coerceIn(1, 100)
        if (!Settings.System.canWrite(appContext)) {
            return ActionExecutionResult(
                "Needs Modify System Settings permission",
                succeeded = false,
                needsPermission = SpecialPermission.WRITE_SETTINGS
            )
        }
        return try {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val value = ((clamped / 100f) * 255f).roundToInt().coerceIn(1, 255)
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value
            )
            refreshTelemetry()
            ActionExecutionResult("Brightness $clamped%", succeeded = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set brightness", e)
            ActionExecutionResult("Could not update brightness", succeeded = false)
        }
    }

    fun setAutoBrightness(enabled: Boolean): ActionExecutionResult {
        if (!Settings.System.canWrite(appContext)) {
            return ActionExecutionResult(
                "Needs Modify System Settings permission",
                succeeded = false,
                needsPermission = SpecialPermission.WRITE_SETTINGS
            )
        }
        return try {
            val mode = if (enabled) {
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            } else {
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            }
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                mode
            )
            refreshTelemetry()
            ActionExecutionResult(
                if (enabled) "Auto-brightness ON" else "Auto-brightness OFF",
                succeeded = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set auto-brightness", e)
            ActionExecutionResult("Could not update auto-brightness", succeeded = false)
        }
    }

    fun setRingerMode(mode: DeviceRingerMode): ActionExecutionResult {
        if (mode == DeviceRingerMode.SILENT && !notificationManager.isNotificationPolicyAccessGranted) {
            return ActionExecutionResult(
                "Grant DND access for Silent mode",
                succeeded = false,
                needsPermission = SpecialPermission.DND_ACCESS
            )
        }
        return try {
            audioManager.ringerMode = mode.androidMode
            refreshTelemetry()
            ActionExecutionResult("Ringer: ${mode.label}", succeeded = true)
        } catch (e: SecurityException) {
            ActionExecutionResult(
                "Grant DND access for ${mode.label} mode",
                succeeded = false,
                needsPermission = SpecialPermission.DND_ACCESS
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set ringer mode", e)
            ActionExecutionResult("Could not set ringer mode", succeeded = false)
        }
    }

    fun setDoNotDisturb(enabled: Boolean): ActionExecutionResult {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            return ActionExecutionResult(
                "Grant Do Not Disturb access",
                succeeded = false,
                needsPermission = SpecialPermission.DND_ACCESS
            )
        }
        return try {
            val filter = if (enabled) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            notificationManager.setInterruptionFilter(filter)
            refreshTelemetry()
            ActionExecutionResult(
                if (enabled) "Do Not Disturb ON" else "Do Not Disturb OFF",
                succeeded = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle DND", e)
            ActionExecutionResult("Could not toggle Do Not Disturb", succeeded = false)
        }
    }

    fun openWifiPanel(): ActionExecutionResult {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            ActionExecutionResult("Opened Wi-Fi controls", succeeded = true)
        } catch (e: Exception) {
            openSettingsPage(SystemSettingsPage.WIFI)
        }
    }

    fun openBluetoothSettings(): ActionExecutionResult {
        return openSettingsPage(SystemSettingsPage.BLUETOOTH)
    }

    fun openSettingsPage(page: SystemSettingsPage): ActionExecutionResult {
        return try {
            val intent = Intent(page.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            ActionExecutionResult("Opened ${page.label}", succeeded = true)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open ${page.action}", e)
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(fallback)
                ActionExecutionResult("Opened Device Settings", succeeded = true)
            } catch (_: Exception) {
                ActionExecutionResult("Settings page unavailable", succeeded = false)
            }
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): ActionExecutionResult {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, h)
                putExtra(AlarmClock.EXTRA_MINUTES, m)
                if (!label.isNullOrBlank()) {
                    putExtra(AlarmClock.EXTRA_MESSAGE, label.take(60))
                }
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            val timeStr = "%02d:%02d".format(h, m)
            ActionExecutionResult("Alarm set for $timeStr", succeeded = true)
        } catch (e: Exception) {
            Log.w(TAG, "No Clock app handled SET_ALARM", e)
            ActionExecutionResult("No Clock app available for alarms", succeeded = false)
        }
    }

    fun setTimer(seconds: Int, label: String?): ActionExecutionResult {
        val clampedSeconds = seconds.coerceIn(1, 86400)
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, clampedSeconds)
                if (!label.isNullOrBlank()) {
                    putExtra(AlarmClock.EXTRA_MESSAGE, label.take(60))
                }
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            val mins = clampedSeconds / 60
            val remSec = clampedSeconds % 60
            val labelText = if (mins > 0 && remSec == 0) "${mins}m" else "${clampedSeconds}s"
            ActionExecutionResult("Timer set for $labelText", succeeded = true)
        } catch (e: Exception) {
            Log.w(TAG, "No Clock app handled SET_TIMER", e)
            ActionExecutionResult("No Clock app available for timers", succeeded = false)
        }
    }

    fun openSpecialPermissionSettings(permission: SpecialPermission) {
        try {
            val intent = when (permission) {
                SpecialPermission.WRITE_SETTINGS -> Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${appContext.packageName}")
                )
                SpecialPermission.DND_ACCESS -> Intent(
                    Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
                )
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not open special permission screen", e)
            openSettingsPage(SystemSettingsPage.MAIN)
        }
    }

    fun pulseHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(28L)
            }
        } catch (_: Exception) {
        }
    }
}
