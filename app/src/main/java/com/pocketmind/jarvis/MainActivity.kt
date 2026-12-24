package com.pocketmind.jarvis

import android.Manifest
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.app.AlertDialog
import androidx.activity.ComponentActivity
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.Switch
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.pocketmind.jarvis.agent.AgentCore
import com.pocketmind.jarvis.agent.CognitiveEngine
import com.pocketmind.jarvis.agent.AgentReply
import com.pocketmind.jarvis.agent.ToolCall
import com.pocketmind.jarvis.agent.TaskPlanner
import com.pocketmind.jarvis.agent.AgentTaskPlan
import com.pocketmind.jarvis.agent.PlanExecutor
import com.pocketmind.jarvis.agent.VoiceCommandParser
import com.pocketmind.jarvis.agent.IntentRouter
import com.pocketmind.jarvis.agent.AssistantIntent
import com.pocketmind.jarvis.agent.ResponseReflector
import com.pocketmind.jarvis.agent.Readiness
import com.pocketmind.jarvis.agent.RuntimeReadiness
import com.pocketmind.jarvis.agent.SelfAwareness
import com.pocketmind.jarvis.agent.ToolRegistry
import com.pocketmind.jarvis.llm.LlamaBridge
import com.pocketmind.jarvis.llm.GenerationEvent
import com.pocketmind.jarvis.llm.LocalModelDispatcher
import com.pocketmind.jarvis.llm.AdaptiveModelSelector
import com.pocketmind.jarvis.llm.DeviceCapabilityProfiler
import com.pocketmind.jarvis.memory.MemoryStore
import com.pocketmind.jarvis.memory.RememberCommandParser
import com.pocketmind.jarvis.voice.SentenceChunker
import com.pocketmind.jarvis.models.ModelsActivity
import com.pocketmind.jarvis.tasks.TasksActivity
import com.pocketmind.jarvis.tasks.TaskDatabase
import com.pocketmind.jarvis.tasks.TaskCaptureParser
import com.pocketmind.jarvis.tasks.TaskReminderScheduler
import com.pocketmind.jarvis.documents.DocumentImportActivity
import com.pocketmind.jarvis.documents.DocumentTextProcessor
import com.pocketmind.jarvis.settings.PerformanceSettingsActivity
import com.pocketmind.jarvis.vision.LocalVisionAnalyzer
import com.pocketmind.jarvis.voice.AssistantTts
import com.pocketmind.jarvis.voice.VoskSpeechController
import com.pocketmind.jarvis.search.DeepWebSearchEngine
import com.pocketmind.jarvis.search.RetrievedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var transcript: LinearLayout
    private lateinit var transcriptScroll: ScrollView
    private var activeBubble: TextView? = null
    private lateinit var diagnosticsView: TextView
    private lateinit var promptInput: EditText
    private lateinit var memory: MemoryStore
    private lateinit var agentCore: AgentCore
    private var pendingToolCall: ToolCall? = null
    private var pendingToolConfirmed = false
    private var pendingPlan: AgentTaskPlan? = null
    private var pendingPlanConfirmedIds: Set<String> = emptySet()
    private var lastToolReply: AgentReply? = null
    private lateinit var tts: AssistantTts
    private lateinit var speech: VoskSpeechController
    private lateinit var microphoneButton: Button
    private lateinit var stopGenerationButton: Button
    private var generationJob: Job? = null
    private var listening = false
    private val cognitiveEngine = CognitiveEngine()
    private lateinit var modelDispatcher: LocalModelDispatcher
    private lateinit var visionAnalyzer: LocalVisionAnalyzer
    private var pendingVisionContext: String? = null
    private lateinit var webSearchSwitch: Switch
    private val deepWebSearchEngine by lazy { DeepWebSearchEngine() }
    @Volatile private var activeWebSearch = false

    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) analyzeImage(uri)
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecognition() else toast("Для распознавания нужна запись с микрофона.")
    }

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val call = pendingToolCall
        val confirmed = pendingToolConfirmed
        pendingToolCall = null
        pendingToolConfirmed = false
        if (call != null) {
            if (granted) executeToolCall(call, confirmed)
            else appendTranscript("JARVIS: Действие не выполнено: разрешение CAMERA не предоставлено.\n\n")
            return@registerForActivityResult
        }
        val plan = pendingPlan
        val confirmedIds = pendingPlanConfirmedIds
        pendingPlan = null
        pendingPlanConfirmedIds = emptySet()
        if (plan != null) {
            if (granted) executeReviewedPlan(plan, confirmedIds)
            else appendTranscript("JARVIS: План отменён: разрешение CAMERA не предоставлено.\n\n")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memory = MemoryStore(this)
        modelDispatcher = LocalModelDispatcher(this)
        visionAnalyzer = LocalVisionAnalyzer(this)
        tts = AssistantTts(this) {
            runOnUiThread {
                if (::diagnosticsView.isInitialized) refreshSelfAwareness()
            }
        }
        speech = VoskSpeechController(this)
        agentCore = AgentCore(ToolRegistry(), AndroidToolExecutor(this))

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.rgb(9, 11, 14)
        window.navigationBarColor = Color.rgb(9, 11, 14)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = false
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(9, 11, 14))
            clipToPadding = false
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(4))
        }
        headerRow.addView(TextView(this).apply {
            text = "POCKETMIND  /  JARVIS"
            textSize = 16f
            setTextColor(Color.rgb(235, 241, 248))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.06f
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        webSearchSwitch = Switch(this).apply {
            text = "Поиск в интернете"
            textSize = 10f
            setTextColor(Color.rgb(190, 205, 222))
            contentDescription = "Разрешить поиск в интернете"
            isChecked = getSharedPreferences("pocketmind_privacy", MODE_PRIVATE)
                .getBoolean("web_search_enabled", false)
            setOnCheckedChangeListener { _, enabled ->
                getSharedPreferences("pocketmind_privacy", MODE_PRIVATE).edit()
                    .putBoolean("web_search_enabled", enabled).apply()
                if (!enabled && activeWebSearch) generationJob?.cancel()
                toast(if (enabled) "Веб-поиск разрешён. Запросы отправляются открытым поисковым сайтам." else "Веб-поиск выключен. JARVIS работает локально.")
            }
        }
        headerRow.addView(webSearchSwitch)
        root.addView(headerRow)

        val actionStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(8), dp(6))
        }
        actionStrip.addView(actionButton("PERF", compact = true).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, PerformanceSettingsActivity::class.java)) }
        })
        actionStrip.addView(actionButton("ДОК", compact = true).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, DocumentImportActivity::class.java)) }
        })
        actionStrip.addView(actionButton("ЗАДАЧИ", compact = true).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, TasksActivity::class.java)) }
        })
        actionStrip.addView(actionButton("МОДЕЛИ", compact = true).apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, ModelsActivity::class.java)) }
        })
        actionStrip.addView(actionButton("СТАТУС", compact = true).apply {
            setOnClickListener {
                diagnosticsView.visibility =
                    if (diagnosticsView.visibility == android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE
                refreshSelfAwareness()
            }
        })
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(actionStrip, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        diagnosticsView = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.rgb(171, 185, 202))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(Color.rgb(18, 22, 29), Color.rgb(40, 49, 62), 16)
            text = "Самодиагностика: состояние не проверено."
            visibility = android.view.View.GONE
        }
        root.addView(diagnosticsView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        transcriptScroll = ScrollView(this).apply {
            setFillViewport(true)
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            setPadding(0, dp(4), 0, dp(12))
        }
        transcript = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(12))
        }
        transcriptScroll.addView(transcript)
        root.addView(transcriptScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        addMessageBubble("История хранится на устройстве. Выберите модель на экране «Модели».", user = false)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(2))
        }
        promptInput = EditText(this).apply {
            hint = "Напишите сообщение…"
            minLines = 1
            maxLines = 1
            textSize = 15f
            setTextColor(Color.rgb(237, 242, 248))
            setHintTextColor(Color.rgb(116, 130, 148))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedBackground(Color.rgb(18, 22, 29), Color.rgb(43, 53, 67), 22)
            setSingleLine(true)
        }
        composer.addView(promptInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        composer.addView(actionButton("📷").apply {
            contentDescription = "Выбрать фото"
            setOnClickListener { imagePicker.launch(arrayOf("image/*")) }
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(4) })
        microphoneButton = actionButton("🎙").apply {
            contentDescription = "Слушать"
            setOnClickListener { requestMicrophone() }
        }
        composer.addView(microphoneButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(3) })
        stopGenerationButton = actionButton("➤", primary = true).apply {
            contentDescription = "Отправить"
            setOnClickListener {
                if (generationJob?.isActive == true) {
                    generationJob?.cancel()
                    text = "➤"
                    isEnabled = true
                } else {
                    sendMessage()
                }
            }
        }
        composer.addView(stopGenerationButton, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(4) })
        root.addView(composer)

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val status = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navigation = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(dp(18), status.top, dp(18), maxOf(navigation.bottom, ime.bottom) + dp(10))
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        refreshSelfAwareness()
        handleIncomingDocument(intent)
    }

    override fun onResume() {
        super.onResume()
        if (::diagnosticsView.isInitialized) refreshSelfAwareness()
    }

    private fun refreshSelfAwareness() {
        // A model file being installed and a JNI library being loadable are
        // independent facts. Do not report the native engine unavailable just
        // because the user has not downloaded/selected a GGUF yet.
        val modelFileAvailable = runCatching {
            modelDispatcher.prepare("", "").supported
        }.getOrDefault(false)
        val modelLoaded = runCatching {
            LlamaBridge.isLoaded() && !LlamaBridge.isEmbeddingModelLoaded()
        }.getOrDefault(false)
        val nativeLibraryAvailable = runCatching {
            LlamaBridge.isNativeLibraryAvailable()
        }.getOrDefault(false)
        val runtime = RuntimeReadiness(
            localModel = if (modelFileAvailable) Readiness.READY else Readiness.UNAVAILABLE,
            nativeInference = if (nativeLibraryAvailable) Readiness.READY else Readiness.UNAVAILABLE,
            speechRecognition = if (speech.isModelAvailable) Readiness.READY else Readiness.UNAVAILABLE,
            speechListening = speech.isListening,
            speechOutput = if (tts.isReady) Readiness.READY else Readiness.UNAVAILABLE,
            cameraOcr = Readiness.READY,
            localModelDetail = when {
                modelLoaded -> "языковая GGUF-модель загружена в память"
                modelFileAvailable -> "GGUF найдена; будет загружена при первом запросе"
                else -> "GGUF не найдена; импортируйте или скачайте модель на экране «Модели»"
            },
            nativeInferenceDetail = if (nativeLibraryAvailable) {
                "JNI-библиотека libpocketmind_llama.so загружена; готовность конкретной модели проверяется при её загрузке"
            } else {
                "Не удалось загрузить libpocketmind_llama.so: ${runCatching { LlamaBridge.nativeLibraryLoadError() }.getOrNull() ?: "проверьте ARM64 APK и нативную библиотеку"}"
            },
            speechRecognitionDetail = if (speech.isModelAvailable) {
                if (speech.isListening) "модель Vosk доступна; микрофон активен"
                else "модель Vosk доступна; микрофон можно запустить кнопкой «Слушать»"
            } else {
                "русская модель Vosk не установлена; скачайте её на экране «Модели»"
            }
        )
        diagnosticsView.text = SelfAwareness(ToolRegistry()).assess(runtime, lastToolReply).describe()
    }

    private fun handleIncomingDocument(source: Intent?) {
        val documentText = source?.getStringExtra(DocumentImportActivity.EXTRA_DOCUMENT_TEXT) ?: return
        val documentName = source.getStringExtra(DocumentImportActivity.EXTRA_DOCUMENT_NAME) ?: "документ"
        source.removeExtra(DocumentImportActivity.EXTRA_DOCUMENT_TEXT)
        source.removeExtra(DocumentImportActivity.EXTRA_DOCUMENT_NAME)
        promptInput.setText(DocumentTextProcessor.summaryPrompt(documentName, documentText))
        promptInput.post { sendMessage() }
    }
    private fun sendMessage() {
        if (generationJob?.isActive == true) {
            toast("Дождитесь ответа или остановите генерацию.")
            return
        }
        val userText = promptInput.text.toString().trim()
        if (userText.isEmpty()) return
        val visionContext = pendingVisionContext
        pendingVisionContext = null
        promptInput.text.clear()
        memory.append("user", userText)
        appendTranscript("Вы: $userText\n")
        val taskDrafts = TaskCaptureParser.parse(userText)
        if (taskDrafts != null) {
            lifecycleScope.launch {
                runCatching {
                    val dao = TaskDatabase.getInstance(this@MainActivity).taskDao()
                    taskDrafts.forEach { draft ->
                        val id = dao.insert(draft.toEntity())
                        TaskReminderScheduler.schedule(this@MainActivity, id, draft.title, draft.dueAtMillis)
                    }
                }.onSuccess {
                    appendTranscript("JARVIS: Сохранил " + taskDrafts.size + " задач локально. Напоминания запланированы, если указано время.")
                }.onFailure { error ->
                    appendTranscript("JARVIS: Не удалось сохранить задачи: " + (error.message ?: "ошибка базы данных"))
                }
            }
            return
        }
        val proposedPlan = VoiceCommandParser.parsePlan(userText)
        if (proposedPlan != null && proposedPlan.size > 1) {
            val result = TaskPlanner(ToolRegistry()).createPlan(userText, proposedPlan)
            val plan = result.plan
            if (plan == null) {
                appendTranscript("JARVIS: План отклонён — ${result.error}\n\n")
            } else {
                reviewPlan(plan)
            }
            return
        }
        val toolCall = VoiceCommandParser.parse(userText)
        if (toolCall != null) {
            handleToolCommand(toolCall)
            return
        }
        val intent = IntentRouter.route(userText, isWebSearchEnabled())
        if (intent is AssistantIntent.DeviceAction) {
            appendTranscript("JARVIS: Команда относится к управлению телефоном, но соответствующий локальный исполнитель пока не поддерживает её.\n\n")
            return
        }
        if (intent is AssistantIntent.LocalChat && IntentRouter.route(userText, true) is AssistantIntent.WebSearch) {
            appendTranscript("JARVIS: Для свежей информации нужен интернет-поиск. Включите переключатель «Поиск в интернете», если хотите разрешить поиск. Сейчас запрос не отправлялся в сеть.\n\n")
            return
        }
        val rememberedFact = RememberCommandParser.parse(userText)
        if (rememberedFact != null) {
            lifecycleScope.launch {
                val embedding = tryEmbed(rememberedFact, "passage: ")
                if (embedding != null) memory.rememberWithEmbedding("user_fact", rememberedFact, embedding)
                else memory.remember("user_fact", rememberedFact)
                val confirmation = if (embedding != null) {
                    "Сохранил факт в локальной памяти с семантическим индексом."
                } else {
                    "Сохранил факт в локальной памяти. Семантическая модель не установлена — доступен обычный поиск."
                }
                memory.append("assistant", confirmation)
                appendTranscript("JARVIS: $confirmation\n\n")
            }
            return
        }
        generationJob = lifecycleScope.launch {
            stopGenerationButton.isEnabled = true
            stopGenerationButton.text = "■"
            val answer = StringBuilder()
            var generationStatus = "Думаю..."
            try {
                val queryEmbedding = if (memory.hasSemanticMemories()) {
                    tryEmbed(userText, "query: ")
                } else null
                val recalledMemories = if (queryEmbedding != null) {
                    memory.recallSemantic(userText, queryEmbedding)
                } else memory.recall(userText)
                val cognitiveTurn = cognitiveEngine.prepareTurn(memory.recent().dropLast(1), userText, recalledMemories)
                val searchResult = if (intent is AssistantIntent.WebSearch) {
                    activeWebSearch = true
                    appendTranscript("[Поиск: ищу открытые источники и читаю найденные страницы…]\n")
                    deepWebSearchEngine.search(userText) { isWebSearchEnabled() }
                } else null
                val promptForModel = searchResult?.let {
                    val contextBudget = AdaptiveModelSelector.runtimeFor(DeviceCapabilityProfiler.profile(this@MainActivity)).contextTokens
                    val excerptBudget = when {
                        contextBudget <= 1024 -> 600
                        contextBudget <= 2048 -> 1000
                        else -> 1800
                    }
                    deepWebSearchEngine.buildSynthesisPrompt(userText, it.pages, excerptBudget)
                } ?: cognitiveTurn.prompt
                val dispatch = modelDispatcher.prepare(userText, promptForModel, if (searchResult == null) visionContext else null)
                if (!dispatch.supported) {
                    if (searchResult != null) {
                        val directReply = buildString {
                            append("Нашёл в интернете по запросу «").append(userText).append("». ")
                            append("Локальная GGUF не установлена, поэтому показываю найденные материалы и ссылки без генерации синтеза.")
                        }
                        addMessageBubble(directReply, user = false)
                        addSourcesDisclosure(searchResult.pages, expanded = true)
                        memory.append("assistant", directReply)
                        return@launch
                    }
                    appendTranscript("JARVIS: ${dispatch.note}\n\n")
                    return@launch
                }
                appendTranscript("[Диспетчер: ${dispatch.task.name.lowercase()} · ${dispatch.note}]\n")
                runOnUiThread { refreshSelfAwareness() }
                val sentenceChunker = SentenceChunker()
                appendTranscript("JARVIS: ")
                activeBubble?.text = generationStatus
                withTimeout(45_000L) {
                    modelDispatcher.generate(dispatch, 256).collect { event ->
                        when (event) {
                            is GenerationEvent.Status -> {
                                generationStatus = event.message
                                activeBubble?.text = if (answer.isEmpty()) generationStatus
                                    else answer.toString() + "\n\n" + generationStatus
                            }
                            is GenerationEvent.Token -> {
                                answer.append(event.text)
                                activeBubble?.text = answer.toString() + "\n\n" + generationStatus
                                sentenceChunker.append(event.text).forEach { tts.speakQueued(it) }
                            }
                        }
                    }
                }
                activeBubble?.text = answer.toString().ifBlank {
                    "Модель завершила генерацию, не вернув ни одного токена. Проверьте GGUF и журнал PocketMindLLM."
                }
                sentenceChunker.finish().takeIf { it.isNotBlank() }?.let { tts.speakQueued(it) }
                if (searchResult != null) addSourcesDisclosure(searchResult.pages)
                val reflection = ResponseReflector().reflect(userText, answer.toString())
                if (reflection.flags.isNotEmpty()) {
                    appendTranscript("\n[Самопроверка: " + reflection.level.name.lowercase() + "] " + reflection.guidance + "\n")
                }
                appendTranscript("\n\n")
                memory.append("assistant", answer.toString())
                memory.learnFromResult("local_llm_reply", "Generated ${answer.length} characters", answer.isNotBlank())

            } catch (timeout: TimeoutCancellationException) {
                activeBubble?.text = if (answer.isEmpty()) {
                    "Ошибка: превышено время ожидания 45 секунд. Модель не выдала первый токен; проверьте размер GGUF и свободную память."
                } else {
                    answer.toString() + "\n\nОшибка: генерация превысила лимит 45 секунд."
                }
            } catch (cancelled: CancellationException) {
                appendTranscript("\n[Генерация остановлена]\n\n")
                throw cancelled
            } catch (error: Exception) {
                activeBubble?.text = if (answer.isEmpty()) "Ошибка генерации: " + error.message
                    else answer.toString() + "\n\nОшибка: " + error.message

            } finally {
                activeWebSearch = false
                stopGenerationButton.isEnabled = true
                stopGenerationButton.text = "➤"
                generationJob = null
                refreshSelfAwareness()
            }
        }
    }

    private fun isWebSearchEnabled(): Boolean = getSharedPreferences("pocketmind_privacy", MODE_PRIVATE)
        .getBoolean("web_search_enabled", false)

    private fun addSourcesDisclosure(pages: List<RetrievedPage>, expanded: Boolean = false) {
        if (pages.isEmpty()) return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        val sourceNoun = when {
            pages.size % 100 in 11..14 -> "сайтов"
            pages.size % 10 == 1 -> "сайт"
            pages.size % 10 in 2..4 -> "сайта"
            else -> "сайтов"
        }
        val header = actionButton("Найденные источники (${pages.size} $sourceNoun)", compact = true).apply {
            gravity = Gravity.START
            setOnClickListener {
                details.visibility = if (details.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        container.addView(header)
        pages.forEachIndexed { index, page ->
            val sourceBlock = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(7), dp(8), dp(9))
            }
            val link = TextView(this).apply {
                text = "${index + 1}. ${page.title}\n${page.url}"
                textSize = 13f
                setTextColor(Color.rgb(115, 184, 238))
                setOnClickListener {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page.url))) }
                        .onFailure { toast("Не удалось открыть источник.") }
                }
            }
            sourceBlock.addView(link)
            sourceBlock.addView(TextView(this).apply {
                text = page.excerpt.take(360)
                textSize = 12f
                setTextColor(Color.rgb(171, 185, 202))
                setPadding(0, dp(4), 0, 0)
            })
            details.addView(sourceBlock)
        }
        container.addView(details)
        val row = LinearLayout(this).apply {
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(8))
            addView(container, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        transcript.addView(row)
        activeBubble = null
    }

    private suspend fun tryEmbed(text: String, prefix: String): FloatArray? = try {
        // E5 inference is CPU-bound native work; never run it on Android's UI thread.
        withContext(Dispatchers.Default) { modelDispatcher.embedText(text, prefix) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun analyzeImage(uri: Uri) {
        lifecycleScope.launch {
            appendTranscript("[Vision: анализ изображения выполняется локально…]\n")
            runCatching {
                withContext(Dispatchers.IO) { visionAnalyzer.analyze(uri) }
            }.onSuccess { result ->
                pendingVisionContext = result.asPromptContext()
                promptInput.setText("Опиши изображение и ответь на мой вопрос: ")
                promptInput.setSelection(promptInput.text.length)
                val labels = result.labels.joinToString(", ").ifBlank { "не найдены" }
                val ocr = if (result.recognizedText.isBlank()) "текст не найден" else "выполнен"
                appendTranscript("[Vision: локальные метки — $labels; OCR текста — $ocr (кириллица распознаётся после установки русской Tesseract-модели). Добавь вопрос и нажми «Отправить».]\n")
            }.onFailure { error ->
                appendTranscript("[Vision: не удалось обработать изображение — ${error.message}]\n")
                toast("Ошибка локального анализа изображения.")
            }
        }
    }

    private fun reviewPlan(plan: AgentTaskPlan) {
        val summary = plan.steps.joinToString("\n") { step ->
            "${step.index + 1}. ${step.description}" +
                if (step.requiresConfirmation) " (потребуется отдельное подтверждение)" else ""
        }
        AlertDialog.Builder(this)
            .setTitle("Проверка плана · ${plan.steps.size} шага")
            .setMessage("Цель: ${plan.goal}\n\n$summary\n\nНи одно действие ещё не выполнено.")
            .setPositiveButton("Проверить шаги") { _, _ ->
                confirmPlanSteps(plan, 0, emptySet())
            }
            .setNegativeButton("Отмена") { _, _ ->
                appendTranscript("JARVIS: План отменён до выполнения.\n\n")
            }
            .show()
    }

    private fun confirmPlanSteps(plan: AgentTaskPlan, index: Int, confirmedIds: Set<String>) {
        if (index >= plan.steps.size) {
            if (plan.steps.any { it.call.name == "torch_on" || it.call.name == "torch_off" } &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingPlan = plan
                pendingPlanConfirmedIds = confirmedIds
                cameraPermission.launch(Manifest.permission.CAMERA)
            } else {
                executeReviewedPlan(plan, confirmedIds)
            }
            return
        }
        val step = plan.steps[index]
        if (!step.requiresConfirmation) {
            confirmPlanSteps(plan, index + 1, confirmedIds)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Подтвердить шаг ${index + 1}")
            .setMessage("${step.description}\n\nРазрешить именно это действие?")
            .setPositiveButton("Разрешить") { _, _ ->
                confirmPlanSteps(plan, index + 1, confirmedIds + step.call.id)
            }
            .setNegativeButton("Отмена всего плана") { _, _ ->
                appendTranscript("JARVIS: План отменён; ни один шаг не запущен.\n\n")
            }
            .show()
    }

    private fun executeReviewedPlan(plan: AgentTaskPlan, confirmedIds: Set<String>) {
        lifecycleScope.launch {
            appendTranscript("JARVIS: План проверен. Выполняю разрешённые шаги…\n")
            val result = withContext(Dispatchers.IO) {
                PlanExecutor(TaskPlanner(ToolRegistry())).execute(
                    plan = plan,
                    userReviewed = true,
                    confirmedStepIds = confirmedIds
                ) { call, confirmed ->
                    agentCore.executeFromUserAction(call, userConfirmed = confirmed)
                }
            }
            result.results.forEach { executed ->
                val line = if (executed.reply.accepted) {
                    "Шаг ${executed.step.index + 1}: ${executed.reply.message}"
                } else {
                    "Шаг ${executed.step.index + 1}: не выполнен — ${executed.reply.message}"
                }
                appendTranscript("$line\n")
                memory.append("assistant", line)
                memory.learnFromResult("android_tool_${executed.step.call.name}", executed.reply.message, executed.reply.accepted)
            }
            val ending = if (result.completed) "План завершён." else "План остановлен: ${result.stoppedReason}"
            appendTranscript("JARVIS: $ending\n\n")
            memory.append("assistant", ending)
            tts.speakQueued(ending)
            lastToolReply = result.results.lastOrNull()?.reply
            refreshSelfAwareness()
        }
    }

    private fun handleToolCommand(call: ToolCall) {
        val inspection = agentCore.inspect(call)
        if (!inspection.accepted) {
            appendTranscript("JARVIS: Команда отклонена — ${inspection.message}\n\n")
            return
        }
        if (inspection.confirmationRequired) {
            AlertDialog.Builder(this)
                .setTitle("Подтверждение действия")
                .setMessage(inspection.message)
                .setPositiveButton("Подтвердить") { _, _ -> requestCameraPermissionOrExecute(call, confirmed = true) }
                .setNegativeButton("Отмена") { _, _ -> appendTranscript("JARVIS: Действие отменено.\n\n") }
                .show()
        } else {
            requestCameraPermissionOrExecute(call, confirmed = false)
        }
    }

    private fun requestCameraPermissionOrExecute(call: ToolCall, confirmed: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            executeToolCall(call, confirmed)
        } else {
            pendingToolCall = call
            pendingToolConfirmed = confirmed
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun executeToolCall(call: ToolCall, confirmed: Boolean) {
        lifecycleScope.launch {
            val reply = withContext(Dispatchers.IO) {
                agentCore.executeFromUserAction(call, userConfirmed = confirmed)
            }
            lastToolReply = reply
            val line = if (reply.accepted) {
                "JARVIS: ${reply.message}"
            } else {
                "JARVIS: Не выполнено — ${reply.message}"
            }
            appendTranscript("$line\n\n")
            memory.append("assistant", line)
            memory.learnFromResult("android_tool_${call.name}", reply.message, reply.accepted)
            tts.speakQueued(line.removePrefix("JARVIS: "))
            refreshSelfAwareness()
        }
    }

    private fun requestMicrophone() {
        if (listening) {
            stopRecognition()
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecognition()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecognition() {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    speech.start(
                        onText = { text, partial -> runOnUiThread { if (!partial) promptInput.setText(text) } },
                        onError = { message -> runOnUiThread { toast(message); stopRecognition() } }
                    )
                }
                listening = true
                microphoneButton.text = "■"
                refreshSelfAwareness()
                toast("Vosk слушает. Нажмите «Остановить», чтобы завершить запись.")
            }.onFailure { toast(it.message ?: "Не удалось запустить Vosk."); refreshSelfAwareness() }
        }
    }

    private fun stopRecognition() {
        lifecycleScope.launch(Dispatchers.IO) {
            speech.stop()
            listening = false
            runOnUiThread { microphoneButton.text = "🎙"; refreshSelfAwareness() }
        }
    }

    private fun appendTranscript(text: String) {
        if (text.isEmpty()) return
        when {
            text.startsWith("Вы: ") -> addMessageBubble(text.removePrefix("Вы: ").trimEnd(), user = true)
            text.startsWith("JARVIS: ") -> addMessageBubble(text.removePrefix("JARVIS: ").trimEnd(), user = false)
            text.startsWith("[Vision:") || text.startsWith("[Диспетчер:") || text.startsWith("[Поиск:") ||
                text.startsWith("[Самопроверка:") || text.startsWith("\n[Самопроверка:") ->
                addSystemChip(text.trim())
            else -> {
                val current = activeBubble
                if (current != null) current.append(text)
                else if (text.isNotBlank()) addSystemChip(text.trim())
            }
        }
        transcriptScroll.post { transcriptScroll.fullScroll(ViewGroup.FOCUS_DOWN) }
    }

    private fun addMessageBubble(message: String, user: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (user) Gravity.END else Gravity.START
            setPadding(0, 0, 0, dp(10))
        }
        val bubble = TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(if (user) Color.rgb(245, 248, 252) else Color.rgb(222, 230, 240))
            setPadding(dp(15), dp(12), dp(15), dp(12))
            setLineSpacing(dp(2).toFloat(), 1.02f)
            setBackground(if (user) {
                roundedBackground(Color.rgb(31, 57, 82), Color.rgb(52, 91, 126), 20)
            } else {
                roundedBackground(Color.rgb(18, 22, 29), Color.rgb(39, 48, 61), 20)
            })
            setTextIsSelectable(true)
        }
        val maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        row.addView(bubble, LinearLayout.LayoutParams(maxWidth, ViewGroup.LayoutParams.WRAP_CONTENT))
        transcript.addView(row)
        activeBubble = bubble
    }

    private fun addSystemChip(message: String) {
        if (message.isBlank()) return
        val chip = TextView(this)
        chip.apply {
            text = message
            textSize = 11f
            setTextColor(Color.rgb(156, 173, 193))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setBackground(roundedBackground(Color.rgb(16, 20, 26), Color.rgb(39, 48, 61), 18))
        }
        chip.setOnClickListener { view ->
            val textView = view as TextView
            textView.setMaxLines(if (textView.maxLines == 2) 12 else 2)
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(8))
            addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        transcript.addView(row)
        activeBubble = null
    }

    private fun actionButton(label: String, primary: Boolean = false, compact: Boolean = false): Button =
        Button(this).apply {
            text = label
            textSize = if (compact) 10f else 18f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            minHeight = if (compact) dp(38) else dp(46)
            minimumHeight = minHeight
            setPadding(if (compact) dp(10) else dp(4), 0, if (compact) dp(10) else dp(4), 0)
            setTextColor(if (primary) Color.WHITE else Color.rgb(204, 216, 231))
            background = if (primary) {
                roundedBackground(Color.rgb(48, 111, 166), Color.rgb(71, 143, 201), 28)
            } else {
                roundedBackground(Color.rgb(24, 30, 39), Color.rgb(45, 55, 70), 22)
            }
        }

    private fun roundedBackground(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingDocument(intent)
        if (intent.action == Intent.ACTION_ASSIST || intent.action == Intent.ACTION_VOICE_COMMAND) promptInput.requestFocus()
    }

    override fun onDestroy() {
        speech.stop()
        listening = false
        tts.shutdown()
        super.onDestroy()
    }
}
