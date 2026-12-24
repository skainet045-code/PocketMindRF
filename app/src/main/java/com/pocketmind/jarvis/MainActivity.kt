package com.pocketmind.jarvis

import android.Manifest
import android.app.AlertDialog
import androidx.activity.ComponentActivity
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pocketmind.jarvis.agent.AgentCore
import com.pocketmind.jarvis.agent.CognitiveEngine
import com.pocketmind.jarvis.agent.AgentReply
import com.pocketmind.jarvis.agent.ToolCall
import com.pocketmind.jarvis.agent.TaskPlanner
import com.pocketmind.jarvis.agent.AgentTaskPlan
import com.pocketmind.jarvis.agent.PlanExecutor
import com.pocketmind.jarvis.agent.VoiceCommandParser
import com.pocketmind.jarvis.agent.ResponseReflector
import com.pocketmind.jarvis.agent.Readiness
import com.pocketmind.jarvis.agent.RuntimeReadiness
import com.pocketmind.jarvis.agent.SelfAwareness
import com.pocketmind.jarvis.agent.ToolRegistry
import com.pocketmind.jarvis.llm.LlamaBridge
import com.pocketmind.jarvis.llm.LocalModelDispatcher
import com.pocketmind.jarvis.memory.MemoryStore
import com.pocketmind.jarvis.memory.RememberCommandParser
import com.pocketmind.jarvis.voice.SentenceChunker
import com.pocketmind.jarvis.models.ModelsActivity
import com.pocketmind.jarvis.vision.LocalVisionAnalyzer
import com.pocketmind.jarvis.voice.AssistantTts
import com.pocketmind.jarvis.voice.VoskSpeechController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var transcript: TextView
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

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 32, 20, 20) }
        root.addView(TextView(this).apply { text = "PocketMind JARVIS · локальный режим"; textSize = 21f })
        diagnosticsView = TextView(this).apply { textSize = 12f; setPadding(4, 8, 4, 8); text = "Самодиагностика: нажмите «Состояние»." }
        root.addView(diagnosticsView)
        val scroll = ScrollView(this)
        transcript = TextView(this).apply {
            textSize = 16f
            setPadding(4, 16, 4, 16)
            text = "История хранится на устройстве. Выберите модель на экране «Модели»."
        }
        scroll.addView(transcript)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        promptInput = EditText(this).apply { hint = "Напишите сообщение…"; minLines = 2; maxLines = 5 }
        root.addView(promptInput)
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(this@MainActivity).apply {
                text = "Отправить"; setOnClickListener { sendMessage() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "Стоп"
                isEnabled = false
                stopGenerationButton = this
                setOnClickListener {
                    generationJob?.cancel()
                    isEnabled = false
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "Слушать"
                microphoneButton = this
                setOnClickListener { requestMicrophone() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "Фото"; setOnClickListener { imagePicker.launch(arrayOf("image/*")) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "Модели"; setOnClickListener { startActivity(Intent(this@MainActivity, ModelsActivity::class.java)) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "Состояние"; setOnClickListener { refreshSelfAwareness() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        setContentView(root)
        refreshSelfAwareness()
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
                "JNI-библиотека llama.cpp загружена; готовность конкретной модели проверяется при её загрузке"
            } else {
                "JNI-библиотека pocketmind_llama не загрузилась; проверьте ARM64 APK и нативную библиотеку"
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
            try {
                val queryEmbedding = if (memory.hasSemanticMemories()) {
                    tryEmbed(userText, "query: ")
                } else null
                val recalledMemories = if (queryEmbedding != null) {
                    memory.recallSemantic(userText, queryEmbedding)
                } else memory.recall(userText)
                val cognitiveTurn = cognitiveEngine.prepareTurn(memory.recent().dropLast(1), userText, recalledMemories)
                val dispatch = modelDispatcher.prepare(userText, cognitiveTurn.prompt, visionContext)
                if (!dispatch.supported) {
                    appendTranscript("JARVIS: ${dispatch.note}\n\n")
                    return@launch
                }
                appendTranscript("[Диспетчер: ${dispatch.task.name.lowercase()} · ${dispatch.note}]\n")
                runOnUiThread { refreshSelfAwareness() }
                val answer = StringBuilder()
                val sentenceChunker = SentenceChunker()
                appendTranscript("JARVIS: ")
                modelDispatcher.generate(dispatch, 256).collect { token ->
                    answer.append(token)
                    appendTranscript(token)
                    sentenceChunker.append(token).forEach { tts.speakQueued(it) }
                }
                sentenceChunker.finish().takeIf { it.isNotBlank() }?.let { tts.speakQueued(it) }
                val reflection = ResponseReflector().reflect(userText, answer.toString())
                if (reflection.flags.isNotEmpty()) {
                    appendTranscript("\n[Самопроверка: " + reflection.level.name.lowercase() + "] " + reflection.guidance + "\n")
                }
                appendTranscript("\n\n")
                memory.append("assistant", answer.toString())
                memory.learnFromResult("local_llm_reply", "Generated ${answer.length} characters", answer.isNotBlank())

            } catch (cancelled: CancellationException) {
                appendTranscript("\n[Генерация остановлена]\n\n")
                throw cancelled
            } catch (error: Exception) {
                appendTranscript("\nОшибка: ${error.message}\n\n")
            } finally {
                stopGenerationButton.isEnabled = false
                generationJob = null
                refreshSelfAwareness()
            }
        }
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
                appendTranscript("[Vision: локальные метки — $labels; OCR латиницы — $ocr. Добавь вопрос и нажми «Отправить».]\n")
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
                microphoneButton.text = "Остановить"
                refreshSelfAwareness()
                toast("Vosk слушает. Нажмите «Остановить», чтобы завершить запись.")
            }.onFailure { toast(it.message ?: "Не удалось запустить Vosk."); refreshSelfAwareness() }
        }
    }

    private fun stopRecognition() {
        lifecycleScope.launch(Dispatchers.IO) {
            speech.stop()
            listening = false
            runOnUiThread { microphoneButton.text = "Слушать"; refreshSelfAwareness() }
        }
    }

    private fun appendTranscript(text: String) { transcript.append(text) }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST || intent.action == Intent.ACTION_VOICE_COMMAND) promptInput.requestFocus()
    }

    override fun onDestroy() {
        speech.stop()
        listening = false
        tts.shutdown()
        super.onDestroy()
    }
}
