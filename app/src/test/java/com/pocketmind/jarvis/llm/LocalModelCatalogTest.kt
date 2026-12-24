package com.pocketmind.jarvis.llm

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelCatalogTest {
    @Test fun prefersCodingSpecialistWhenInstalled() {
        val main = File("/models/qwen-instruct.gguf")
        val coder = File("/models/qwen-coder.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.CODING, listOf(main, coder), main.path)
        assertEquals(coder, choice.file)
        assertEquals(ModelFamily.CODING, choice.family)
        assertTrue(choice.isSpecialist)
    }

    @Test fun fallsBackToSelectedModelWhenNoSpecialistExists() {
        val main = File("/models/main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.TRANSLATION, listOf(main), main.path)
        assertEquals(main, choice.file)
        assertFalse(choice.isSpecialist)
        assertTrue(choice.explanation.contains("Специалист не установлен"))
    }

    @Test fun ignoresMissingOrNonGgufSelectedFiles() {
        val valid = File("/models/main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.GENERAL, listOf(valid), "/models/missing.gguf")
        assertEquals(valid, choice.file)
    }

    @Test fun visionNeverPretendsTextModelCanReadImages() {
        val main = File("/models/main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.VISION, listOf(main), main.path)
        assertEquals(null, choice.file)
        assertTrue(choice.explanation.contains("мультимодального"))
    }

    @Test fun installedModelsAreFilteredAndSorted() {
        val files = listOf(File("/models/z.gguf"), File("/models/a.GGUF"), File("/models/readme.txt"))
        assertEquals(listOf("a.GGUF", "z.gguf"), LocalModelCatalog.installed(files).map { it.name })
    }
}
