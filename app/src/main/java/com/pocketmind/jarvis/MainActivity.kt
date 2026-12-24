package com.pocketmind.jarvis

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            text = "JARVIS загружен. Локальные инструменты готовы."
            textSize = 18f
            setPadding(32, 32, 32, 24)
        }

        val batteryButton = Button(this).apply {
            text = "Проверить батарею"
            setOnClickListener {
                val result = AndroidToolExecutor(this@MainActivity)
                    .execute("battery_status")
                status.text = if (result.success) {
                    "Заряд: ${result.data["level_percent"]}%"
                } else result.message
            }
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
            addView(status)
            addView(batteryButton)
        }
        setContentView(layout)
    }
}
