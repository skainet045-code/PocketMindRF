package com.pocketmind.jarvis

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.pocketmind.jarvis.agent.AgentCore
import com.pocketmind.jarvis.agent.ToolCall
import com.pocketmind.jarvis.agent.ToolRegistry

/**
 * Minimal offline control surface. Every action starts from an explicit UI tap.
 * Elevated-risk actions require a second, separate confirmation tap.
 */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var agent: AgentCore
    private var nextCallId = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        agent = AgentCore(ToolRegistry(), AndroidToolExecutor(this))

        status = TextView(this).apply {
            text = "PocketMind готов. Выберите локальное действие."
            textSize = 18f
            setPadding(24, 24, 24, 24)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
            addView(status)
            addView(actionButton("Проверить батарею", "battery_status"))
            addView(actionButton("Увеличить громкость", "volume_up"))
            addView(actionButton("Уменьшить громкость", "volume_down"))
            addView(actionButton("Отключить звук", "volume_mute"))
        }
        setContentView(layout)
    }

    private fun actionButton(label: String, toolName: String) = Button(this).apply {
        text = label
        setOnClickListener {
            val call = ToolCall(
                id = "ui-${++nextCallId}",
                name = toolName
            )
            inspectAndRun(call)
        }
    }

    private fun inspectAndRun(call: ToolCall) {
        val inspection = agent.inspect(call)
        if (!inspection.accepted) {
            status.text = inspection.message
            return
        }

        if (inspection.confirmationRequired) {
            status.text = inspection.message
            AlertDialog.Builder(this)
                .setTitle("Подтверждение действия")
                .setMessage(inspection.message)
                .setNegativeButton("Отмена") { _, _ ->
                    status.text = "Действие отменено."
                }
                .setPositiveButton("Подтвердить") { _, _ ->
                    // Execute the exact immutable call that was inspected and shown.
                    val result = agent.executeFromUserAction(call, userConfirmed = true)
                    showResult(call, result)
                }
                .show()
        } else {
            // Low-risk tools are executed only in response to this explicit button tap.
            val result = agent.executeFromUserAction(call, userConfirmed = false)
            showResult(call, result)
        }
    }

    private fun showResult(
        call: ToolCall,
        reply: com.pocketmind.jarvis.agent.AgentReply
    ) {
        val battery = reply.data["level_percent"]
        status.text = if (reply.accepted && call.name == "battery_status" && battery != null) {
            "Заряд батареи: $battery%"
        } else {
            reply.message
        }
    }
}
