package com.pocketmind.jarvis.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelTaskRouterTest {
    @Test fun routesTranslationRequests() {
        assertEquals(ModelTask.TRANSLATION, ModelTaskRouter.classify("Переведи это на английский"))
    }

    @Test fun routesCodingRequests() {
        assertEquals(ModelTask.CODING, ModelTaskRouter.classify("Напиши код на Kotlin"))
    }

    @Test fun routesMemoryRequests() {
        assertEquals(ModelTask.MEMORY, ModelTaskRouter.classify("Что ты помнишь из памяти?"))
    }

    @Test fun translationIntentTakesPriorityForTextInAnImage() {
        assertEquals(ModelTask.TRANSLATION, ModelTaskRouter.classify("Переведи текст на фото на английский"))
    }

    @Test fun routesImageRequestsToVisionGate() {
        assertEquals(ModelTask.VISION, ModelTaskRouter.classify("Что изображено на фото?"))
    }

    @Test fun defaultsToGeneralAssistant() {
        assertEquals(ModelTask.GENERAL, ModelTaskRouter.classify("Привет, как дела?"))
    }
}
