package com.pocketmind.jarvis.models

data class RecommendedModel(
    val id: String,
    val title: String,
    val fileName: String,
    val url: String,
    val sha256: String,
    val license: String,
    val licenseUrl: String,
    val sizeBytes: Long,
    val deviceGuidance: String
)

/**
 * Direct, immutable-revision GGUF downloads with verified SHA-256 values.
 * Gemma uses Google's Gemma Terms of Use; it is not labelled Apache/MIT.
 */
object RecommendedModelCatalog {
    val all = listOf(
        RecommendedModel(
            id = "qwen25-15b-q4_0",
            title = "Qwen2.5 1.5B Instruct · Q4_0",
            fileName = "qwen2.5-1.5b-instruct-q4_0.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/dd26da440ef0330c47919d1ecae0966d24022222/qwen2.5-1.5b-instruct-q4_0.gguf?download=true",
            sha256 = "dcd819ff094852c38faba6873d8ff0c9d51eadb2844539e52042ae5d647bbfdb",
            license = "Apache-2.0",
            licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/blob/dd26da440ef0330c47919d1ecae0966d24022222/LICENSE",
            sizeBytes = 1_070_000_000L,
            deviceGuidance = "Рекомендуемая лёгкая модель для Helio G99: обычно быстрее 3B/4B, но ответы проще."
        ),
        RecommendedModel(
            id = "qwen25-3b-q4_k_m",
            title = "Qwen2.5 3B Instruct · Q4_K_M",
            fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
            url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/7dabda4d13d513e3e842b20f0d435c732f172cbe/qwen2.5-3b-instruct-q4_k_m.gguf?download=true",
            sha256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d",
            license = "Research / некоммерческое использование (текущий артефакт)",
            licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/blob/7dabda4d13d513e3e842b20f0d435c732f172cbe/LICENSE",
            sizeBytes = 2_100_000_000L,
            deviceGuidance = "Более качественный, но заметно медленнее Qwen 1.5B на Helio G99; учитывайте свободную RAM."
        ),
        RecommendedModel(
            id = "gemma2-2b-q4_k_m",
            title = "Google Gemma 2 2B Instruct · Q4_K_M",
            fileName = "gemma-2-2b-it-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/855f67caed130e1befc571b52bd181be2e858883/gemma-2-2b-it-Q4_K_M.gguf?download=true",
            sha256 = "e0aee85060f168f0f2d8473d7ea41ce2f3230c1bc1374847505ea599288a7787",
            license = "Gemma Terms of Use",
            licenseUrl = "https://ai.google.dev/gemma/terms",
            sizeBytes = 1_710_000_000L,
            deviceGuidance = "Компактная Gemma 2; на Helio G99 ожидается умеренная скорость, зависит от контекста и охлаждения."
        ),
        RecommendedModel(
            id = "gemma3-4b-q4_k_m",
            title = "Google Gemma 3 4B Instruct · Q4_K_M",
            fileName = "gemma-3-4b-it-Q4_K_M.gguf",
            url = "https://huggingface.co/ggml-org/gemma-3-4b-it-GGUF/resolve/7ddf7a923f24ec4f18b8d75dd95baebbb61036b4/gemma-3-4b-it-Q4_K_M.gguf?download=true",
            sha256 = "882e8d2db44dc554fb0ea5077cb7e4bc49e7342a1f0da57901c0802ea21a0863",
            license = "Gemma Terms of Use",
            licenseUrl = "https://ai.google.dev/gemma/terms",
            sizeBytes = 2_490_000_000L,
            deviceGuidance = "Крупная модель: на Helio G99 будет медленной и может не поместиться при большом контексте; лучше для мощных устройств."
        )
    )

    fun find(id: String): RecommendedModel? = all.firstOrNull { it.id == id }
}
