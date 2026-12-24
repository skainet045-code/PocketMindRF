package com.pocketmind.jarvis.llm

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelCatalogTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private fun model(name: String): File = temporaryFolder.newFile(name)

    @Test fun prefersCodingSpecialistWhenInstalled() {
        val main = model("qwen-instruct.gguf")
        val coder = model("qwen-coder.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.CODING, listOf(main, coder), main.path)
        assertEquals(coder, choice.file)
        assertEquals(ModelFamily.CODING, choice.family)
        assertTrue(choice.isSpecialist)
    }

    @Test fun fallsBackToSelectedModelWhenNoSpecialistExists() {
        val main = model("main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.TRANSLATION, listOf(main), main.path)
        assertEquals(main, choice.file)
        assertFalse(choice.isSpecialist)
        assertTrue(choice.explanation.contains("Специалист не установлен"))
    }

    @Test fun ignoresMissingOrNonGgufSelectedFiles() {
        val valid = model("main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.GENERAL, listOf(valid), temporaryFolder.root.resolve("missing.gguf").path)
        assertEquals(valid, choice.file)
    }

    @Test fun visionNeverPretendsTextModelCanReadImages() {
        val main = model("main.gguf")
        val choice = LocalModelCatalog.resolve(ModelTask.VISION, listOf(main), main.path)
        assertEquals(null, choice.file)
        assertTrue(choice.explanation.contains("мультимодального"))
    }

    @Test fun embeddingEncoderIsNotOfferedAsAChatModel() {
        val chat = model("qwen-instruct.gguf")
        val embedding = model(LocalModelDispatcher.EMBEDDING_MODEL_FILE)
        assertEquals(listOf(chat), LocalModelCatalog.installed(listOf(embedding, chat)))
    }

    @Test fun discoversGgufFilesInRootAndCacheDirectories() {
        val root = temporaryFolder.newFolder("root")
        val cache = temporaryFolder.newFolder("cache")
        val models = temporaryFolder.newFolder("models")
        val rootModel = File(root, "root-model.gguf").apply { writeText("gguf") }
        val cacheModel = File(cache, "cached-model.GGUF").apply { writeText("gguf") }
        val nestedModel = File(models, "models-model.gguf").apply { writeText("gguf") }
        File(root, "notes.txt").writeText("ignore")
        assertEquals(
            setOf(rootModel.canonicalPath, cacheModel.canonicalPath, nestedModel.canonicalPath),
            LocalModelCatalog.installedIn(root, cache, models).map { it.canonicalPath }.toSet()
        )
    }

    @Test fun installedModelsAreFilteredAndSorted() {
        val z = model("z.gguf")
        val a = model("a.GGUF")
        val txt = model("readme.txt")
        assertEquals(listOf("a.GGUF", "z.gguf"), LocalModelCatalog.installed(listOf(z, txt, a)).map { it.name })
    }
}
