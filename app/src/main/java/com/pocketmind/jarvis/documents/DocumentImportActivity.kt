package com.pocketmind.jarvis.documents

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DocumentImportActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var summaryButton: Button
    private var imported: ImportedDocument? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importDocument(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(28), dp(18), dp(18))
            setBackgroundColor(Color.rgb(9, 11, 14))
        }
        root.addView(TextView(this).apply {
            text = "ДОКУМЕНТЫ"
            textSize = 20f
            setTextColor(Color.rgb(235, 241, 248))
        })
        root.addView(TextView(this).apply {
            text = "Импортируйте TXT, Markdown или PDF. Текст извлекается на устройстве и передаётся выбранной локальной GGUF-модели для саммари."
            textSize = 13f
            setTextColor(Color.rgb(165, 180, 199))
            setPadding(0, dp(10), 0, dp(12))
        })
        root.addView(Button(this).apply {
            text = "Выбрать документ"
            setOnClickListener { picker.launch(arrayOf("text/plain", "text/markdown", "application/pdf", "application/octet-stream", "*/*")) }
        })
        status = TextView(this).apply {
            text = "Файл ещё не выбран. Максимальный размер — 12 МБ; PDF — до 100 страниц."
            setTextColor(Color.rgb(165, 180, 199))
            setPadding(0, dp(12), 0, dp(8))
        }
        root.addView(status)
        val scroll = ScrollView(this)
        preview = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(222, 230, 240))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.rgb(18, 22, 29))
            text = "Здесь появится извлечённый текст."
        }
        scroll.addView(preview)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        summaryButton = Button(this).apply {
            text = "Спросить JARVIS — саммари"
            isEnabled = false
            setOnClickListener {
                val document = imported ?: return@setOnClickListener
                startActivity(Intent(this@DocumentImportActivity, com.pocketmind.jarvis.MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_DOCUMENT_NAME, document.name)
                    putExtra(EXTRA_DOCUMENT_TEXT, document.text)
                })
                finish()
            }
        }
        root.addView(summaryButton)
        setContentView(root)
    }

    private fun importDocument(uri: android.net.Uri) {
        summaryButton.isEnabled = false
        status.text = "Извлекаю текст локально…"
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { DocumentTextExtractor.extract(this@DocumentImportActivity, uri) }
            }.onSuccess { document ->
                imported = document
                status.text = document.name + " • " + document.text.length + " символов • обработано на устройстве"
                preview.text = document.text.take(6_000) + if (document.text.length > 6_000) "\n\n… предпросмотр сокращён; модели будет передан доступный текст целиком." else ""
                summaryButton.isEnabled = true
            }.onFailure { error ->
                imported = null
                status.text = "Не удалось импортировать документ."
                preview.text = error.message ?: "Неизвестная ошибка чтения файла."
                Toast.makeText(this@DocumentImportActivity, preview.text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_DOCUMENT_NAME = "pocketmind.document.name"
        const val EXTRA_DOCUMENT_TEXT = "pocketmind.document.text"
    }
}
