package com.pocketmind.jarvis.models

import androidx.activity.ComponentActivity
import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.pocketmind.jarvis.llm.AdaptiveModelSelector
import com.pocketmind.jarvis.llm.DeviceCapabilityProfiler
import com.pocketmind.jarvis.llm.LocalModelCatalog
import com.pocketmind.jarvis.llm.LocalModelDispatcher
import com.pocketmind.jarvis.memory.MemoryStore
import com.pocketmind.jarvis.voice.VoskSpeechController
import java.io.File

class ModelsActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var qwenProgress: ProgressBar
    private lateinit var voskProgress: ProgressBar
    private lateinit var ocrProgress: ProgressBar
    private lateinit var embeddingProgress: ProgressBar
    private lateinit var embeddingStatus: TextView
    private lateinit var memoryIndexProgress: ProgressBar
    private lateinit var memoryIndexStatus: TextView
    private lateinit var memoryIndexButton: Button
    private lateinit var modelInventory: LinearLayout
    private val workManager by lazy { WorkManager.getInstance(this) }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importModel(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 40, 28, 28) }
        status = TextView(this).apply { text = "Модели хранятся локально в памяти приложения." }
        qwenProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        voskProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        ocrProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        embeddingProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        memoryIndexProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        layout.addView(status)
        layout.addView(TextView(this).apply {
            text = "Мульти-ИИ: диспетчер загружает одну GGUF за раз. Импортируйте дополнительные модели: имя файла с coder/code направляет запросы на программирование, translate/NLLB — на перевод. Vision: встроенный локальный анализ меток объектов и OCR латиницы и опционально кириллицы (Tesseract); это не полноценное мультимодальное понимание."
        })
        layout.addView(TextView(this).apply { text = "Qwen2.5 3B Instruct · Q4_K_M · около 1,9 ГБ" })
        layout.addView(TextView(this).apply {
            text = "Скорость на Helio G99: умеренная, ответы будут медленнее, чем у Qwen 1.5B. На флагманах с большим объёмом RAM и большим числом ядер модель раскроется лучше."
        })
        layout.addView(TextView(this).apply {
            text = "Лицензия Qwen Research: разрешено некоммерческое использование. Для коммерческого использования нужна отдельная лицензия Alibaba Cloud."
        })
        layout.addView(Button(this).apply {
            text = "Открыть лицензию Qwen"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/blob/main/LICENSE")))
            }
        })
        layout.addView(qwenProgress, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val qwenLicenseAccepted = CheckBox(this).apply {
            text = "Я ознакомился с лицензией Qwen и использую модель только в некоммерческих целях."
        }
        layout.addView(qwenLicenseAccepted)
        layout.addView(Button(this).apply {
            text = "Скачать Qwen 2.5 3B (Русский, ~1.9 ГБ)"
            isEnabled = false
            qwenLicenseAccepted.setOnCheckedChangeListener { _, checked -> isEnabled = checked }
            setOnClickListener {
                if (!qwenLicenseAccepted.isChecked) return@setOnClickListener
                enqueue(ModelDownloadWorker.UNIQUE_WORK, OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                    .setConstraints(networkConstraints()).build())
            }
        })
        layout.addView(Button(this).apply {
            text = "Отменить загрузку Qwen"
            setOnClickListener { workManager.cancelUniqueWork(ModelDownloadWorker.UNIQUE_WORK); status.text = "Отмена загрузки Qwen запрошена." }
        })
        layout.addView(Button(this).apply {
            text = "Удалить локальную модель Qwen"
            setOnClickListener {
                workManager.cancelUniqueWork(ModelDownloadWorker.UNIQUE_WORK)
                val qwenFile = File(filesDir, "models/${ModelDownloadWorker.MODEL_FILE}")
                qwenFile.delete()
                val preferences = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
                if (preferences.getString("selected_model_path", null) == qwenFile.absolutePath) {
                    preferences.edit().remove("selected_model_path").apply()
                }
                refreshModelInventory()
                status.text = "Локальная модель Qwen удалена."
            }
        })
        addRecommendedModels(layout)
        layout.addView(Button(this).apply {
            text = "Импортировать .gguf с телефона"
            setOnClickListener { modelPicker.launch(arrayOf("application/octet-stream", "*/*")) }
        })
        layout.addView(TextView(this).apply {
            text = "Установленные локальные модели · перед импортом проверьте лицензию выбранных весов; приложение не подтверждает права на сторонние GGUF"
        })
        modelInventory = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(modelInventory)
        layout.addView(TextView(this).apply { text = "Русский OCR · Tesseract tessdata_fast · около 4 МБ" })
        layout.addView(ocrProgress, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        layout.addView(Button(this).apply {
            text = "Скачать русскую OCR-модель"
            setOnClickListener {
                enqueue(RussianOcrModelDownloadWorker.UNIQUE_WORK,
                    OneTimeWorkRequestBuilder<RussianOcrModelDownloadWorker>().setConstraints(networkConstraints()).build())
            }
        })
        layout.addView(Button(this).apply {
            text = "Удалить русскую OCR-модель"
            setOnClickListener {
                workManager.cancelUniqueWork(RussianOcrModelDownloadWorker.UNIQUE_WORK)
                File(filesDir, "tesseract/tessdata/rus.traineddata").delete()
                status.text = "Русская OCR-модель удалена."
            }
        })
        layout.addView(TextView(this).apply { text = "Vosk · русская офлайн-модель · около 46 МБ" })
        layout.addView(voskProgress, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        layout.addView(Button(this).apply {
            text = "Скачать русскую голосовую модель Vosk (~45 МБ)"
            setOnClickListener {
                enqueue(VoskModelDownloadWorker.UNIQUE_WORK, OneTimeWorkRequestBuilder<VoskModelDownloadWorker>()
                    .setConstraints(networkConstraints()).build())
            }
        })
        layout.addView(Button(this).apply {
            text = "Отменить загрузку Vosk"
            setOnClickListener { workManager.cancelUniqueWork(VoskModelDownloadWorker.UNIQUE_WORK); status.text = "Отмена загрузки Vosk запрошена." }
        })
        layout.addView(Button(this).apply {
            text = "Удалить голосовую модель Vosk"
            setOnClickListener {
                workManager.cancelUniqueWork(VoskModelDownloadWorker.UNIQUE_WORK)
                File(filesDir, VoskModelDownloadWorker.MODEL_DIRECTORY).deleteRecursively()
                status.text = "Локальная модель Vosk удалена."
            }
        })
        layout.addView(TextView(this).apply {
            text = "Семантическая память · multilingual-e5-small Q8_0 · около 132 МБ · MIT · 94 языка"
        })
        embeddingStatus = TextView(this)
        layout.addView(embeddingStatus)
        layout.addView(TextView(this).apply {
            text = "Отдельная encoder-модель. При поиске памяти временно заменяет основную LLM в RAM; после этого JARVIS загрузит языковую модель обратно."
        })
        layout.addView(embeddingProgress, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        memoryIndexStatus = TextView(this)
        layout.addView(memoryIndexStatus)
        layout.addView(memoryIndexProgress, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        memoryIndexButton = Button(this).apply {
            text = "Индексировать старые записи памяти"
            setOnClickListener {
                if (!isEmbeddingModelVerified()) {
                    status.text = "Сначала скачайте и проверьте модель E5."
                    return@setOnClickListener
                }
                val request = OneTimeWorkRequestBuilder<MemoryIndexingWorker>().build()
                workManager.enqueueUniqueWork(
                    MemoryIndexingWorker.UNIQUE_WORK,
                    ExistingWorkPolicy.KEEP,
                    request
                )
                status.text = "Переиндексация старой памяти поставлена в очередь."
            }
        }
        layout.addView(memoryIndexButton)
        layout.addView(Button(this).apply {
            text = "Остановить индексацию памяти"
            setOnClickListener {
                workManager.cancelUniqueWork(MemoryIndexingWorker.UNIQUE_WORK)
                status.text = "Остановка индексации запрошена."
            }
        })
        layout.addView(Button(this).apply {
            text = "Скачать модель семантической памяти"
            setOnClickListener {
                enqueue(EmbeddingModelDownloadWorker.UNIQUE_WORK,
                    OneTimeWorkRequestBuilder<EmbeddingModelDownloadWorker>().setConstraints(networkConstraints()).build())
            }
        })
        layout.addView(Button(this).apply {
            text = "Отменить загрузку E5"
            setOnClickListener {
                workManager.cancelUniqueWork(EmbeddingModelDownloadWorker.UNIQUE_WORK)
                status.text = "Отмена загрузки E5 запрошена."
            }
        })
        layout.addView(Button(this).apply {
            text = "Удалить модель семантической памяти"
            setOnClickListener {
                workManager.cancelUniqueWork(EmbeddingModelDownloadWorker.UNIQUE_WORK)
                workManager.cancelUniqueWork(MemoryIndexingWorker.UNIQUE_WORK)
                File(filesDir, "models/" + EmbeddingModelDownloadWorker.MODEL_FILE).delete()
                getSharedPreferences("pocketmind_models", MODE_PRIVATE).edit()
                    .remove("embedding_model_sha256").apply()
                refreshEmbeddingStatus()
                status.text = "Модель семантической памяти удалена. Сохранённые векторы заметок останутся в локальной памяти."
            }
        })
        layout.addView(Button(this).apply { text = "Назад"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(layout) })
        observe(ModelDownloadWorker.UNIQUE_WORK, qwenProgress)
        observe(RecommendedModelsInstallWorker.UNIQUE_WORK, qwenProgress)
        observe(VoskModelDownloadWorker.UNIQUE_WORK, voskProgress)
        observe(RussianOcrModelDownloadWorker.UNIQUE_WORK, ocrProgress)
        observe(EmbeddingModelDownloadWorker.UNIQUE_WORK, embeddingProgress)
        observeMemoryIndexing()
        refreshModelInventory()
        refreshEmbeddingStatus()
        refreshMemoryIndexStatus()
    }

    private fun isEmbeddingModelVerified(): Boolean {
        val file = File(filesDir, "models/" + EmbeddingModelDownloadWorker.MODEL_FILE)
        val verified = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
            .getString("embedding_model_sha256", null) == LocalModelDispatcher.EMBEDDING_MODEL_SHA256
        return verified && file.isFile && file.length() >= LocalModelDispatcher.MIN_EMBEDDING_MODEL_BYTES
    }

    private fun refreshMemoryIndexStatus() {
        if (!::memoryIndexStatus.isInitialized) return
        val stats = MemoryStore(this).memoryIndexStats()
        memoryIndexStatus.text = "Индекс памяти: ${stats.embedded} из ${stats.total}; без векторов — ${stats.pending}."
        if (::memoryIndexButton.isInitialized) {
            memoryIndexButton.isEnabled = isEmbeddingModelVerified() && stats.pending > 0
        }
    }

    private fun observeMemoryIndexing() {
        workManager.getWorkInfosForUniqueWorkLiveData(MemoryIndexingWorker.UNIQUE_WORK).observe(this) { infos ->
            val info = infos.firstOrNull() ?: return@observe
            memoryIndexProgress.progress = info.progress.getInt("progress", if (info.state == WorkInfo.State.SUCCEEDED) 100 else 0)
            val indexed = info.progress.getInt("indexed", info.outputData.getInt("indexed", 0))
            val total = info.progress.getInt("total", info.outputData.getInt("total", 0))
            memoryIndexStatus.text = when (info.state) {
                WorkInfo.State.ENQUEUED -> "Переиндексация ожидает запуска…"
                WorkInfo.State.RUNNING -> "Переиндексация памяти: $indexed из $total · ${memoryIndexProgress.progress}%"
                WorkInfo.State.SUCCEEDED -> "Переиндексация завершена: $indexed из $total записей обработано."
                WorkInfo.State.FAILED -> "Индексация не завершена: ${info.outputData.getString("message") ?: "проверьте модель E5"}"
                WorkInfo.State.CANCELLED -> "Индексация отменена. Уже сохранённые векторы сохранены."
                else -> "Подготовка индекса памяти…"
            }
            if (info.state.isFinished) refreshMemoryIndexStatus()
        }
    }

    private fun refreshEmbeddingStatus() {
        if (!::embeddingStatus.isInitialized) return
        val file = File(filesDir, "models/" + EmbeddingModelDownloadWorker.MODEL_FILE)
        val verified = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
            .getString("embedding_model_sha256", null) == LocalModelDispatcher.EMBEDDING_MODEL_SHA256
        embeddingStatus.text = if (verified && file.isFile && file.length() >= LocalModelDispatcher.MIN_EMBEDDING_MODEL_BYTES) {
            "Семантическая модель установлена · ${file.length() / (1024 * 1024)} МБ"
        } else "Семантическая модель не установлена · доступен лексический поиск"
        refreshMemoryIndexStatus()
    }

    private fun refreshModelInventory() {
        if (!::modelInventory.isInitialized) return
        modelInventory.removeAllViews()
        val folder = File(filesDir, "models")
        val models = LocalModelCatalog.installedIn(folder, filesDir, cacheDir, File(cacheDir, "models"))
        val modelPreferences = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
        val manualSelection = modelPreferences.getString("model_selection_mode", "auto") == "manual"
        val selected = if (manualSelection) modelPreferences.getString("selected_model_path", null)
            else AdaptiveModelSelector.select(
                DeviceCapabilityProfiler.profile(this), models, null
            ).file?.absolutePath
        if (models.isEmpty()) {
            modelInventory.addView(TextView(this).apply {
                text = "Пока нет импортированных GGUF. Загрузите Qwen или импортируйте совместимую модель."
            })
            return
        }
        models.forEach { model ->
            val name = model.name.lowercase()
            val role = when {
                listOf("coder", "code", "starcoder", "deepseek").any { name.contains(it) } -> "Специалист: код"
                listOf("translate", "translation", "nllb", "madlad").any { name.contains(it) } -> "Специалист: перевод"
                else -> "Общая модель"
            }
            val isSelected = model.absolutePath == selected
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            row.addView(TextView(this).apply {
                val sizeMb = model.length().toDouble() / (1024.0 * 1024.0)
                text = role + " · " + String.format(java.util.Locale.ROOT, "%.1f", sizeMb) +
                    " МБ\n" + model.name + if (isSelected) "\n" + if (manualSelection) "Выбрана вручную" else "Выбрана автоматически" else ""
            })
            if (!isSelected) {
                row.addView(Button(this).apply {
                    text = "Сделать основной"
                    setOnClickListener {
                        getSharedPreferences("pocketmind_models", MODE_PRIVATE).edit()
                            .putString("selected_model_path", model.absolutePath)
                            .putString("model_selection_mode", "manual").apply()
                        refreshModelInventory()
                        status.text = "Основная модель изменена. Специалисты кода и перевода выбираются автоматически по имени файла."
                    }
                })
            }
            modelInventory.addView(row)
        }
    }

    private fun addRecommendedModels(layout: LinearLayout) {
        layout.addView(TextView(this).apply {
            text = "Рекомендуемые локальные модели · Gemma 3 2B не выпускается: для 2B доступна Gemma 2, для Gemma 3 — 4B."
            textSize = 17f
        })
        val bundleConsent = CheckBox(this).apply {
            text = "Я ознакомился с лицензиями всех четырёх моделей; принимаю условия Gemma и использую Qwen 3B только в разрешённых лицензией некоммерческих целях."
        }
        layout.addView(bundleConsent)
        layout.addView(Button(this).apply {
            text = "Установить весь каталог автоматически · около 7,37 ГБ · только Wi-Fi"
            isEnabled = false
            bundleConsent.setOnCheckedChangeListener { _, checked -> isEnabled = checked }
            setOnClickListener {
                if (!bundleConsent.isChecked) return@setOnClickListener
                val prefs = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
                val acceptance = prefs.edit()
                RecommendedModelCatalog.all.forEach { model ->
                    acceptance.putBoolean("bundle_license_accepted_" + model.id, true)
                    if (model.license.startsWith("Gemma")) {
                        acceptance.putBoolean("gemma_terms_accepted_" + model.id, true)
                    }
                }
                acceptance.apply()
                val request = OneTimeWorkRequestBuilder<RecommendedModelsInstallWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.UNMETERED)
                            .build()
                    )
                    .build()
                enqueue(RecommendedModelsInstallWorker.UNIQUE_WORK, request)
                observe(RecommendedModelsInstallWorker.UNIQUE_WORK, qwenProgress)
            }
        })
        layout.addView(Button(this).apply {
            text = "Отменить установку всего каталога"
            setOnClickListener {
                workManager.cancelUniqueWork(RecommendedModelsInstallWorker.UNIQUE_WORK)
                status.text = "Отмена установки каталога запрошена."
            }
        })
        layout.addView(Button(this).apply {
            text = "Автоматически выбирать лучшую модель для устройства"
            setOnClickListener {
                getSharedPreferences("pocketmind_models", MODE_PRIVATE).edit()
                    .putString("model_selection_mode", "auto")
                    .remove("selected_model_path")
                    .apply()
                refreshModelInventory()
                activateSelectedModel()
                status.text = "Автовыбор включён: модель и профиль подбираются по свободной RAM, CPU и тепловому состоянию."
            }
        })
        RecommendedModelCatalog.all
            .filterNot { it.id == ModelDownloadWorker.DEFAULT_MODEL_ID }
            .forEach { model ->
                val sizeGb = model.sizeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
                layout.addView(TextView(this).apply {
                    text = "${model.title} · около ${String.format(java.util.Locale.ROOT, "%.2f", sizeGb)} ГБ\nЛицензия: ${model.license}\n${model.deviceGuidance}"
                    setPadding(0, 12, 0, 4)
                })
                layout.addView(Button(this).apply {
                    text = "Открыть лицензию / условия"
                    setOnClickListener {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(model.licenseUrl)))
                    }
                })
                val requiresGemmaConsent = model.license.startsWith("Gemma")
                val consent = CheckBox(this).apply {
                    text = if (requiresGemmaConsent) "Я ознакомился с условиями Google Gemma и принимаю их." else "Я ознакомился с лицензией модели."
                    isChecked = !requiresGemmaConsent
                }
                layout.addView(consent)
                layout.addView(Button(this).apply {
                    text = "Скачать ${model.title}"
                    isEnabled = consent.isChecked
                    consent.setOnCheckedChangeListener { _, checked -> isEnabled = checked }
                    setOnClickListener {
                        if (!consent.isChecked) return@setOnClickListener
                        if (requiresGemmaConsent) {
                            getSharedPreferences("pocketmind_models", MODE_PRIVATE).edit()
                                .putBoolean("gemma_terms_accepted_${model.id}", true).apply()
                        }
                        val workName = "pocketmind-model-${model.id}"
                        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                            .setInputData(workDataOf(ModelDownloadWorker.INPUT_MODEL_ID to model.id))
                            .setConstraints(networkConstraints())
                            .build()
                        enqueue(workName, request)
                        observe(workName, qwenProgress)
                    }
                })
            }
    }

    private fun networkConstraints() =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun enqueue(name: String, request: OneTimeWorkRequest) {
        workManager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
        status.text = "Загрузка поставлена в очередь."
    }

    private fun observe(name: String, progress: ProgressBar) {
        workManager.getWorkInfosForUniqueWorkLiveData(name).observe(this) { infos ->
            val info = infos.firstOrNull() ?: return@observe
            progress.progress = info.progress.getInt("progress", if (info.state == WorkInfo.State.SUCCEEDED) 100 else 0)
            if (info.state == WorkInfo.State.SUCCEEDED && (name == ModelDownloadWorker.UNIQUE_WORK || name == RecommendedModelsInstallWorker.UNIQUE_WORK || name.startsWith("pocketmind-model-"))) {
                refreshModelInventory()
                activateSelectedModel()
            }
            if (info.state == WorkInfo.State.SUCCEEDED && name == VoskModelDownloadWorker.UNIQUE_WORK) {
                lifecycleScope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { VoskSpeechController(this@ModelsActivity).validateInstalledModel() }
                    }.onSuccess {
                        status.text = "Русская модель Vosk распакована и успешно инициализирована."
                    }.onFailure {
                        status.text = "Модель Vosk распакована, но проверка не прошла: ${it.message}"
                    }
                }
            }
            if (name == EmbeddingModelDownloadWorker.UNIQUE_WORK &&
                (info.state == WorkInfo.State.SUCCEEDED || info.state == WorkInfo.State.FAILED ||
                    info.state == WorkInfo.State.CANCELLED)) {
                refreshEmbeddingStatus()
            }
            status.text = when (info.state) {
                WorkInfo.State.ENQUEUED -> "Ожидание сети…"
                WorkInfo.State.RUNNING -> "Загрузка: ${progress.progress}% · ${info.progress.getString("speed") ?: "скорость вычисляется"}"
                WorkInfo.State.SUCCEEDED -> "Загрузка завершена."
                WorkInfo.State.FAILED -> "Ошибка загрузки. Проверьте сеть и повторите."
                WorkInfo.State.CANCELLED -> "Загрузка отменена."
                else -> "Подготовка…"
            }
        }
    }

    private fun importModel(uri: Uri) {
        lifecycleScope.launch {
            status.text = "Копирование GGUF в приватное хранилище…"
            runCatching {
                withContext(Dispatchers.IO) {
                    val name = queryName(uri).substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
                    require(name.endsWith(".gguf", true)) { "Выбранный файл не имеет расширения .gguf." }
                    val folder = File(filesDir, "models").apply { mkdirs() }
                    val base = name.substringBeforeLast('.', name)
                    val extension = name.substringAfterLast('.', "gguf")
                    var target = File(folder, name)
                    var suffix = 2
                    while (target.exists()) {
                        target = File(folder, base + "-" + suffix + "." + extension)
                        suffix++
                    }
                    val temporary = File(folder, target.name + ".part")
                    try {
                        contentResolver.openInputStream(uri).use { input ->
                            requireNotNull(input) { "Не удалось открыть выбранный файл." }
                            temporary.outputStream().buffered().use { output -> input.copyTo(output) }
                        }
                        require(temporary.length() > 0L) { "Выбранный GGUF пуст." }
                        check(temporary.renameTo(target)) { "Не удалось завершить импорт модели." }
                    } finally {
                        temporary.delete()
                    }
                    getSharedPreferences("pocketmind_models", MODE_PRIVATE)
                        .edit()
                        .putString("selected_model_path", target.absolutePath)
                        .putString("model_selection_mode", "manual")
                        .apply()
                    target
                }
            }.onSuccess { imported ->
                status.text = "GGUF импортирован. Загружаю модель в нативный движок…"
                refreshModelInventory()
                activateModelFile(imported)
            }.onFailure { status.text = "Ошибка импорта: ${it.message}" }
        }
    }

    private fun activateSelectedModel() {
        val preferences = getSharedPreferences("pocketmind_models", MODE_PRIVATE)
        val manual = preferences.getString("model_selection_mode", "auto") == "manual"
        val selected = if (manual) {
            preferences.getString("selected_model_path", null)?.let(::File)
        } else {
            val folder = File(filesDir, "models")
            val installed = LocalModelCatalog.installedIn(folder, filesDir, cacheDir, File(cacheDir, "models"))
            AdaptiveModelSelector.select(DeviceCapabilityProfiler.profile(this), installed).file
        } ?: return
        activateModelFile(selected)
    }

    private fun activateModelFile(file: File) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    LocalModelDispatcher(this@ModelsActivity).activateModel(file)
                }
            }.onSuccess {
                status.text = "Модель активирована в локальном движке: ${file.name}"
            }.onFailure {
                status.text = "GGUF сохранена и выбрана, но не загружена в RAM: ${it.message}"
            }
        }
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0) ?: "model.gguf"
        }
        return "model.gguf"
    }
}
