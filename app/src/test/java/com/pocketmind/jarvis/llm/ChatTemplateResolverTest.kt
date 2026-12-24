package com.pocketmind.jarvis.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatTemplateResolverTest {
    @Test fun detectsGemmaFromMetadata() {
        val result = ChatTemplateResolver.resolve(
            "renamed-model.gguf",
            "<start_of_turn>user\n{{ message }}<end_of_turn>\n<start_of_turn>model\n"
        )
        assertEquals(ChatTemplateFamily.GEMMA, result.family)
        assertEquals(TemplateDetectionSource.GGUF_METADATA, result.source)
    }

    @Test fun detectsQwenChatMlFromMetadata() {
        val result = ChatTemplateResolver.resolve(
            "renamed-model.gguf",
            "<|im_start|>{{ role }}\n{{ content }}<|im_end|>"
        )
        assertEquals(ChatTemplateFamily.CHATML, result.family)
        assertEquals(TemplateDetectionSource.GGUF_METADATA, result.source)
    }

    @Test fun metadataWinsOverFilenameHint() {
        val result = ChatTemplateResolver.resolve(
            "gemma-3-4b-instruct.gguf",
            "<|im_start|>{{ role }}\n{{ content }}<|im_end|>"
        )
        assertEquals(ChatTemplateFamily.CHATML, result.family)
    }

    @Test fun usesFilenameOnlyWhenMetadataIsMissing() {
        val gemma = ChatTemplateResolver.resolve("google-gemma-3-4b-it-q4_k_m.gguf", null)
        val qwen = ChatTemplateResolver.resolve("Qwen2.5-1.5B-Instruct-Q4_0.gguf", null)
        assertEquals(ChatTemplateFamily.GEMMA, gemma.family)
        assertEquals(TemplateDetectionSource.FILENAME_FALLBACK, gemma.source)
        assertEquals(ChatTemplateFamily.CHATML, qwen.family)
    }

    @Test fun unknownMetadataDoesNotGuessFromFilename() {
        val result = ChatTemplateResolver.resolve("qwen2.5-instruct.gguf", "custom-template-v9")
        assertEquals(ChatTemplateFamily.UNKNOWN, result.family)
        assertEquals(TemplateDetectionSource.UNKNOWN, result.source)
        assertNull(result.template)
    }
}
