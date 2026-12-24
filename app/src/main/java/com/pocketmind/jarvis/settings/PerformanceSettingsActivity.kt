package com.pocketmind.jarvis.settings

import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.pocketmind.jarvis.llm.AdaptiveModelSelector
import com.pocketmind.jarvis.llm.DeviceCapabilityProfiler
import com.pocketmind.jarvis.llm.ModelRuntimeSettings
import java.util.Locale

class PerformanceSettingsActivity : ComponentActivity() {
    private lateinit var threadValue: TextView
    private lateinit var contextValue: TextView
    private lateinit var deviceInfo: TextView
    private lateinit var threadSeek: SeekBar
    private lateinit var contextSeek: SeekBar
    private var maxSafeContext = 1024

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(20))
            setBackgroundColor(Color.rgb(9, 11, 14))
        }
        root.addView(TextView(this).apply {
            text = "ПРОИЗВОДИТЕЛЬНОСТЬ"
            textSize = 20f
            setTextColor(Color.rgb(235, 241, 248))
        })
        deviceInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(165, 180, 199))
            setPadding(0, dp(12), 0, dp(18))
        }
        root.addView(deviceInfo)
        root.addView(TextView(this).apply {
            text = "Потоки CPU"
            textSize = 15f
            setTextColor(Color.WHITE)
        })
        threadValue = valueLabel()
        root.addView(threadValue)
        threadSeek = SeekBar(this).apply { max = 6 }
        root.addView(threadSeek)
        threadSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                threadValue.text = (progress + 2).toString() + " поток(а)"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        root.addView(TextView(this).apply {
            text = "Размер контекста"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, dp(14), 0, 0)
        })
        contextValue = valueLabel()
        root.addView(contextValue)
        contextSeek = SeekBar(this).apply { max = 28 }
        root.addView(contextSeek)
        contextSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val requested = 1024 + progress * 256
                val effective = minOf(requested, maxSafeContext)
                contextValue.text = if (effective == requested) requested.toString() + " токенов" else requested.toString() + " запрошено • " + effective + " безопасный предел"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        root.addView(TextView(this).apply {
            text = "Контекст ограничивается автоматическим безопасным профилем устройства. При перегреве или энергосбережении JARVIS дополнительно снижает нагрузку."
            textSize = 12f
            setTextColor(Color.rgb(145, 160, 180))
            setPadding(0, dp(12), 0, dp(18))
        })
        root.addView(Button(this).apply {
            text = "Сохранить настройки"
            setOnClickListener {
                val threads = threadSeek.progress + 2
                val contextTokens = 1024 + contextSeek.progress * 256
                ModelRuntimeSettings.save(this@PerformanceSettingsActivity, threads, contextTokens)
                refreshValues()
                statusMessage("Настройки сохранены. Они применятся при следующем запросе к модели.")
            }
        })
        root.addView(Button(this).apply {
            text = "Сбросить на авто-подбор"
            setOnClickListener {
                ModelRuntimeSettings.reset(this@PerformanceSettingsActivity)
                refreshValues()
                statusMessage("Автоматический подбор восстановлен.")
            }
        })
        setContentView(root)
        refreshValues()
    }

    private fun refreshValues() {
        val profile = DeviceCapabilityProfiler.profile(this)
        val automatic = AdaptiveModelSelector.runtimeFor(profile)
        maxSafeContext = automatic.contextTokens
        val savedThreads = ModelRuntimeSettings.requestedThreads(this, automatic).coerceIn(2, 8)
        val savedContext = ModelRuntimeSettings.requestedContext(this, automatic).coerceIn(1024, 8192)
        threadSeek.progress = savedThreads - 2
        contextSeek.progress = ((savedContext - 1024) / 256).coerceIn(0, 28)
        threadValue.text = "$savedThreads поток(а)"
        val effectiveContext = minOf(savedContext, maxSafeContext)
        contextValue.text = if (effectiveContext == savedContext) {
            "$savedContext токенов"
        } else {
            "$savedContext запрошено • $effectiveContext безопасный предел"
        }
        val totalGb = profile.totalRamBytes / (1024.0 * 1024.0 * 1024.0)
        val freeGb = profile.availableRamBytes / (1024.0 * 1024.0 * 1024.0)
        val thermal = when (profile.thermalStatus) {
            0 -> "нормальная"
            1 -> "лёгкая"
            2 -> "умеренная"
            3 -> "сильная"
            4 -> "критическая"
            5 -> "аварийная"
            6 -> "выключение"
            else -> "нет данных"
        }
        deviceInfo.text = String.format(
            Locale.getDefault(),
            "RAM: %.1f ГБ всего / %.1f ГБ свободно\nCPU: %d ядер • ABI: %s\nТемпературный статус: %s • Энергосбережение: %s\nАвтопрофиль: %d потоков / %d токенов%s",
            totalGb, freeGb, profile.processorCount, profile.abi, thermal,
            if (profile.batterySaver) "включено" else "выключено",
            automatic.decodeThreads, automatic.contextTokens,
            if (ModelRuntimeSettings.isEnabled(this)) " • ручные настройки сохранены" else " • авто"
        )
    }

    private fun valueLabel() = TextView(this).apply {
        textSize = 13f
        setTextColor(Color.rgb(115, 188, 255))
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun statusMessage(message: String) {
        deviceInfo.text = deviceInfo.text.toString().substringBefore("\n\n") + "\n\n" + message
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
