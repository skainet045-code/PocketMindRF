package com.pocketmind.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.pocketmind.jarvis.voice.LocalNotificationCache
import com.pocketmind.jarvis.voice.JarvisNotificationListenerService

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
        "launch_app" -> if (args["package"].isNullOrBlank()) launchAppByName(args["app_name"].orEmpty()) else launchApp(args["package"].orEmpty())
        "dial_number" -> dialNumber(args["number"].orEmpty())
        "set_alarm" -> setAlarm(args["hour"]?.toIntOrNull(), args["minute"]?.toIntOrNull())
        "navigate" -> navigate(args["destination"].orEmpty())
        "read_notifications" -> if (confirmed) readNotifications() else ToolResult(false, "Требуется подтверждение для чтения уведомлений.")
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

    private fun dialNumber(number: String): ToolResult {
        val safeNumber = number.filter { it.isDigit() || it == '+' }
        if (safeNumber.count { it.isDigit() } !in 5..15) return ToolResult(false, "Неверный номер телефона.")
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$safeNumber"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult(true, "Открыл номер в звонилке. Для вызова нажмите кнопку звонка.")
        } catch (error: Exception) {
            ToolResult(false, "Не удалось открыть звонилку: ${error.message}")
        }
    }

    private fun setAlarm(hour: Int?, minute: Int?): ToolResult {
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            return ToolResult(false, "Укажите время будильника в формате ЧЧ:ММ.")
        }
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult(true, "Открыл приложение часов с будильником на %02d:%02d.".format(hour, minute))
        } catch (error: Exception) {
            ToolResult(false, "Не удалось открыть будильник: ${error.message}")
        }
    }

    private fun navigate(destination: String): ToolResult {
        if (destination.isBlank()) return ToolResult(false, "Не указан пункт назначения.")
        return try {
            val uri = Uri.parse("geo:0,0?q=" + Uri.encode(destination.take(120)))
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ToolResult(true, "Открыл карты для маршрута: ${destination.take(120)}.")
        } catch (error: Exception) {
            ToolResult(false, "Не удалось открыть навигацию: ${error.message}")
        }
    }

    private fun readNotifications(): ToolResult {
        val component = ComponentName(context, JarvisNotificationListenerService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty().split(':').contains(component.flattenToString())
        if (!enabled) {
            return try {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                ToolResult(false, "Открыл настройки доступа к уведомлениям. Разрешите PocketMind JARVIS и повторите команду.")
            } catch (error: Exception) {
                ToolResult(false, "Не удалось открыть настройки уведомлений: ${error.message}")
            }
        }
        val latest = LocalNotificationCache.latest()
        return if (latest.isEmpty()) {
            ToolResult(true, "Новых сохранённых уведомлений пока нет.")
        } else {
            ToolResult(true, "Последние уведомления:\n" + latest.joinToString("\n"))
        }
    }

    private fun launchAppByName(appName: String): ToolResult {
        return try {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val matches = context.packageManager.queryIntentActivities(launcher, 0)
                .filter { it.loadLabel(context.packageManager).toString().equals(appName.trim(), ignoreCase = true) }
            val resolved = matches.singleOrNull()
                ?: return ToolResult(false, if (matches.isEmpty()) "Не нашёл установленное приложение «$appName»." else "Нашлось несколько приложений с таким названием.")
            val packageName = resolved.activityInfo.packageName
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return ToolResult(false, "Приложение «$appName» нельзя запустить.")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            ToolResult(true, "Открыл приложение «$appName».")
        } catch (error: Exception) {
            ToolResult(false, "Не удалось открыть приложение: ${error.message}")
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
