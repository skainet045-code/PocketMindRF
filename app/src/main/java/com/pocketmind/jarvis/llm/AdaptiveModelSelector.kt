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
        val total = profile.totalRamBytes.takeIf { it > 0L }
            ?: profile.memoryClassMb.toLong() * MB
        val constrained = profile.batterySaver || (profile.thermalStatus ?: 0) >= 3
        // Select a hardware tier from physical RAM, then clamp it to current free RAM.
        // This avoids treating a temporarily busy 8 GB phone as a 4 GB device.
        val tierContext = when {
            total >= 12L * GB -> 8192
            total >= 7L * GB -> 4096
            else -> 1536
        }
        val memoryContextCap = when {
            available <= 2L * GB -> 1024
            available < 3L * GB -> 2048
            available < 5L * GB -> 4096
            else -> 8192
        }
        val context = if (constrained) 1024 else min(tierContext, memoryContextCap)
        val decodeThreads = when {
            constrained -> 2
            total >= 12L * GB && profile.processorCount >= 6 && available >= 6L * GB -> 6
            total >= 7L * GB && profile.processorCount >= 4 -> 4
            else -> profile.processorCount.coerceIn(1, 4)
        }
        val batchThreads = when {
            constrained -> 2
            total >= 12L * GB && profile.processorCount >= 8 && available >= 6L * GB -> 8
            total >= 7L * GB && profile.processorCount >= 6 -> 6
            else -> decodeThreads
        }
        return ModelRuntimeProfile(
            contextTokens = context,
            decodeThreads = decodeThreads,
            batchThreads = batchThreads,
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
        (file.length() * 1.20).toLong() + contextTokens.toLong() * 48L * 1024L + 96L * MB

    private const val MB = 1024L * 1024L
    private const val GB = 1024L * MB
}


/** User overrides are always clamped to the automatic safe-memory profile. */
object ModelRuntimeSettings {
    private const val PREFS = "pocketmind_performance"
    private const val KEY_ENABLED = "override_enabled"
    private const val KEY_THREADS = "cpu_threads"
    private const val KEY_CONTEXT = "context_tokens"

    fun resolve(context: Context, automatic: ModelRuntimeProfile): ModelRuntimeProfile {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return automatic
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return resolveValues(
            automatic,
            prefs.getInt(KEY_THREADS, automatic.decodeThreads),
            prefs.getInt(KEY_CONTEXT, automatic.contextTokens),
            cores
        )
    }


    fun resolveValues(
        automatic: ModelRuntimeProfile,
        requestedThreads: Int,
        requestedContext: Int,
        availableCores: Int
    ): ModelRuntimeProfile {
        val cores = availableCores.coerceAtLeast(1)
        val threads = requestedThreads.coerceIn(2, 8).coerceAtMost(cores)
        val safeContext = requestedContext.coerceIn(1024, 8192).coerceAtMost(automatic.contextTokens)
        return automatic.copy(
            contextTokens = safeContext,
            decodeThreads = threads,
            batchThreads = maxOf(threads, automatic.batchThreads).coerceAtMost(cores)
        )
    }

    fun save(context: Context, threads: Int, contextTokens: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, true)
            .putInt(KEY_THREADS, threads.coerceIn(2, 8))
            .putInt(KEY_CONTEXT, contextTokens.coerceIn(1024, 8192))
            .apply()
    }

    fun reset(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .clear()
            .apply()
    }

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun requestedThreads(context: Context, automatic: ModelRuntimeProfile): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_THREADS, automatic.decodeThreads)

    fun requestedContext(context: Context, automatic: ModelRuntimeProfile): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_CONTEXT, automatic.contextTokens)
}
