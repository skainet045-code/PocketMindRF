package com.pocketmind.jarvis.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultParserTest {
    @Test fun parsesDuckDuckGoLiteResultLinksAndSnippets() {
        val html = """
            <table>
              <tr><td><a class="result-link" href="https://example.org/article">Example title</a></td></tr>
              <tr><td class="result-snippet">Useful source snippet</td></tr>
            </table>
        """.trimIndent()
        val results = SearchResultParser.parseDuckDuckGo(html)
        assertEquals(1, results.size)
        assertEquals("Example title", results[0].title)
        assertEquals("https://example.org/article", results[0].url)
        assertEquals("Useful source snippet", results[0].snippet)
    }

    @Test fun parsesRussianWikipediaSearchResponse() {
        val json = """{"query":{"search":[{"title":"Солнечная система","pageid":42,"snippet":"Система планет"},{"title":"Земля","pageid":43,"snippet":"Третья планета"}]}}"""
        val results = SearchResultParser.parseWikipedia(json)
        assertEquals(2, results.size)
        assertEquals("Солнечная система", results[0].title)
        assertEquals("https://ru.wikipedia.org/wiki/Солнечная_система", results[0].url)
    }

    @Test fun removesDuplicateAndUnsafeResultUrls() {
        val html = """
            <a class="result-link" href="https://example.org/a">One</a>
            <a class="result-link" href="https://example.org/a?utm_source=ddg">Duplicate</a>
            <a class="result-link" href="javascript:alert(1)">Unsafe</a>
            <a class="result-link" href="http://127.0.0.1/admin">Loopback</a>
        """.trimIndent()
        val results = SearchResultParser.parseDuckDuckGo(html)
        assertEquals(1, results.size)
        assertEquals("https://example.org/a", results.single().url)
    }

    @Test fun extractsReadableTextAndCapsExcerpt() {
        val html = "<html><nav>menu</nav><main><article><h1>Title</h1><p>" +
            "A".repeat(2500) + "</p><script>bad()</script></article></main></html>"
        val excerpt = SearchResultParser.extractMainText(html, "https://example.org")
        assertTrue(excerpt.startsWith("Title"))
        assertTrue(excerpt.length <= 1800)
        assertFalse(excerpt.contains("bad()"))
        assertFalse(excerpt.contains("menu"))
    }
}
