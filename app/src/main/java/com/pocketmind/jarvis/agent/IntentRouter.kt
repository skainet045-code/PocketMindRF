package com.pocketmind.jarvis.agent

sealed interface AssistantIntent {
    val query: String
    data class DeviceAction(override val query: String) : AssistantIntent
    data class WebSearch(override val query: String) : AssistantIntent
    data class LocalChat(override val query: String) : AssistantIntent
}

/**
 * Conservative intent routing. Device operations always win over web search;
 * the network intent is impossible to produce while the privacy switch is off.
 */
object IntentRouter {
    private val devicePatterns = listOf(
        Regex("\\b(?:включи|выключи|зажги|погаси)\\s+(?:фонарик|вспышку)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:позвони|набери|соверши звонок)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:поставь|установи|создай)\\s+будильник\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:открой|запусти)\\s+(?:приложение|навигатор|карты)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:построй|проложи)\\s+маршрут\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:прочитай|покажи)\\s+(?:мои\\s+)?уведомления\\b", RegexOption.IGNORE_CASE)
    )
    private val explicitWebPhrases = listOf(
        "найди в интернете", "найди в сети", "поищи в интернете", "поищи в сети",\n        "найди фото", "найди фотографии", "найди картинки", "покажи фото", "покажи картинки", "изображения в интернете",
        "погугли", "найди онлайн", "поиск в интернете", "узнай в интернете", "узнай", "поищи"
    )
    private val freshInformationTerms = listOf(
        "сейчас", "сегодня", "сегодняшн", "последние новости", "текущие события",
        "что произошло", "актуальная цена", "сколько стоит сейчас", "курс валют",
        "погода", "температура сегодня", "новости", "цена", "стоимость", "сколько стоит", "проверь факт", "актуальные данные", "weather", "price", "cost", "latest news", "today", "current"
    )

    fun route(text: String, webSearchEnabled: Boolean): AssistantIntent {
        val query = text.trim()
        if (query.isEmpty()) return AssistantIntent.LocalChat(query)
        if (devicePatterns.any { it.containsMatchIn(query) } || VoiceCommandParser.parse(query) != null) {
            return AssistantIntent.DeviceAction(query)
        }
        val normalized = query.lowercase()
        val needsWeb = explicitWebPhrases.any { normalized.contains(it) } ||
            freshInformationTerms.any { normalized.contains(it) }
        return if (needsWeb && webSearchEnabled) AssistantIntent.WebSearch(query)
        else AssistantIntent.LocalChat(query)
    }
}
