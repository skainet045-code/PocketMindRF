package com.pocketmind.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class IntentRouterTest {
    @Test fun explicitSearchPhraseRoutesToWebWhenEnabled() {
        assertEquals(AssistantIntent.WebSearch("Найди в интернете свежие новости"), IntentRouter.route("Найди в интернете свежие новости", true))
        assertEquals(AssistantIntent.WebSearch("Погугли курс евро"), IntentRouter.route("Погугли курс евро", true))
        assertEquals(AssistantIntent.WebSearch("Узнай, кто выиграл сегодня"), IntentRouter.route("Узнай, кто выиграл сегодня", true))
    }

    @Test fun currentInformationRoutesToWebWhenEnabled() {
        assertEquals(AssistantIntent.WebSearch("Какая сейчас погода в Москве?"), IntentRouter.route("Какая сейчас погода в Москве?", true))
        assertEquals(AssistantIntent.WebSearch("Сколько сегодня стоит биткоин?"), IntentRouter.route("Сколько сегодня стоит биткоин?", true))
    }

    @Test fun photoAndImageQueriesRouteToWebWhenEnabled() {
        assertEquals(AssistantIntent.WebSearch("Найди фото северного сияния"), IntentRouter.route("Найди фото северного сияния", true))
        assertEquals(AssistantIntent.WebSearch("Покажи картинки Марса"), IntentRouter.route("Покажи картинки Марса", true))
        assertEquals(AssistantIntent.LocalChat("Найди фото северного сияния"), IntentRouter.route("Найди фото северного сияния", false))
    }

    @Test fun disabledWebSearchNeverReturnsWebIntent() {
        assertEquals(AssistantIntent.LocalChat("Погугли курс евро"), IntentRouter.route("Погугли курс евро", false))
    }

    @Test fun deviceCommandsTakePriorityOverWebSearch() {
        assertEquals(AssistantIntent.DeviceAction("Включи фонарик"), IntentRouter.route("Включи фонарик", true))
        assertEquals(AssistantIntent.DeviceAction("Поставь будильник на семь"), IntentRouter.route("Поставь будильник на семь", true))
        assertEquals(AssistantIntent.DeviceAction("Открой навигатор"), IntentRouter.route("Открой навигатор", true))
    }

    @Test fun ordinaryConversationStaysLocal() {
        assertEquals(AssistantIntent.LocalChat("Объясни теорию относительности"), IntentRouter.route("Объясни теорию относительности", true))
    }
}
