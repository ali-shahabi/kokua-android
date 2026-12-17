package com.alishahabi.kokua.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class WebSearchHit(
    val title: String,
    val url: String,
    val snippet: String,
)

data class WebSearchResult(
    val provider: String,
    val hits: List<WebSearchHit>,
    val note: String = "",
)

data class WebPageResult(
    val ok: Boolean,
    val url: String,
    val title: String = "",
    val text: String = "",
    val truncated: Boolean = false,
    val source: String = "",
    val error: String = "",
)

/** Pluggable web gateway so LocalTools and tests can swap the network layer. */
interface WebGateway {
    suspend fun search(query: String, count: Int = 5): WebSearchResult
    suspend fun openUrl(rawUrl: String, maxChars: Int = 4500): WebPageResult
}

/**
 * Keyless web search + page reader for the Kōkua agent.
 *
 * Search falls back through several providers so it keeps working on different networks:
 *  1. Brave Search HTML (titles, snippets, reconstructed links)
 *  2. Bing HTML (clean titles, direct links and snippets when Brave rate-limits)
 *  3. Wikipedia API (English or Persian, chosen from the query script)
 *  4. DuckDuckGo Instant Answer API
 *
 * [openUrl] fetches a public http(s) page, extracts readable text, and falls back to the
 * r.jina.ai reader proxy when a site blocks direct fetching.
 */
