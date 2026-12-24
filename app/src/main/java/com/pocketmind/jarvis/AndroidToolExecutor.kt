package com.pocketmind.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat

/**
 * Small allowlisted Android tool surface.
 * Callers must request runtime permissions before camera access.
 */
class AndroidToolExecutor(private val context: Context) {
    data class ToolResult(
        val success: Boolean,
        val message: String,
        val data: Map<String, String> = emptyMap()
    )

    fun execute(
        command: String,
        args: Map<String, String> = emptyMap(),
        confirmed: Boolean = false
    ): ToolResult = when (command) {
        "battery_status" -> batteryStatus()
        "torch_on" -> setTorch(true)
        "torch_off" -> setTorch(false)
        "launch_app" -> launchApp(args["package"].orEmpty())
        "volume_up" -> adjustVolume(AudioManager.ADJUST_RAISE)
        "volume_down" -> adjustVolume(AudioManager.ADJUST_LOWER)
        "volume_mute" -> if (confirmed) {
            adjustVolume(AudioManager.ADJUST_MUTE)
        } else {
            ToolResult(false, "Требуется подтверждение.")
        }
        else -> ToolResult(false, "Команда не разрешена.")
    }

    private fun batteryStatus(): ToolResult {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return ToolResult(
            success = level in 0..100,
            message = "Состояние батареи получено.",
            data = mapOf("level_percent" to level.toString())
        )
    }

    private fun setTorch(enabled: Boolean): ToolResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) return ToolResult(false, "Необходимо разрешение CAMERA.")

        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolResult(false, "Фонарик не найден.")

            manager.setTorchMode(cameraId, enabled)
            ToolResult(true, if (enabled) "Фонарик включён." else "Фонарик выключен.")
        } catch (error: Exception) {
            ToolResult(false, "Ошибка фонарика: ${error.message}")
        }
    }

    private fun launchApp(packageName: String): ToolResult {
        if (packageName.isBlank()) return ToolResult(false, "Не указан package приложения.")
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return ToolResult(false, "Приложение не найдено.")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult(true, "Запрос запуска приложения отправлен.")
        } catch (error: Exception) {
            ToolResult(false, "Ошибка запуска: ${error.message}")
        }
    }

    private fun adjustVolume(direction: Int): ToolResult = try {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
        ToolResult(true, "Команда громкости отправлена.")
    } catch (error: Exception) {
        ToolResult(false, "Ошибка громкости: ${error.message}")
    }
}
