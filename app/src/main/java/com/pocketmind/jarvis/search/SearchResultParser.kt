package com.pocketmind.jarvis.search

import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONObject
import org.jsoup.Jsoup

enum class SearchProvider { DUCKDUCKGO, WIKIPEDIA, WIKIMEDIA_COMMONS }

data class SearchSource(
    val title: String,
    val url: String,
    val snippet: String,
    val provider: SearchProvider
)

data class RetrievedPage(
    val title: String,
    val url: String,
    val excerpt: String
)

object SearchResultParser {
    private val trackingParameters = setOf("fbclid", "gclid", "mc_cid", "mc_eid")

    fun parseDuckDuckGo(html: String): List<SearchSource> {
        val document = Jsoup.parse(html)
        val snippets = document.select(".result-snippet, .result__snippet").map { it.text().trim() }
        val seen = LinkedHashSet<String>()
        return document.select("a.result-link, a.result__a")
            .mapIndexedNotNull { index, anchor ->
                val url = normalizeUrl(anchor.attr("href")) ?: return@mapIndexedNotNull null
                if (!seen.add(url)) return@mapIndexedNotNull null
                val title = anchor.text().trim().ifBlank { url }
                SearchSource(
                    title = title.take(180),
                    url = url,
                    snippet = snippets.getOrNull(index).orEmpty().take(500),
                    provider = SearchProvider.DUCKDUCKGO
                )
            }
            .take(12)
    }

    fun parseWikipedia(json: String): List<SearchSource> {
        val root = JSONObject(json)
        val entries = root.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        val seen = LinkedHashSet<String>()
        return (0 until entries.length()).mapNotNull { index ->
            val item = entries.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title").trim()
            if (title.isBlank()) return@mapNotNull null
            val slug = URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8.name())
                .replace("+", "_")
            val url = "https://ru.wikipedia.org/wiki/$slug"
            if (!seen.add(url)) return@mapNotNull null
            SearchSource(
                title = title.take(180),
                url = url,
                snippet = Jsoup.parse(item.optString("snippet")).text().take(500),
                provider = SearchProvider.WIKIPEDIA
            )
        }.take(12)
    }


    fun parseCommonsImages(json: String): List<SearchSource> {
        val root = JSONObject(json)
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val seen = LinkedHashSet<String>()
        return pages.keys().asSequence().mapNotNull { key ->
            val item = pages.optJSONObject(key) ?: return@mapNotNull null
            val title = item.optString("title").removePrefix("File:").trim()
            val imageInfo = item.optJSONArray("imageinfo")?.optJSONObject(0)
                ?: return@mapNotNull null
            val pageUrl = normalizeUrl(imageInfo.optString("descriptionurl")) ?: return@mapNotNull null
            if (!seen.add(pageUrl)) return@mapNotNull null
            val metadata = imageInfo.optJSONObject("extmetadata")
            val description = metadata?.optJSONObject("ImageDescription")?.optString("value")
                ?.let { Jsoup.parse(it).text() }.orEmpty()
            val thumbUrl = normalizeUrl(imageInfo.optString("thumburl")).orEmpty()
            val snippet = buildString {
                if (description.isNotBlank()) append(description.take(360))
                if (thumbUrl.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append("Файл изображения: ").append(thumbUrl)
                }
            }
            SearchSource(
                title = title.take(180).ifBlank { "Изображение Wikimedia Commons" },
                url = pageUrl,
                snippet = snippet,
                provider = SearchProvider.WIKIMEDIA_COMMONS
            )
        }.take(8).toList()
    }

    fun extractMainText(html: String, sourceUrl: String, maxChars: Int = 1800): String {
        val document = Jsoup.parse(html, sourceUrl)
        document.select("script,style,nav,header,footer,aside,form,svg,noscript,iframe,button,input,select,textarea").remove()
        document.select("[class*=cookie], [id*=cookie], [class*=advert], [id*=advert], [class*=menu]").remove()
        val root = document.selectFirst("article, main, [role=main]") ?: document.body() ?: document
        return root.text()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxChars.coerceIn(1, 2000))
    }

    fun normalizeUrl(raw: String): String? {
        if (raw.isBlank()) return null
        val initial = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        val candidate = if (initial.host?.endsWith("duckduckgo.com") == true) {
            val query = initial.rawQuery.orEmpty().split('&').mapNotNull { part ->
                val pair = part.split('=', limit = 2)
                if (pair.size == 2) pair[0] to pair[1] else null
            }.toMap()
            query["uddg"]?.let { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) } ?: raw.trim()
        } else raw.trim()

        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        if (scheme != "https") return null
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
            host.endsWith(".internal") || host == "metadata.google.internal") return null
        if (isIpLiteral(host) && !isPublicAddress(host)) return null

        val port = when {
            uri.port == 80 && scheme == "http" -> -1
            uri.port == 443 && scheme == "https" -> -1
            else -> uri.port
        }
        val cleanQuery = uri.query.orEmpty().split('&').filter { part ->
            val key = part.substringBefore('=').lowercase()
            !key.startsWith("utm_") && key !in trackingParameters
        }.joinToString("&")
        return runCatching {
            URI(scheme, uri.userInfo, host, port, uri.path?.ifBlank { "/" } ?: "/", cleanQuery.takeIf { it.isNotBlank() }, null)
                .normalize().toASCIIString()
        }.getOrNull()
    }

    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') || host.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))

    private fun isPublicAddress(host: String): Boolean = runCatching {
        InetAddress.getAllByName(host).all { address ->
            !address.isAnyLocalAddress && !address.isLoopbackAddress &&
                !address.isLinkLocalAddress && !address.isSiteLocalAddress &&
                !address.isMulticastAddress
        }
    }.getOrDefault(false)
}
