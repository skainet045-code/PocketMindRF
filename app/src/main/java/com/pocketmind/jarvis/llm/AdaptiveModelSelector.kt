package com.pocketmind.jarvis.llm

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import java.io.File
import kotlin.math.min

data class DeviceCapabilityProfile(
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val memoryClassMb: Int,
    val processorCount: Int,
    val abi: String,
    val thermalStatus: Int?,
    val batterySaver: Boolean
)

data class ModelRuntimeProfile(
    val contextTokens: Int,
    val decodeThreads: Int,
    val batchThreads: Int,
    val batchTokens: Int,
    val ubatchTokens: Int
)

data class ModelSelection(
    val file: File?,
    val runtimeProfile: ModelRuntimeProfile,
    val explanation: String
)

object DeviceCapabilityProfiler {
    fun profile(context: Context): DeviceCapabilityProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus }.getOrNull()
        } else null
        return DeviceCapabilityProfile(
            totalRamBytes = memoryInfo.totalMem,
            availableRamBytes = memoryInfo.availMem,
            memoryClassMb = activityManager?.memoryClass ?: 256,
            processorCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            thermalStatus = thermal,
            batterySaver = powerManager?.isPowerSaveMode ?: false
        )
    }
}

object AdaptiveModelSelector {
    fun select(
        profile: DeviceCapabilityProfile,
        candidates: List<File>,
        preferred: File? = null
    ): ModelSelection {
        val runtime = runtimeFor(profile)
        val available = profile.availableRamBytes.takeIf { it > 0L }
            ?: profile.memoryClassMb.toLong() * MB * 35L / 100L
        val total = profile.totalRamBytes.takeIf { it > 0L } ?: available
        val safeBudget = min(available * 75L / 100L, total * 60L / 100L)
        val valid = candidates.filter { it.isFile && it.extension.equals("gguf", true) }
        val fitting = valid.filter { estimatedBytes(it, runtime.contextTokens) <= safeBudget }
        val preferredFile = preferred?.let { requested ->
            fitting.firstOrNull { it.absoluteFile.normalize() == requested.absoluteFile.normalize() }
        }
        val selected = preferredFile ?: fitting.maxByOrNull(File::length)
        val explanation = when {
            selected == null && valid.isEmpty() ->
                "Локальные GGUF-модели не найдены. Импортируйте совместимую модель."
            selected == null ->
                "Ни одна установленная модель не помещается в безопасный бюджет RAM. Освободите память или выберите меньшую GGUF."
            preferredFile != null ->
                "Выбранная модель помещается в текущий бюджет памяти устройства."
            preferred != null ->
                "Выбранная модель слишком велика для доступной памяти; автоматически выбрана более компактная модель."
            else ->
                "Автоматически выбрана самая крупная модель, помещающаяся в безопасный бюджет памяти."
        }
        return ModelSelection(selected, runtime, explanation)
    }

    fun runtimeFor(profile: DeviceCapabilityProfile): ModelRuntimeProfile {
        val available = profile.availableRamBytes.takeIf { it > 0L }
            ?: profile.memoryClassMb.toLong() * MB * 35L / 100L
        val constrained = profile.batterySaver || (profile.thermalStatus ?: 0) >= 3
        val context = when {
            constrained || available < 3L * GB -> 1024
            available < 5L * GB -> 2048
            available < 9L * GB -> 4096
            else -> 8192
        }
        val threads = when {
            constrained -> 2
            profile.processorCount >= 16 && available >= 12L * GB -> 12
            profile.processorCount >= 12 && available >= 8L * GB -> 8
            profile.processorCount >= 8 -> 4
            else -> profile.processorCount.coerceIn(1, 3)
        }
        return ModelRuntimeProfile(
            contextTokens = context,
            decodeThreads = threads,
            batchThreads = threads,
            batchTokens = when {
                constrained -> 256
                available >= 12L * GB -> 1024
                available >= 6L * GB -> 512
                else -> 256
            },
            ubatchTokens = if (available >= 12L * GB && !constrained) 512 else 256
        )
    }

    private fun estimatedBytes(file: File, contextTokens: Int): Long =
        (file.length() * 1.35).toLong() + contextTokens.toLong() * 64L * 1024L + 192L * MB

    private const val MB = 1024L * 1024L
    private const val GB = 1024L * MB
}