class WebTools(
    private val client: OkHttpClient = defaultClient(),
    private val braveBase: String = "https://search.brave.com",
    private val bingBase: String = "https://www.bing.com",
    private val wikiEnBase: String = "https://en.wikipedia.org",
    private val wikiFaBase: String = "https://fa.wikipedia.org",
    private val ddgBase: String = "https://api.duckduckgo.com",
    private val readerBase: String = "https://r.jina.ai/",
    /** Tests point this at a local MockWebServer; production keeps the SSRF guard on. */
    private val allowLocalHosts: Boolean = false,
    private val retryDelayMs: Long = 1500L,
) : WebGateway {

    override suspend fun search(query: String, count: Int): WebSearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        val limit = count.coerceIn(1, 8)
        if (q.isEmpty()) return@withContext WebSearchResult("none", emptyList(), "Empty query.")
        val errors = mutableListOf<String>()

        val brave = runCatching { braveSearch(q, limit) }
            .getOrElse { errors += "brave: ${it.message}"; emptyList() }
        if (brave.isNotEmpty()) return@withContext WebSearchResult("brave", brave.take(limit))

        val bing = runCatching { bingSearch(q, limit) }
            .getOrElse { errors += "bing: ${it.message}"; emptyList() }
        if (bing.isNotEmpty()) return@withContext WebSearchResult("bing", bing.take(limit))

        val wiki = runCatching { wikiSearch(q, limit) }
            .getOrElse { errors += "wikipedia: ${it.message}"; emptyList() }
        if (wiki.isNotEmpty()) return@withContext WebSearchResult("wikipedia", wiki.take(limit), errors.joinToString("; "))

        val ddg = runCatching { ddgSearch(q, limit) }
            .getOrElse { errors += "duckduckgo: ${it.message}"; emptyList() }
        if (ddg.isNotEmpty()) return@withContext WebSearchResult("duckduckgo", ddg.take(limit), errors.joinToString("; "))

        WebSearchResult("none", emptyList(), errors.joinToString("; "))
    }

    override suspend fun openUrl(rawUrl: String, maxChars: Int): WebPageResult = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawUrl, allowLocalHosts)
            ?: return@withContext WebPageResult(false, rawUrl, error = "That doesn't look like a valid public http(s) link.")
        val limit = maxChars.coerceIn(500, 8000)
        var directError: String? = null
        val direct = runCatching { fetchDirect(normalized, limit) }.getOrElse {
            directError = it.message ?: "Couldn't load that page."
            null
        }
        if (direct != null && direct.ok && direct.text.length >= 80) return@withContext direct

        val reader = runCatching { fetchReader(normalized, limit) }.getOrNull()
        if (reader != null && reader.ok && reader.text.isNotBlank()) return@withContext reader
        if (direct != null && direct.ok) return@withContext direct
        WebPageResult(
            false,
            normalized,
            error = directError ?: reader?.error ?: "Couldn't load that page.",
        )
    }

    // ---------------------------------------------------------------- search providers

    private fun braveSearch(query: String, limit: Int): List<WebSearchHit> {
        val base = braveBase.trimEnd('/') + "/search"
        val url = base.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.addQueryParameter("source", "web")
            ?.build()
            ?: throw IllegalArgumentException("Bad Brave base URL")
        val html = httpGet(url.toString(), "text/html,application/xhtml+xml", retryOn429 = true)
        return parseBraveHtml(html, limit)
    }

    private fun bingSearch(query: String, limit: Int): List<WebSearchHit> {
        val base = bingBase.trimEnd('/') + "/search"
        val url = base.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.addQueryParameter("count", (limit + 2).toString())
            ?.build()
            ?: throw IllegalArgumentException("Bad Bing base URL")
        val html = httpGet(url.toString(), "text/html,application/xhtml+xml")
        return parseBingHtml(html, limit)
    }

    private fun wikiSearch(query: String, limit: Int): List<WebSearchHit> {
        val base = (if (containsArabicScript(query)) wikiFaBase else wikiEnBase).trimEnd('/') + "/w/api.php"
        val url = base.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("action", "query")
            ?.addQueryParameter("generator", "search")
            ?.addQueryParameter("gsrsearch", query)
            ?.addQueryParameter("gsrlimit", limit.toString())
            ?.addQueryParameter("prop", "extracts|info")
            ?.addQueryParameter("exintro", "1")
            ?.addQueryParameter("explaintext", "1")
            ?.addQueryParameter("inprop", "url")
            ?.addQueryParameter("format", "json")
            ?.addQueryParameter("utf8", "1")
            ?.build()
            ?: throw IllegalArgumentException("Bad Wikipedia base URL")
        val body = httpGet(url.toString(), "application/json")
        return parseWikiJson(body, limit)
    }

    private fun ddgSearch(query: String, limit: Int): List<WebSearchHit> {
        val url = ddgBase.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.addQueryParameter("format", "json")
            ?.addQueryParameter("no_html", "1")
            ?.addQueryParameter("skip_disambig", "1")
            ?.build()
            ?: throw IllegalArgumentException("Bad DuckDuckGo base URL")
        val body = httpGet(url.toString(), "application/json")
        return parseDdgJson(body, limit)
    }

    // ---------------------------------------------------------------- page fetching

    private fun fetchDirect(url: String, maxChars: Int): WebPageResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,text/plain;q=0.8,*/*;q=0.5")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        client.newCall(request).execute().use { response ->
            val finalUrl = response.request.url.toString()
            if (!response.isSuccessful) return WebPageResult(false, finalUrl, error = "HTTP ${response.code}")
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val bodyText = response.peekBody(MAX_FETCH_BYTES).string()
            if (contentType.contains("application/pdf") || bodyText.startsWith("%PDF")) {
                return WebPageResult(false, finalUrl, error = "PDF files can't be read here.")
            }
            val looksLikeHtml = contentType.contains("html") || contentType.contains("xml") ||
                bodyText.trimStart().startsWith("<")
            return if (looksLikeHtml) {
                val extracted = extractReadableText(bodyText, maxChars)
                WebPageResult(
                    ok = true,
                    url = finalUrl,
                    title = extracted.first,
                    text = extracted.second,
                    truncated = extracted.second.length >= maxChars - 1,
                    source = "direct",
                )
            } else {
                val text = limitText(collapseLines(bodyText), maxChars)
                WebPageResult(
                    ok = true,
                    url = finalUrl,
                    title = finalUrl,
                    text = text,
                    truncated = text.length < bodyText.trim().length,
                    source = "direct",
                )
            }
        }
    }

    private fun fetchReader(url: String, maxChars: Int): WebPageResult {
        val readerUrl = readerBase.trimEnd('/') + "/" + url
        val request = Request.Builder()
            .url(readerUrl)
            .header("User-Agent", MOBILE_UA)
            .header("Accept", "text/plain,text/markdown,*/*;q=0.5")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return WebPageResult(false, url, error = "Reader HTTP ${response.code}")
            val raw = response.peekBody(MAX_READER_BYTES).string()
            val titleMatch = Regex("(?m)^Title:\\s*(.+)$").find(raw)
            val title = titleMatch?.groupValues?.get(1)?.trim().orEmpty()
            val marker = raw.indexOf("Markdown Content:")
            val content = (if (marker >= 0) raw.substring(marker + "Markdown Content:".length) else raw).trim()
            val limited = limitText(content, maxChars)
            return WebPageResult(
                ok = limited.isNotBlank(),
                url = url,
                title = title.ifBlank { url },
                text = limited,
                truncated = limited.length < content.length,
                source = "reader",
                error = if (limited.isBlank()) "Empty page." else "",
            )
        }
    }

    private fun httpGet(url: String, accept: String, retryOn429: Boolean = false): String {
        var retried = false
        while (true) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_UA)
                .header("Accept", accept)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            var retry = false
            client.newCall(request).execute().use { response ->
                if (response.code == 429 && retryOn429 && !retried) {
                    retry = true
                } else {
                    if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                    return response.peekBody(MAX_FETCH_BYTES).string()
                }
            }
            if (retry) {
                retried = true
                // Search engines occasionally rate-limit bursts; one short pause usually clears it.
                if (retryDelayMs > 0) Thread.sleep(retryDelayMs)
            }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private const val MAX_FETCH_BYTES = 1_500_000L
        private const val MAX_READER_BYTES = 2_500_000L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        // ------------------------------------------------------------ URL safety

        /** Accepts only public http(s) URLs; adds https:// when the scheme is missing. */
        fun normalizeUrl(raw: String): String? = normalizeUrl(raw, allowLocalHosts = false)

        internal fun normalizeUrl(raw: String, allowLocalHosts: Boolean): String? {
            var s = raw.trim().trim('"', '\'', '<', '>')
            if (s.isEmpty()) return null
            if (!s.contains("://")) s = "https://$s"
            val parsed = s.toHttpUrlOrNull() ?: return null
            if (parsed.scheme != "http" && parsed.scheme != "https") return null
            if (allowLocalHosts) return parsed.toString()
            val host = parsed.host.lowercase()
            if (host == "localhost" || host.endsWith(".local") || host == "::1" || host == "0.0.0.0") return null
            if (host.contains(':')) return null // skip raw IPv6 targets
            if (isPrivateIpv4(host)) return null
            return parsed.toString()
        }

        private fun isPrivateIpv4(host: String): Boolean {
            val m = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host) ?: return false
            val a = m.groupValues[1].toIntOrNull() ?: return false
            val b = m.groupValues[2].toIntOrNull() ?: return false
            return when (a) {
                0, 10, 127 -> true
                100 -> b in 64..127
                169 -> b == 254
                172 -> b in 16..31
                192 -> b == 168
                else -> false
            }
        }

        // ------------------------------------------------------------ result parsers

        fun parseBraveHtml(html: String, limit: Int): List<WebSearchHit> {
            val startRegex = Regex("""<div class="snippet[^"]*"[^>]*data-type="web"[^>]*>""")
            val starts = startRegex.findAll(html).map { it.range.first }.toList()
            if (starts.isEmpty()) return emptyList()
            val hits = mutableListOf<WebSearchHit>()
            for (i in starts.indices) {
                val start = starts[i]
                var end = if (i + 1 < starts.size) starts[i + 1] else minOf(html.length, start + 30_000)
                val mainEnd = html.indexOf("</main>", start)
                if (mainEnd in (start + 1) until end) end = mainEnd
                val block = html.substring(start, end)

                val titleAttr = Regex("""<div class="title search-snippet-title[^"]*"[^>]*title="([^"]*)"""")
                    .find(block)?.groupValues?.get(1)
                val titleTag = Regex("""<div class="title search-snippet-title[^"]*"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)
                val title = cleanText(titleAttr ?: titleTag ?: continue)
                if (title.isBlank()) continue

                val citeHtml = Regex("""<cite[^>]*>(.*?)</cite>""", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1).orEmpty()
                val cite = cleanText(citeHtml)
                val directHref = Regex("""<a[^>]+href="(https?://[^"]+)"""")
                    .find(block)?.groupValues?.get(1)
                val url = directHref?.let { decodeEntities(it) } ?: urlFromCite(cite)

                val descHtml = Regex(
                    """<div class="(?:generic-snippet|product-review|snippet-description|inline-qa-question)[^"]*"[^>]*>(.*?)</div>""",
                    RegexOption.DOT_MATCHES_ALL,
                ).find(block)?.groupValues?.get(1).orEmpty()
                val snippet = cleanText(descHtml).take(300)

                hits += WebSearchHit(title = title, url = url, snippet = snippet)
                if (hits.size >= limit) break
            }
            return hits
        }

        fun parseBingHtml(html: String, limit: Int): List<WebSearchHit> {
            val blockRegex = Regex("""<li class="b_algo".*?</li>""", RegexOption.DOT_MATCHES_ALL)
            val hits = mutableListOf<WebSearchHit>()
            for (match in blockRegex.findAll(html)) {
                val block = match.value
                val titleHtml = Regex("""<h2[^>]*>(.*?)</h2>""", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1)
                    ?: continue
                val title = cleanText(titleHtml)
                if (title.isBlank()) continue
                val hrefs = Regex("""<a[^>]+href="(https?://[^"]+)"""").findAll(block).map { it.groupValues[1] }.toList()
                val direct = hrefs.firstOrNull { href -> !href.contains("bing.com") && !href.contains("microsoft.com") }
                    ?: hrefs.firstOrNull()?.let { decodeBingRedirect(it) }
                    ?: continue
                val descHtml = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1).orEmpty()
                val snippet = cleanText(descHtml).take(300)
                hits += WebSearchHit(title, decodeEntities(direct), snippet)
                if (hits.size >= limit) break
            }
            return hits
        }

        /** Bing sometimes wraps links in /ck/a?...&u=a1<base64url>; unwrap when present. */
        private fun decodeBingRedirect(href: String): String {
            if (!href.contains("/ck/a")) return href
            val u = href.toHttpUrlOrNull()?.queryParameter("u") ?: return href
            if (!u.startsWith("a1")) return href
            val encoded = u.drop(2)
            return runCatching {
                String(java.util.Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
            }.getOrDefault(href)
        }

        /** Turns a Brave citation ("https://site.com › docs › page") into a clickable URL. */
        fun urlFromCite(cite: String): String {
            val parts = cite.split('›').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return ""
            val first = parts.first()
            val withScheme = if (first.startsWith("http://") || first.startsWith("https://")) first else "https://$first"
            val base = withScheme.toHttpUrlOrNull() ?: return ""
            val rest = parts.drop(1)
            if (rest.isEmpty() || rest.any { it.contains('…') || it.contains("...") }) return base.toString()
            val builder = base.newBuilder()
            val cleanSegments = rest.flatMap { it.split('/') }.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanSegments.isEmpty()) return base.toString()
            cleanSegments.forEach { builder.addPathSegment(it) }
            return builder.build().toString()
        }

        fun parseWikiJson(body: String, limit: Int): List<WebSearchHit> {
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
            val pages = ((root["query"] as? JsonObject)?.get("pages") as? JsonObject) ?: return emptyList()
            return pages.values.mapNotNull { it as? JsonObject }
                .sortedBy { (it["index"] as? JsonPrimitive)?.content?.toIntOrNull() ?: Int.MAX_VALUE }
                .mapNotNull { page ->
                    val title = (page["title"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val url = (page["fullurl"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                    val extract = ((page["extract"] as? JsonPrimitive)?.contentOrNull ?: "")
                        .replace(Regex("""\s+"""), " ").trim().take(360)
                    WebSearchHit(title, url, extract)
                }
                .take(limit)
        }

        fun parseDdgJson(body: String, limit: Int): List<WebSearchHit> {
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
            val hits = mutableListOf<WebSearchHit>()
            val abstract = (root["AbstractText"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
            val abstractUrl = (root["AbstractURL"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
            val heading = (root["Heading"] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
            if (abstract.isNotBlank() && abstractUrl.isNotBlank()) {
                hits += WebSearchHit(heading.ifBlank { "Instant answer" }, abstractUrl, abstract.take(300))
            }
            val topics = root["RelatedTopics"] as? JsonArray
            if (topics != null) {
                for (item in topics) {
                    val obj = item as? JsonObject ?: continue
                    val url = (obj["FirstURL"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val text = (obj["Text"] as? JsonPrimitive)?.contentOrNull ?: continue
                    val nested = obj["Topics"] as? JsonArray
                    if (nested != null) {
                        for (sub in nested) {
                            val s = sub as? JsonObject ?: continue
                            val su = (s["FirstURL"] as? JsonPrimitive)?.contentOrNull ?: continue
                            val st = (s["Text"] as? JsonPrimitive)?.contentOrNull ?: continue
                            hits += ddgHit(st, su)
                            if (hits.size >= limit) return hits
                        }
                    } else {
                        hits += ddgHit(text, url)
                    }
                    if (hits.size >= limit) return hits
                }
            }
            return hits.distinctBy { it.url }.take(limit)
        }

        private fun ddgHit(text: String, url: String): WebSearchHit {
            val split = text.indexOf(" - ")
            return if (split > 0) {
                WebSearchHit(text.substring(0, split).trim(), url, text.substring(split + 3).trim().take(280))
            } else {
                WebSearchHit(text.take(80), url, text.take(280))
            }
        }

        // ------------------------------------------------------------ page readability

        /** Returns (title, readableText) extracted from an HTML document. */
        fun extractReadableText(html: String, maxChars: Int): Pair<String, String> {
            val withoutComments = html.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), " ")
            val title = Regex("""(?is)<title[^>]*>(.*?)</title>""").find(withoutComments)
                ?.groupValues?.get(1)?.let { cleanText(it) }.orEmpty()
            var cleaned = withoutComments.replace(
                Regex("""(?is)<(script|style|noscript|svg|template|iframe|canvas|nav|footer|aside|form)\b[^>]*>.*?</\1>"""),
                " ",
            )
            // Prefer the main article region when it exists and carries real content.
            val article = Regex("""(?is)<article\b[^>]*>(.*?)</article>""").findAll(cleaned)
                .map { it.groupValues[1] }.maxByOrNull { it.length }
            val main = Regex("""(?is)<main\b[^>]*>(.*?)</main>""").find(cleaned)?.groupValues?.get(1)
            val body = Regex("""(?is)<body\b[^>]*>(.*?)</body>""").find(cleaned)?.groupValues?.get(1)
            cleaned = when {
                article != null && article.length > 220 -> article
                main != null && main.length > 140 -> main
                body != null -> body
                else -> cleaned
            }
            // Block-level markup becomes line breaks so paragraphs stay readable.
            cleaned = cleaned
                .replace(Regex("""(?is)<br\s*/?>"""), "\n")
                .replace(Regex("""(?is)<li\b[^>]*>"""), "\n• ")
                .replace(Regex("""(?is)</(p|div|section|article|main|h[1-6]|li|tr|blockquote|pre|table|ul|ol|dd|dt|figure|figcaption)>"""), "\n")
                .replace(Regex("""(?is)<(p|div|section|article|main|h[1-6]|blockquote|pre|table|ul|ol|tr)\b[^>]*>"""), "\n")
                .replace(Regex("""(?is)<(td|th)\b[^>]*>"""), " ")
                .replace(Regex("""(?is)<[^>]+>"""), " ")
            cleaned = decodeEntities(cleaned)
            val lines = cleaned.split('\n')
                .map { it.replace(Regex("""[ \t\u00A0]+"""), " ").trim() }
                .filter { it.isNotEmpty() }
            val full = lines.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
            return title to limitText(full, maxChars)
        }

        /** Truncates long text at a sentence/word boundary near [maxChars]. */
        fun limitText(text: String, maxChars: Int): String {
            val trimmed = text.trim()
            if (trimmed.length <= maxChars) return trimmed
            val slice = trimmed.substring(0, maxChars)
            val boundary = slice.lastIndexOfAny(charArrayOf('\n', '.', '!', '?', '؟', '،', ';', ' '))
            val cut = if (boundary > (maxChars * 0.6).toInt()) boundary else maxChars
            return slice.substring(0, cut).trimEnd()
        }

        private val BLOCK_TAG = Regex(
            """(?i)</?(?:p|div|br|li|ul|ol|tr|td|th|h[1-6]|section|article|main|blockquote|table|pre|dd|dt|figure|figcaption)\b[^>]*>"""
        )

        fun stripTags(html: String): String = html
            .replace(Regex("""(?s)<!--.*?-->"""), " ")
            // Block boundaries become spaces, inline tags disappear without leaving gaps
            // before punctuation ("<b>models</b>." must stay "models." not "models .").
            .replace(BLOCK_TAG, " ")
            .replace(Regex("""(?s)<[^>]+>"""), "")

        fun cleanText(html: String): String =
            decodeEntities(stripTags(html)).replace(Regex("""\s+"""), " ").trim()

        fun collapseLines(text: String): String =
            text.split('\n').joinToString("\n") { it.trim() }
                .replace(Regex("""\n{3,}"""), "\n\n").trim()

        private val NAMED_ENTITIES = mapOf(
            "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
            "hellip" to "…", "mdash" to "—", "ndash" to "–", "rsquo" to "’", "lsquo" to "‘",
            "ldquo" to "“", "rdquo" to "”", "middot" to "·", "bull" to "•", "copy" to "©",
            "laquo" to "«", "raquo" to "»", "zwnj" to "\u200C", "zwj" to "\u200D",
            "ensp" to " ", "emsp" to " ", "thinsp" to " ", "times" to "×", "deg" to "°",
        )

        fun decodeEntities(input: String): String {
            if ('&' !in input) return input
            return Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]+);""").replace(input) { match ->
                val token = match.groupValues[1]
                when {
                    token.startsWith("#x", ignoreCase = true) || token.startsWith("#X") -> {
                        val cp = token.drop(2).toIntOrNull(16)
                        codePoint(cp) ?: match.value
                    }
                    token.startsWith("#") -> {
                        val cp = token.drop(1).toIntOrNull()
                        codePoint(cp) ?: match.value
                    }
                    else -> NAMED_ENTITIES[token.lowercase()] ?: match.value
                }
            }
        }

        private fun codePoint(cp: Int?): String? {
            if (cp == null || cp !in 1..0x10FFFF || cp in 0xD800..0xDFFF) return null
            return runCatching { String(Character.toChars(cp)) }.getOrNull()
        }

        fun containsArabicScript(text: String): Boolean = text.any { ch ->
            when (Character.UnicodeBlock.of(ch)) {
                Character.UnicodeBlock.ARABIC,
                Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
                Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B,
                Character.UnicodeBlock.ARABIC_SUPPLEMENT -> Character.isLetter(ch)
                else -> false
            }
        }
    }
}
