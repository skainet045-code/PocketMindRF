package com.pocketmind.jarvis.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class Utf8TokenDecoderTest {
    @Test fun decodesRussianCyrillicAcrossMultibyteBytes() {
        val expected = "Привет, Джарвис! Ответ готов."
        assertEquals(expected, Utf8TokenDecoder.decode(expected.toByteArray(Charsets.UTF_8)))
    }
    @Test fun decodesSupplementaryUnicodeCodePoints() {
        val expected = "Статус 🤖 готов"
        assertEquals(expected, Utf8TokenDecoder.decode(expected.toByteArray(Charsets.UTF_8)))
    }
    @Test fun replacesMalformedUtf8InsteadOfThrowing() {
        assertEquals("�(", Utf8TokenDecoder.decode(byteArrayOf(0xC3.toByte(), 0x28)))
    }
}
