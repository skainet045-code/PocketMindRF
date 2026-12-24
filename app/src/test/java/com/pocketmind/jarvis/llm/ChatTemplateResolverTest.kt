package com.pocketmind.jarvis.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun plainPromptGetsDefaultRussianSystemAndChatMlTurns() {
        val wrapped = ChatTemplateResolver.ensureChatMl("Привет")
        assertTrue(wrapped.startsWith("<|im_start|>system\nТы — Джарвис, полезный ИИ-помощник. Отвечай кратко и по-русски.<|im_end|>"))
        assertTrue(wrapped.contains("<|im_start|>user\nПривет<|im_end|>"))
        assertTrue(wrapped.endsWith("<|im_start|>assistant\n"))
    }

    @Test fun existingSystemInstructionIsPreservedAlongsideRussianDefault() {
        val prompt = "<|im_start|>system\nKeep the user's context.<|im_end|>\n" +
            "<|im_start|>user\nПривет<|im_end|>\n<|im_start|>assistant\n"
        val wrapped = ChatTemplateResolver.ensureChatMl(prompt)
        assertTrue(wrapped.contains("Ты — Джарвис, полезный ИИ-помощник. Отвечай кратко и по-русски."))
        assertTrue(wrapped.contains("Keep the user's context."))
    }

    @Test fun wrapsPlainRagPromptAsSystemAndUserTurns() {
        val wrapped = ChatTemplateResolver.ensureChatMl("Question with retrieved web excerpts")
        assertTrue(wrapped.startsWith("<|im_start|>system\n"))
        assertTrue(wrapped.contains("<|im_start|>user\nQuestion with retrieved web excerpts<|im_end|>"))
        assertTrue(wrapped.endsWith("<|im_start|>assistant\n"))
    }

    @Test fun preservesSpecializationPreambleInsideSystemMessage() {
        val prompt = "Developer instruction\n\n<|im_start|>system\nYou are JARVIS.<|im_end|>\n" +
            "<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n"
        val normalized = ChatTemplateResolver.ensureChatMl(prompt)
        assertTrue(normalized.contains("<|im_start|>system\nТы — Джарвис, полезный ИИ-помощник. Отвечай кратко и по-русски.\n\nDeveloper instruction\n\nYou are JARVIS."))
    }

    @Test fun rendersChatMlTranscriptAsGemmaTurns() {
        val chatMl = "<|im_start|>system\nТы Джарвис.<|im_end|>\n" +
            "<|im_start|>user\nПривет<|im_end|>\n<|im_start|>assistant\n"
        val gemma = ChatTemplateResolver.renderGemmaFromChatMl(chatMl)
        assertTrue(gemma.contains("<start_of_turn>user\nТы — Джарвис, полезный ИИ-помощник. Отвечай кратко и по-русски.\n\nТы Джарвис.\n\nПривет<end_of_turn>\n"))
        assertTrue(gemma.endsWith("<start_of_turn>model\n"))
    }

    @Test fun unknownMetadataDoesNotGuessFromFilename() {
        val result = ChatTemplateResolver.resolve("qwen2.5-instruct.gguf", "custom-template-v9")
        assertEquals(ChatTemplateFamily.UNKNOWN, result.family)
        assertEquals(TemplateDetectionSource.UNKNOWN, result.source)
        assertNull(result.template)
    }
}
