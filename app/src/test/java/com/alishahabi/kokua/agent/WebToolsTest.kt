package com.alishahabi.kokua.agent

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebToolsTest {
    private lateinit var server: MockWebServer
    private lateinit var web: WebTools

    private val braveHtml = """
        <html><body><main>
        <div class="snippet svelte-jmfu5f" data-pos="0" data-type="web">
          <a href="/go/v1/abc123" class="svelte-1"><div class="site-name-wrapper">
            <cite class="snippet-url"><!--[0-->https://opencode.ai <!--]--><span> › console  › go</span></cite>
          </div><div class="title search-snippet-title line-clamp-2" title="Go | OpenCode Console">Go | OpenCode Console</div></a>
          <div class="product-review desktop-default-regular"><div class="line-clamp-2"><strong>OpenCode Go</strong> gives access to open-weight <strong>models</strong>.</div>
          <div class="item-attributes">ignored</div></div>
        </div>
        <div class="snippet svelte-jmfu5f" data-pos="1" data-type="web">
          <a href="/go/v1/def456" class="svelte-1"><div class="site-name-wrapper">
            <cite class="snippet-url">https://example.org <span> › docs › guide</span></cite>
          </div><div class="title search-snippet-title" title="Example Guide">Example Guide</div></a>
          <div class="generic-snippet"><div class="content">A short &amp; useful description.</div></div>
        </div>
        </main></body></html>
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("").toString().trimEnd('/')
        web = WebTools(
            client = OkHttpClient(),
            braveBase = base,
            bingBase = server.url("bing").toString().trimEnd('/'),
            wikiEnBase = server.url("en").toString().trimEnd('/'),
            wikiFaBase = server.url("fa").toString().trimEnd('/'),
            ddgBase = server.url("ddg").toString().trimEnd('/'),
            readerBase = server.url("reader").toString().trimEnd('/'),
            allowLocalHosts = true,
            retryDelayMs = 0,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun braveHtmlParsesTitlesLinksAndSnippets() {
        val hits = WebTools.parseBraveHtml(braveHtml, 5)
        assertEquals(2, hits.size)

        assertEquals("Go | OpenCode Console", hits[0].title)
        assertEquals("https://opencode.ai/console/go", hits[0].url)
        assertEquals("OpenCode Go gives access to open-weight models.", hits[0].snippet)

        assertEquals("Example Guide", hits[1].title)
        assertEquals("https://example.org/docs/guide", hits[1].url)
        assertEquals("A short & useful description.", hits[1].snippet)
    }

    @Test
    fun urlFromCiteFallsBackToDomainWhenTruncated() {
        assertEquals("https://opencode.ai/console/go", WebTools.urlFromCite("https://opencode.ai › console › go"))
        assertEquals(
            "https://www.reddit.com/",
            WebTools.urlFromCite("www.reddit.com › r › opencodeCLI › comments › ..."),
        )
        assertEquals("https://example.com/", WebTools.urlFromCite("https://example.com"))
    }

    @Test
    fun searchUsesBraveFirst() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html").setBody(braveHtml))

        val result = web.search("OpenCode Go models", 5)

        assertEquals("brave", result.provider)
        assertEquals(2, result.hits.size)
        val request = server.takeRequest()
        assertEquals("/search", request.requestUrl?.encodedPath)
        assertEquals("OpenCode Go models", request.requestUrl?.queryParameter("q"))
    }

    private val bingHtml = """
        <html><body><ol id="b_results">
        <li class="b_algo" data-id iid=SERP.5250><div class="b_algoheader"><a href="https://kotlinlang.org/" h="ID=SERP,5093.2">
          <div class="b_tpcn"><div class="tptt">kotlinlang.org</div></div></a></div>
          <h2><strong>Kotlin</strong> Programming Language</h2></a></div>
          <div class="b_caption"><p class="b_lineclamp3">Kotlin is a concise and multiplatform language.</p></div></li>
        <li class="b_algo" data-id iid=SERP.5251><div class="b_algoheader"><a href="https://en.wikipedia.org/wiki/Kotlin" h="ID=SERP,1">
          <div class="tptt">en.wikipedia.org</div></a></div>
          <h2>Kotlin - Wikipedia</h2>
          <div class="b_caption"><p>Kotlin is a cross-platform language &amp; more.</p></div></li>
        </ol></body></html>
    """.trimIndent()

    @Test
    fun bingHtmlParsesTitlesLinksAndSnippets() {
        val hits = WebTools.parseBingHtml(bingHtml, 5)
        assertEquals(2, hits.size)
        assertEquals("Kotlin Programming Language", hits[0].title)
        assertEquals("https://kotlinlang.org/", hits[0].url)
        assertEquals("Kotlin is a concise and multiplatform language.", hits[0].snippet)
        assertEquals("Kotlin - Wikipedia", hits[1].title)
        assertEquals("https://en.wikipedia.org/wiki/Kotlin", hits[1].url)
        assertEquals("Kotlin is a cross-platform language & more.", hits[1].snippet)
    }

    @Test
    fun searchFallsBackToBingWhenBraveIsRateLimited() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html").setBody(bingHtml))

        val result = web.search("Kotlin", 5)

        assertEquals("bing", result.provider)
        assertEquals(2, result.hits.size)
        assertEquals("https://kotlinlang.org/", result.hits[0].url)
        assertEquals("/search", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("/search", server.takeRequest().requestUrl?.encodedPath)
        val bingRequest = server.takeRequest()
        assertEquals("/bing/search", bingRequest.requestUrl?.encodedPath)
        assertEquals("Kotlin", bingRequest.requestUrl?.queryParameter("q"))
    }

    @Test
    fun searchFallsBackToWikipediaWhenBraveAndBingHaveNoResults() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body>no snippets here</body></html>"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body>no bing results</body></html>"))
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {"query":{"pages":{
                  "2":{"pageid":2,"title":"Second","index":2,"fullurl":"https://en.wikipedia.org/wiki/Second","extract":"Second extract."},
                  "1":{"pageid":1,"title":"Alan Turing","index":1,"fullurl":"https://en.wikipedia.org/wiki/Alan_Turing","extract":"Alan Turing was a mathematician."}
                }}}
                """.trimIndent()
            )
        )

        val result = web.search("Alan Turing", 3)

        assertEquals("wikipedia", result.provider)
        assertEquals(listOf("Alan Turing", "Second"), result.hits.map { it.title })
        assertEquals("https://en.wikipedia.org/wiki/Alan_Turing", result.hits[0].url)
        val braveRequest = server.takeRequest()
        assertEquals("/search", braveRequest.requestUrl?.encodedPath)
        val bingRequest = server.takeRequest()
        assertEquals("/bing/search", bingRequest.requestUrl?.encodedPath)
        val wikiRequest = server.takeRequest()
        assertTrue(wikiRequest.path!!.startsWith("/en/w/api.php"))
        assertEquals("Alan Turing", wikiRequest.requestUrl?.queryParameter("gsrsearch"))
    }

    @Test
    fun persianQueryUsesPersianWikipediaAndDdgAsLastFallback() = runTest {
        // Brave and Bing blocked, Persian Wikipedia empty, DuckDuckGo instant answer works.
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(
            MockResponse().setResponseCode(202).setHeader("Content-Type", "application/json").setBody(
                """
                {"Heading":"آلن تورینگ","AbstractText":"ریاضی‌دان انگلیسی","AbstractURL":"https://fa.wikipedia.org/wiki/Alan_Turing",
                 "RelatedTopics":[{"FirstURL":"https://example.org/a","Text":"Topic A - About A"}]}
                """.trimIndent()
            )
        )

        val result = web.search("آلن تورینگ", 4)

        assertEquals("duckduckgo", result.provider)
        assertEquals(2, result.hits.size)
        assertEquals("https://fa.wikipedia.org/wiki/Alan_Turing", result.hits[0].url)
        assertEquals("Topic A", result.hits[1].title)
        assertEquals("/search", server.takeRequest().requestUrl?.encodedPath)
        assertEquals("/bing/search", server.takeRequest().requestUrl?.encodedPath)
        val wikiRequest = server.takeRequest()
        assertTrue(wikiRequest.path!!.startsWith("/fa/w/api.php"))
    }

    @Test
    fun openUrlExtractsReadableTextFromHtml() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "text/html; charset=utf-8").setBody(
                """
                <html><head><title>Example &amp; Page</title>
                <style>.x { color: red; }</style><script>var secret = "nope";</script></head>
                <body><nav>Home About</nav>
                <article><h1>Heading</h1><p>First paragraph with &quot;quotes&quot;.</p>
                <p>Second paragraph &#8212; with entity.</p><ul><li>Item one</li><li>Item two</li></ul></article>
                <footer>Footer noise</footer></body></html>
                """.trimIndent()
            )
        )

        val page = web.openUrl(server.url("/article").toString())

        assertTrue(page.ok)
        assertEquals("direct", page.source)
        assertEquals("Example & Page", page.title)
        assertTrue(page.text.contains("First paragraph with \"quotes\"."))
        assertTrue(page.text.contains("• Item one"))
        assertFalse(page.text.contains("secret"))
        assertFalse(page.text.contains("Footer noise"))
        assertFalse(page.text.contains("color: red"))
    }

    @Test
    fun openUrlFallsBackToReaderProxyWhenDirectFails() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("Title: Reader Title\n\nMarkdown Content:\n# Hello\n\nReadable body text.")
        )

        val page = web.openUrl(server.url("/blocked").toString())

        assertTrue(page.ok)
        assertEquals("reader", page.source)
        assertEquals("Reader Title", page.title)
        assertTrue(page.text.contains("Readable body text."))
    }

    @Test
    fun normalizeUrlRejectsUnsafeTargets() {
        assertNull(WebTools.normalizeUrl("file:///etc/passwd"))
        assertNull(WebTools.normalizeUrl("javascript:alert(1)"))
        assertNull(WebTools.normalizeUrl("http://localhost:8080/admin"))
        assertNull(WebTools.normalizeUrl("http://192.168.1.1/router"))
        assertNull(WebTools.normalizeUrl("http://10.0.0.5"))
        assertNull(WebTools.normalizeUrl("http://172.20.1.4"))
        assertNull(WebTools.normalizeUrl("http://printer.local"))
        assertEquals("https://example.com/", WebTools.normalizeUrl("example.com"))
        assertEquals("https://example.com/a?b=1", WebTools.normalizeUrl("https://example.com/a?b=1"))
    }

    @Test
    fun entitiesAndLimitsAreHandled() {
        assertEquals("A & B — “quoted” … سلام", WebTools.decodeEntities("A &amp; B &mdash; &ldquo;quoted&rdquo; &hellip; سلام"))
        assertEquals("He said ok", WebTools.cleanText("<div>He said <b>ok</b></div>"))
        assertEquals("سلام دنیا", WebTools.decodeEntities("&#1587;&#1604;&#1575;&#1605; &#x62F;&#1606;&#1740;&#1575;"))
        val limited = WebTools.limitText("One sentence. Two sentence. Three sentence.", 30)
        assertTrue(limited.length <= 30)
        assertTrue(limited.endsWith("."))
    }
}
