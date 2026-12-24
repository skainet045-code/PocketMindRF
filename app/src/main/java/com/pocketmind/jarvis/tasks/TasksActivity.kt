package com.pocketmind.jarvis.tasks

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import java.text.DateFormat
import java.util.Date

class TasksActivity : ComponentActivity() {
    private lateinit var list: LinearLayout
    private lateinit var input: EditText
    private val dao by lazy { TaskDatabase.getInstance(this).taskDao() }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(18))
            setBackgroundColor(Color.rgb(9, 11, 14))
        }
        root.addView(TextView(this).apply {
            text = "МОИ ЗАДАЧИ"
            textSize = 20f
            setTextColor(Color.rgb(235, 241, 248))
            setPadding(0, 0, 0, dp(12))
        })
        input = EditText(this).apply {
            hint = "Завтра в 9 купить масло и позвонить"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        root.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(Button(this).apply {
            text = "Добавить задачу"
            setOnClickListener { addTasks() }
        })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        lifecycleScope.launch { dao.observeAll().collect(::render) }
    }

    private fun addTasks() {
        val raw = input.text.toString().trim()
        if (raw.isBlank()) return
        val command = if (raw.startsWith("запиши", true) || raw.startsWith("добавь", true) || raw.startsWith("создай", true)) raw else "Запиши: $raw"
        val drafts = TaskCaptureParser.parse(command)
        if (drafts == null) {
            Toast.makeText(this, "Не удалось разобрать список задач.", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        lifecycleScope.launch {
            drafts.forEach { draft ->
                val id = dao.insert(draft.toEntity())
                TaskReminderScheduler.schedule(this@TasksActivity, id, draft.title, draft.dueAtMillis)
            }
            input.text.clear()
            Toast.makeText(this@TasksActivity, "Сохранено задач: " + drafts.size, Toast.LENGTH_SHORT).show()
        }
    }

    private fun render(tasks: List<TaskEntity>) {
        list.removeAllViews()
        if (tasks.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Пока нет задач. Добавьте несколько одной фразой: «Запиши: завтра в 9 заехать на сервис, купить масло и позвонить поставщику»."
                setTextColor(Color.LTGRAY)
                setPadding(0, dp(18), 0, dp(18))
            })
            return
        }
        tasks.groupBy { it.category }.forEach { (category, grouped) ->
            list.addView(TextView(this).apply {
                text = category.uppercase()
                textSize = 12f
                setTextColor(Color.rgb(115, 188, 255))
                setPadding(0, dp(18), 0, dp(6))
            })
            grouped.forEach { task ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    setBackgroundColor(Color.rgb(18, 22, 29))
                }
                row.addView(CheckBox(this).apply {
                    text = task.title
                    isChecked = task.completed
                    setTextColor(if (task.completed) Color.GRAY else Color.WHITE)
                    setOnCheckedChangeListener { _, checked ->
                        lifecycleScope.launch {
                            dao.setCompleted(task.id, checked)
                            if (checked) TaskReminderScheduler.cancel(this@TasksActivity, task.id)
                        }
                    }
                })
                task.dueAtMillis?.let { due ->
                    row.addView(TextView(this).apply {
                        text = "Напоминание: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(due))
                        textSize = 11f
                        setTextColor(Color.LTGRAY)
                        setPadding(dp(34), 0, 0, 0)
                    })
                }
                row.addView(Button(this).apply {
                    text = "Удалить"
                    setOnClickListener {
                        lifecycleScope.launch {
                            dao.delete(task.id)
                            TaskReminderScheduler.cancel(this@TasksActivity, task.id)
                        }
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
                list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
