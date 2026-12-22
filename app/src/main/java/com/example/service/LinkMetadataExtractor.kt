package com.example.service

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import com.example.data.model.ArticleVideoItem
import com.example.data.model.VideoType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class ExtractedPageMetadata(
    val normalizedUrl: String,
    val domain: String,
    val title: String,
    val excerpt: String,
    val fullText: String,
    val coverImageUrl: String?,
    val faviconUrl: String?,
    val videoUrl: String?,
    val videoType: VideoType,
    val extractionNote: String? = null
)

data class FullArticleContent(
    val fullText: String,
    val excerpt: String,
    val imageUrls: List<String>,
    val videos: List<ArticleVideoItem>
)

private const val TAG = "LinkMetadataExtractor"

class LinkMetadataExtractor(private val appContext: Context) {

    // In-memory cookie jar handles simple redirect/cookie handshakes and merges live WebView cookies
    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    private val httpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                synchronized(list) {
                    cookies.forEach { cookie ->
                        list.removeAll { it.name == cookie.name }
                        list.add(cookie)
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val merged = mutableMapOf<String, Cookie>()
                cookieStore[url.host]?.let { list ->
                    synchronized(list) {
                        list.forEach { merged[it.name] = it }
                    }
                }
                // Merge cookies obtained by the in-app WebView (e.g. Cloudflare / consent cookies)
                runCatching {
                    val webCookieHeader = CookieManager.getInstance().getCookie(url.toString())
                    if (!webCookieHeader.isNullOrBlank()) {
                        webCookieHeader.split(';').forEach { pair ->
                            val idx = pair.indexOf('=')
                            if (idx > 0) {
                                val name = pair.substring(0, idx).trim()
                                val value = pair.substring(idx + 1).trim()
                                if (name.isNotBlank() && !merged.containsKey(name)) {
                                    Cookie.parse(url, "$name=$value")?.let { merged[name] = it }
                                }
                            }
                        }
                    }
                }
                return merged.values.toList()
            }
        })
        .build()

    private sealed interface HtmlFetchResult {
        data class Success(val html: String) : HtmlFetchResult
        data class Blocked(val code: Int) : HtmlFetchResult
        data class Failure(val error: Exception) : HtmlFetchResult
    }

    private fun Request.Builder.applyBrowserHeaders(
        origin: String,
        isMobile: Boolean = false,
        referer: String? = "$origin/",
        accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
        fetchDest: String = "document",
        fetchMode: String = "navigate"
    ): Request.Builder {
        val ua = if (isMobile) MOBILE_CHROME_UA else DESKTOP_CHROME_UA
        val platform = if (isMobile) "\"Android\"" else "\"Windows\""
        val mobileFlag = if (isMobile) "?1" else "?0"
        val fetchSite = when {
            referer == null -> "none"
            referer.startsWith(origin, ignoreCase = true) -> "same-origin"
            else -> "cross-site"
        }
        header("User-Agent", ua)
        header("Accept", accept)
        header("Accept-Language", "en-US,en;q=0.9")
        header("Sec-CH-UA", "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\", \"Google Chrome\";v=\"131\"")
        header("Sec-CH-UA-Mobile", mobileFlag)
        header("Sec-CH-UA-Platform", platform)
        header("Sec-Fetch-Dest", fetchDest)
        header("Sec-Fetch-Mode", fetchMode)
        header("Sec-Fetch-Site", fetchSite)
        if (fetchDest == "document") {
            header("Sec-Fetch-User", "?1")
            header("Upgrade-Insecure-Requests", "1")
        }
        if (!referer.isNullOrBlank()) {
            header("Referer", referer)
        }
        return this
    }

    private fun fetchHtmlWithBrowserRetry(
        normalizedUrl: String,
        origin: String,
        maxBytes: Long = 1_500_000L
    ): HtmlFetchResult {
        val attempts = listOf(
            Triple(false, "$origin/", "desktop"),
            Triple(true, "https://www.google.com/", "mobile")
        )
        var lastBlockedCode: Int? = null
        var lastError: Exception? = null

        for ((isMobile, referer, label) in attempts) {
            try {
                val req = Request.Builder()
                    .url(normalizedUrl)
                    .applyBrowserHeaders(origin = origin, isMobile = isMobile, referer = referer)
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    val code = response.code
                    if (code in BLOCKED_HTTP_CODES) {
                        Log.w(TAG, "Attempt ($label) blocked with HTTP $code for $normalizedUrl")
                        lastBlockedCode = code
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastError = IllegalStateException("HTTP $code")
                        return@use
                    }
                    val source = response.body?.source()
                    source?.request(maxBytes)
                    val html = source?.buffer?.clone()?.readUtf8().orEmpty()
                    if (html.isBlank()) {
                        lastError = IllegalStateException("Empty page")
                        return@use
                    }
                    if (looksLikeChallengePage(findTagContent(html, "title").orEmpty(), html.take(4000))) {
                        Log.w(TAG, "Attempt ($label) returned bot challenge page for $normalizedUrl")
                        lastBlockedCode = 403
                        return@use
                    }
                    return HtmlFetchResult.Success(html)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        return when {
            lastBlockedCode != null -> HtmlFetchResult.Blocked(lastBlockedCode)
            lastError != null -> HtmlFetchResult.Failure(lastError)
            else -> HtmlFetchResult.Failure(IllegalStateException("Could not load article"))
        }
    }

    private fun tryFetchWordPressFullArticleBySlug(normalizedUrl: String, origin: String): FullArticleContent? {
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return null
        val slug = uri.path.trimEnd('/').substringAfterLast('/').substringBefore('.').trim()
        if (slug.length < 3 || slug.contains('/')) return null
        return try {
            val encodedSlug = java.net.URLEncoder.encode(slug, "UTF-8")
            val req = Request.Builder()
                .url("$origin/wp-json/wp/v2/posts?slug=$encodedSlug&_embed=1")
                .applyBrowserHeaders(
                    origin = origin,
                    isMobile = false,
                    referer = "$origin/",
                    accept = "application/json,text/plain,*/*",
                    fetchDest = "empty",
                    fetchMode = "cors"
                )
                .build()
            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty().trimStart()
                if (!body.startsWith("[")) return@use null
                val arr = org.json.JSONArray(body)
                if (arr.length() == 0) return@use null
                val obj = arr.getJSONObject(0)
                val rawContent = obj.optJSONObject("content")?.optString("rendered").orEmpty()
                if (rawContent.length < 150) return@use null

                val paragraphs = extractReadableParagraphs(rawContent, maxParagraphs = 60, minLen = 25)
                val fullText = if (paragraphs.isNotEmpty()) {
                    paragraphs.joinToString("\n\n").take(25_000).trim()
                } else {
                    decodeHtmlEntities(
                        rawContent
                            .replace(Regex("(?i)</p>|<br\\s*/?>"), "\n\n")
                            .replace(HTML_TAG_REGEX, " ")
                            .replace(Regex("[ \\t]+"), " ")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()
                    ).take(25_000)
                }
                if (fullText.length < 140) return@use null

                val rawExcerpt = obj.optJSONObject("excerpt")?.optString("rendered").orEmpty()
                val excerpt = decodeHtmlEntities(
                    rawExcerpt.replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim()
                ).ifBlank { fullText.take(260) }.take(280)
                val featuredUrl = obj.optJSONObject("_embedded")
                    ?.optJSONArray("wp:featuredmedia")
                    ?.optJSONObject(0)
                    ?.optString("source_url")
                    ?.takeIf { it.isNotBlank() }
                val images = extractAllImagesFromHtml(rawContent, normalizedUrl, featuredUrl)
                    .filterNot { isJunkImageUrl(it) }
                    .take(12)
                val videos = extractAllVideosFromHtml(rawContent, normalizedUrl, normalizedUrl).take(8)
                FullArticleContent(
                    fullText = fullText,
                    excerpt = excerpt,
                    imageUrls = images,
                    videos = videos
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fetches the actual article URL and extracts the full, un-truncated body text
     * (via JSON-LD articleBody, focused story-body containers, and readable paragraphs)
     * plus any inline photos and embedded videos.
     * Falls back cleanly to a mobile Chrome retry and WordPress slug API before signaling
     * BROWSER_FALLBACK for the attached in-app WebView extractor.
     */
    suspend fun fetchFullArticleContent(url: String): Result<FullArticleContent> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = normalizeUrl(url)
            val origin = runCatching {
                val u = URI(normalizedUrl)
                "${u.scheme ?: "https"}://${u.host}"
            }.getOrDefault(normalizedUrl)

            when (val fetchRes = fetchHtmlWithBrowserRetry(normalizedUrl, origin, maxBytes = 1_500_000L)) {
                is HtmlFetchResult.Success -> {
                    val html = fetchRes.html
                    val jsonLdText = extractArticleBodyFromJsonLd(html)
                    val focusedHtml = extractArticleContainerHtml(html)
                    val containerParagraphs = if (focusedHtml != null) {
                        extractReadableParagraphs(focusedHtml, maxParagraphs = 60, minLen = 28)
                    } else emptyList()
                    val globalParagraphs = if (containerParagraphs.size < 3) {
                        extractReadableParagraphs(html, maxParagraphs = 50, minLen = 50)
                    } else emptyList()

                    val bestParagraphs = when {
                        containerParagraphs.joinToString("\n\n").length >= (jsonLdText?.length ?: 0) && containerParagraphs.size >= 2 -> containerParagraphs
                        !jsonLdText.isNullOrBlank() && jsonLdText.length >= 220 -> formatJsonLdParagraphs(jsonLdText)
                        containerParagraphs.isNotEmpty() -> containerParagraphs
                        else -> globalParagraphs
                    }

                    val fullText = bestParagraphs.joinToString("\n\n").take(25_000).trim()
                    if (fullText.length >= 120) {
                        val ogImage = findMetaContent(html, "property", "og:image")
                            ?: findMetaContent(html, "property", "og:image:secure_url")
                            ?: findMetaContent(html, "name", "twitter:image")
                        val ogDesc = findMetaContent(html, "property", "og:description")
                            ?: findMetaContent(html, "name", "description")
                        val mediaHtml = focusedHtml ?: html
                        val allImages = extractAllImagesFromHtml(mediaHtml, normalizedUrl, ogImage)
                            .filterNot { isJunkImageUrl(it) }
                            .take(12)
                        val allVideos = extractAllVideosFromHtml(mediaHtml, normalizedUrl, normalizedUrl)
                            .take(8)
                        val excerpt = decodeHtmlEntities(
                            (ogDesc ?: bestParagraphs.firstOrNull() ?: fullText).trim()
                        ).take(280)

                        return@withContext Result.success(
                            FullArticleContent(
                                fullText = fullText,
                                excerpt = excerpt,
                                imageUrls = allImages,
                                videos = allVideos
                            )
                        )
                    }
                    // HTML loaded but body may be JS-rendered — try WP slug API before browser fallback
                    tryFetchWordPressFullArticleBySlug(normalizedUrl, origin)?.let {
                        return@withContext Result.success(it)
                    }
                    Result.failure(Exception(BROWSER_FALLBACK_SIGNAL))
                }
                is HtmlFetchResult.Blocked -> {
                    tryFetchWordPressFullArticleBySlug(normalizedUrl, origin)?.let {
                        return@withContext Result.success(it)
                    }
                    Result.failure(Exception(BROWSER_FALLBACK_SIGNAL))
                }
                is HtmlFetchResult.Failure -> {
                    tryFetchWordPressFullArticleBySlug(normalizedUrl, origin)?.let {
                        return@withContext Result.success(it)
                    }
                    Result.failure(Exception(BROWSER_FALLBACK_SIGNAL))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Full article fetch failed for $url: ${e.message}")
            Result.failure(Exception(BROWSER_FALLBACK_SIGNAL))
        }
    }

    suspend fun extract(rawInput: String): Result<ExtractedPageMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = normalizeUrl(rawInput)
            val uri = URI(normalizedUrl)
            val domain = uri.host.orEmpty().removePrefix("www.")
            if (domain.isBlank()) {
                throw IllegalArgumentException("Please enter a valid website URL (e.g., https://example.com).")
            }

            // 1. Direct media link shortcut (.mp4, .webm, .m3u8, .mov)
            if (isDirectVideoUrl(normalizedUrl)) {
                val filename = uri.path.substringAfterLast('/').ifBlank { domain }
                return@runCatching ExtractedPageMetadata(
                    normalizedUrl = normalizedUrl,
                    domain = domain,
                    title = filename.substringBeforeLast('.').replace('-', ' ').replace('_', ' ')
                        .replaceFirstChar { it.titlecase() }.ifBlank { "Video from $domain" },
                    excerpt = "Direct video stream from $domain. Plays natively right inside Folio.",
                    fullText = "Direct video stream hosted at $normalizedUrl.\n\nYou can watch this video natively in Folio without opening an external browser.",
                    coverImageUrl = null,
                    faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                    videoUrl = normalizedUrl,
                    videoType = VideoType.DIRECT_MEDIA
                )
            }

            val directYouTubeId = extractYouTubeId(normalizedUrl)
            val directVimeoId = extractVimeoId(normalizedUrl)

            // 2. Stage 1: Browser-like OkHttp fetch
            val okHttpResult = fetchViaOkHttp(normalizedUrl, domain, directYouTubeId, directVimeoId)
            if (okHttpResult is FetchOutcome.Success) {
                val meta = okHttpResult.metadata
                if (!looksLikeChallengePage(meta.title, meta.fullText)) {
                    return@runCatching meta
                }
                Log.w(TAG, "OkHttp returned a bot-challenge page for $domain; trying fallbacks")
            }

            // 3. Stage 2: If blocked (HTTP 403/401/406/429/503) or challenge page, try WordPress JSON or RSS/Atom feed
            // (fast, pure HTTP — never spawns an offscreen Chromium renderer process)
            val wpMeta = tryFetchWordPressJsonFallback(normalizedUrl, domain)
            if (wpMeta != null) {
                Log.i(TAG, "Loaded $domain metadata via WordPress JSON API fallback")
                return@runCatching wpMeta
            }

            val rssMeta = tryFetchRssFallback(normalizedUrl, domain)
            if (rssMeta != null) {
                Log.i(TAG, "Loaded $domain metadata via RSS/Atom feed fallback")
                return@runCatching rssMeta
            }

            // 4. Stage 3: Honest graceful fallback when a site strictly blocks automated scraping
            // (so the user can still save the site, let AI categorize by URL/domain, and open it in Live Page!)
            val reason = when (okHttpResult) {
                is FetchOutcome.Blocked -> "This website restricts automated preview reading. Open Live Page inside Folio to browse articles directly."
                is FetchOutcome.Failure -> okHttpResult.error.localizedMessage ?: "Couldn't read full preview automatically."
                else -> "Preview text was restricted by this website."
            }

            if (okHttpResult is FetchOutcome.Blocked) {
                Log.w(TAG, "Returning graceful fallback draft for $domain (HTTP ${okHttpResult.code})")
                val prettyTitle = deriveTitleFromUrl(normalizedUrl, domain)
                return@runCatching ExtractedPageMetadata(
                    normalizedUrl = normalizedUrl,
                    domain = domain,
                    title = prettyTitle,
                    excerpt = "Saved from $domain. Open Live Page inside Folio to browse articles and play embedded videos.",
                    fullText = "Saved from $normalizedUrl.\n\n$reason",
                    coverImageUrl = directYouTubeId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" },
                    faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                    videoUrl = directYouTubeId?.let { "https://www.youtube.com/embed/$it?playsinline=1&rel=0" }
                        ?: directVimeoId?.let { "https://player.vimeo.com/video/$it" },
                    videoType = if (directYouTubeId != null || directVimeoId != null) VideoType.EMBED_WEB else VideoType.NONE,
                    extractionNote = reason
                )
            }

            if (okHttpResult is FetchOutcome.Failure) {
                throw okHttpResult.error
            }

            // Fallback from challenge page
            ExtractedPageMetadata(
                normalizedUrl = normalizedUrl,
                domain = domain,
                title = deriveTitleFromUrl(normalizedUrl, domain),
                excerpt = "Saved from $domain. Open Live Page inside Folio to view full content.",
                fullText = "Saved from $normalizedUrl.\n\n$reason",
                coverImageUrl = directYouTubeId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" },
                faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                videoUrl = directYouTubeId?.let { "https://www.youtube.com/embed/$it?playsinline=1&rel=0" }
                    ?: directVimeoId?.let { "https://player.vimeo.com/video/$it" },
                videoType = if (directYouTubeId != null || directVimeoId != null) VideoType.EMBED_WEB else VideoType.NONE,
                extractionNote = reason
            )
        }
    }

    private sealed interface FetchOutcome {
        data class Success(val metadata: ExtractedPageMetadata) : FetchOutcome
        data class Blocked(val code: Int) : FetchOutcome
        data class Failure(val error: Throwable) : FetchOutcome
    }

    /**
     * Fetches the actual stream of individual articles/posts (with each article's own image,
     * embedded video, excerpt, full text, and timestamp) from a website so the News Feed
     * scrolls like a Reddit custom feed instead of showing one static card per domain.
     */
    suspend fun fetchArticlesForSite(siteUrl: String, fallbackSite: ExtractedPageMetadata? = null): List<com.example.data.repository.NewArticlePayload> =
        withContext(Dispatchers.IO) {
            val normalizedUrl = runCatching { normalizeUrl(siteUrl) }.getOrDefault(siteUrl)
            val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return@withContext emptyList()
            val domain = uri.host.orEmpty().removePrefix("www.")
            val origin = "${uri.scheme ?: "https"}://${uri.host}"

            // 1. WordPress REST API (best fidelity: high-res featured image, full HTML content for videos, exact publish date!)
            val wpArticles = fetchWordPressArticles(origin, normalizedUrl)
            if (wpArticles.size >= 2 || (wpArticles.isNotEmpty() && !isWeakSingleArticle(wpArticles.first(), domain))) {
                Log.i(TAG, "Extracted ${wpArticles.size} WordPress articles from $domain")
                return@withContext wpArticles
            }

            // 2. Fetch homepage HTML once so we can auto-discover <link rel="alternate" type="application/rss+xml">
            val homepageHtml = fetchPageHtmlString(normalizedUrl)
            val discoveredFeedUrls = if (homepageHtml != null) {
                discoverFeedLinksFromHtml(homepageHtml, normalizedUrl)
            } else emptyList()

            // 3. RSS / Atom feed (checks discovered <link rel="alternate"> FIRST, then known news feeds & standard paths)
            val rssArticles = fetchRssArticles(origin, normalizedUrl, domain, discoveredFeedUrls)
            if (rssArticles.isNotEmpty()) {
                Log.i(TAG, "Extracted ${rssArticles.size} RSS/Atom articles from $domain")
                return@withContext rssArticles
            }

            // 4. Pure-HTTP smart HTML article + headline scraper (no WebView / Chromium renderer overhead)
            if (homepageHtml != null && !looksLikeChallengePage("", homepageHtml.take(2500))) {
                val htmlArticles = parseHtmlListingArticles(homepageHtml, normalizedUrl, domain)
                if (htmlArticles.isNotEmpty()) {
                    Log.i(TAG, "Extracted ${htmlArticles.size} HTML articles from $domain")
                    return@withContext htmlArticles
                }
            }

            // 5. Public RSS-to-JSON bridge fallback for sites whose firewall blocks mobile IPs directly
            val bridgedArticles = fetchViaRss2JsonFallback(origin, normalizedUrl, domain, discoveredFeedUrls)
            if (bridgedArticles.isNotEmpty()) {
                Log.i(TAG, "Extracted ${bridgedArticles.size} articles via rss2json bridge from $domain")
                return@withContext bridgedArticles
            }

            // 6. Direct YouTube / Vimeo / single article fallback so nothing is ever blank
            val meta = fallbackSite ?: extract(normalizedUrl).getOrNull()
            if (meta != null) {
                // Only treat homepage fallback as a video if the URL itself is a direct video/YouTube/Vimeo page
                val isDirectVideoPage = isDirectVideoUrl(meta.normalizedUrl) ||
                    extractYouTubeId(meta.normalizedUrl) != null ||
                    extractVimeoId(meta.normalizedUrl) != null
                return@withContext listOf(
                    com.example.data.repository.NewArticlePayload(
                        url = meta.normalizedUrl,
                        title = meta.title,
                        excerpt = meta.excerpt,
                        fullText = meta.fullText,
                        coverImageUrl = meta.coverImageUrl,
                        videoUrl = if (isDirectVideoPage) meta.videoUrl else null,
                        videoType = if (isDirectVideoPage) meta.videoType else VideoType.NONE,
                        publishedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            emptyList()
        }

    private fun isWeakSingleArticle(article: com.example.data.repository.NewArticlePayload, domain: String): Boolean {
        return article.title.equals(domain, ignoreCase = true) || article.title.split(" ").size < 3
    }

    private fun fetchPageHtmlString(pageUrl: String): String? {
        val origin = runCatching {
            val u = URI(pageUrl)
            "${u.scheme ?: "https"}://${u.host}"
        }.getOrDefault(pageUrl)
        return when (val res = fetchHtmlWithBrowserRetry(pageUrl, origin, maxBytes = 1_200_000L)) {
            is HtmlFetchResult.Success -> res.html
            else -> null
        }
    }

    private fun discoverFeedLinksFromHtml(html: String, baseUrl: String): List<String> {
        val found = mutableListOf<String>()
        val linkTagMatcher = Pattern.compile("""<link\b[^>]*>""", Pattern.CASE_INSENSITIVE).matcher(html)
        while (linkTagMatcher.find()) {
            val tag = linkTagMatcher.group().orEmpty()
            val lower = tag.lowercase()
            if (!lower.contains("alternate")) continue
            if (!(lower.contains("rss") || lower.contains("atom") || lower.contains("application/xml") || lower.contains("text/xml"))) {
                continue
            }
            val hrefMatch = Pattern.compile("""\bhref\s*=\s*["']([^"']+)["']""", Pattern.CASE_INSENSITIVE).matcher(tag)
            if (hrefMatch.find()) {
                val rawHref = hrefMatch.group(1)?.let { decodeHtmlEntities(it) }?.trim().orEmpty()
                if (rawHref.isNotBlank() && !rawHref.contains("comments/feed", true)) {
                    val resolved = resolveUrl(baseUrl, rawHref)
                    if (resolved.startsWith("http", true)) found.add(resolved)
                }
            }
        }
        return found.distinct().take(6)
    }

    private fun buildCandidateFeedUrls(
        origin: String,
        domain: String,
        discovered: List<String>
    ): List<String> {
        val knownNewsFeeds = mutableListOf<String>()
        val d = domain.lowercase()
        when {
            d.contains("ndtv.com") -> {
                knownNewsFeeds += "https://feeds.feedburner.com/ndtvnews-top-stories"
                knownNewsFeeds += "https://feeds.feedburner.com/ndtvnews-latest"
            }
            d.contains("timesofindia") -> knownNewsFeeds += "https://timesofindia.indiatimes.com/rssfeedstopstories.cms"
            d.contains("thehindu.com") -> knownNewsFeeds += "https://www.thehindu.com/feeder/default.rss"
            d.contains("indianexpress.com") -> knownNewsFeeds += "https://indianexpress.com/feed/"
            d.contains("bbc.") -> knownNewsFeeds += "https://feeds.bbci.co.uk/news/rss.xml"
            d.contains("reuters.com") -> knownNewsFeeds += "https://www.reutersagency.com/feed/"
            d.contains("theverge.com") -> knownNewsFeeds += "https://www.theverge.com/rss/index.xml"
            d.contains("wired.com") -> knownNewsFeeds += "https://www.wired.com/feed/rss"
            d.contains("arstechnica.com") -> knownNewsFeeds += "https://feeds.arstechnica.com/arstechnica/index"
            d.contains("engadget.com") -> knownNewsFeeds += "https://www.engadget.com/rss.xml"
        }
        return (discovered + knownNewsFeeds + listOf(
            "$origin/feed/",
            "$origin/feed",
            "$origin/?feed=rss2",
            "$origin/rss/",
            "$origin/rss",
            "$origin/rss.xml",
            "$origin/atom.xml",
            "$origin/index.xml",
            "$origin/rss/home",
            "$origin/news/rss.xml",
            "$origin/feeds/posts/default"
        )).distinct()
    }

    private fun fetchWordPressArticles(origin: String, baseUrl: String): List<com.example.data.repository.NewArticlePayload> {
        val endpoints = listOf(
            "$origin/wp-json/wp/v2/posts?per_page=15&_embed=1",
            "$origin/index.php?rest_route=/wp/v2/posts&per_page=15&_embed=1"
        )
        for (endpoint in endpoints) {
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .applyBrowserHeaders(
                        origin = origin,
                        isMobile = false,
                        referer = "$origin/",
                        accept = "application/json,text/plain,*/*",
                        fetchDest = "empty",
                        fetchMode = "cors"
                    )
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body?.string().orEmpty()
                    val parsed = parseWordPressJson(body, baseUrl)
                    if (parsed.isNotEmpty()) return parsed
                }
            } catch (_: Exception) {
                // Try next WordPress endpoint
            }
        }
        return emptyList()
    }

    private fun fetchViaRss2JsonFallback(
        origin: String,
        baseUrl: String,
        domain: String,
        discoveredFeedUrls: List<String> = emptyList()
    ): List<com.example.data.repository.NewArticlePayload> {
        val feedCandidates = buildCandidateFeedUrls(origin, domain, discoveredFeedUrls).take(8)
        for (feedUrl in feedCandidates) {
            try {
                val encoded = java.net.URLEncoder.encode(feedUrl, "UTF-8")
                val req = Request.Builder()
                    .url("https://api.rss2json.com/v1/api.json?rss_url=$encoded")
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body?.string().orEmpty()
                    val root = org.json.JSONObject(body)
                    if (root.optString("status") != "ok") return@use
                    val items = root.optJSONArray("items") ?: return@use
                    val out = mutableListOf<com.example.data.repository.NewArticlePayload>()
                    for (i in 0 until items.length().coerceAtMost(20)) {
                        val obj = items.getJSONObject(i)
                        val link = obj.optString("link").trim().ifBlank { continue }
                        val title = decodeHtmlEntities(obj.optString("title").replace(HTML_TAG_REGEX, "").trim())
                        if (title.isBlank()) continue
                        val rawContent = obj.optString("content").ifBlank { obj.optString("description") }
                        val cleanText = decodeHtmlEntities(
                            rawContent
                                .replace(Regex("(?i)</p>|<br\\s*/?>"), "\n\n")
                                .replace(HTML_TAG_REGEX, " ")
                                .replace(Regex("[ \\t]+"), " ")
                                .replace(Regex("\\n{3,}"), "\n\n")
                                .trim()
                        ).take(4500)
                        val rawDesc = decodeHtmlEntities(
                            obj.optString("description").replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim()
                        ).take(280)
                        val rawCover = obj.optString("thumbnail").takeIf { it.isNotBlank() }
                            ?: obj.optJSONObject("enclosure")?.optString("link")?.takeIf { it.isNotBlank() }
                        val allImages = extractAllImagesFromHtml(rawContent, baseUrl, rawCover)
                        val allVideos = extractAllVideosFromHtml(rawContent, baseUrl, link)
                        val firstVideo = allVideos.firstOrNull()
                        val coverUrl = allImages.firstOrNull() ?: firstVideo?.thumbnailUrl
                        val pubMillis = parseRssOrIsoDate(obj.optString("pubDate"))
                            ?: (System.currentTimeMillis() - i * 3_600_000L)
                        out.add(
                            com.example.data.repository.NewArticlePayload(
                                url = link,
                                title = title.take(200),
                                excerpt = rawDesc.ifBlank { cleanText.take(260) },
                                fullText = cleanText.ifBlank { rawDesc },
                                coverImageUrl = coverUrl,
                                videoUrl = firstVideo?.url,
                                videoType = firstVideo?.type ?: VideoType.NONE,
                                publishedAtMillis = pubMillis,
                                imageUrls = allImages,
                                videos = allVideos
                            )
                        )
                    }
                    if (out.isNotEmpty()) return out
                }
            } catch (_: Exception) {
                // Try next RSS candidate
            }
        }
        return emptyList()
    }

    private fun fetchRssArticles(
        origin: String,
        baseUrl: String,
        domain: String,
        discoveredFeedUrls: List<String> = emptyList()
    ): List<com.example.data.repository.NewArticlePayload> {
        val candidates = buildCandidateFeedUrls(origin, domain, discoveredFeedUrls)
        for (feedUrl in candidates) {
            try {
                val req = Request.Builder()
                    .url(feedUrl)
                    .applyBrowserHeaders(
                        origin = origin,
                        isMobile = false,
                        referer = "$origin/",
                        accept = "application/rss+xml,application/atom+xml,application/xml,text/xml;q=0.9,*/*;q=0.8",
                        fetchDest = "empty",
                        fetchMode = "cors"
                    )
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val source = response.body?.source()
                    source?.request(900_000L)
                    val xml = source?.buffer?.clone()?.readUtf8().orEmpty()
                    if (!xml.contains("<rss", true) && !xml.contains("<feed", true)) return@use

                    val out = mutableListOf<com.example.data.repository.NewArticlePayload>()
                    val itemMatcher = RSS_ITEM_PATTERN.matcher(xml)
                    var index = 0
                    while (itemMatcher.find() && out.size < 20) {
                        val block = itemMatcher.group(1).orEmpty()
                        val title = findTagContent(block, "title")?.let { decodeCdataAndEntities(it) }?.trim().orEmpty()
                        if (title.isBlank()) continue

                        val link = findTagContent(block, "link")?.let { decodeCdataAndEntities(it) }?.trim()
                            ?.takeIf { it.startsWith("http", true) }
                            ?: findAtomLink(block)
                            ?: continue

                        val rawHtml = (findTagContent(block, "content:encoded")
                            ?: findTagContent(block, "content")
                            ?: findTagContent(block, "description")
                            ?: findTagContent(block, "summary"))
                            ?.let { decodeCdataAndEntities(it) }.orEmpty()

                        val cleanText = rawHtml
                            .replace(Regex("(?i)</p>|<br\\s*/?>"), "\n\n")
                            .replace(HTML_TAG_REGEX, " ")
                            .replace(Regex("[ \\t]+"), " ")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()

                        val mediaThumb = findMediaThumbnail(block)?.let { resolveUrl(baseUrl, it) }
                        val allImages = extractAllImagesFromHtml(rawHtml, baseUrl, mediaThumb)
                        val allVideos = extractAllVideosFromHtml(rawHtml, baseUrl, link)
                        val firstVideo = allVideos.firstOrNull()
                        val directYt = extractYouTubeId(link)
                        val coverUrl = allImages.firstOrNull()
                            ?: firstVideo?.thumbnailUrl
                            ?: directYt?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }

                        val pubRaw = findTagContent(block, "pubDate")
                            ?: findTagContent(block, "published")
                            ?: findTagContent(block, "updated")
                        val pubMillis = parseRssOrIsoDate(pubRaw)
                            ?: (System.currentTimeMillis() - index * 3_600_000L)

                        out.add(
                            com.example.data.repository.NewArticlePayload(
                                url = link,
                                title = title.take(200),
                                excerpt = cleanText.take(280),
                                fullText = cleanText.take(4500),
                                coverImageUrl = coverUrl,
                                videoUrl = firstVideo?.url,
                                videoType = firstVideo?.type ?: VideoType.NONE,
                                publishedAtMillis = pubMillis,
                                imageUrls = allImages,
                                videos = allVideos
                            )
                        )
                        index++
                    }
                    if (out.isNotEmpty()) return out
                }
            } catch (_: Exception) {
                // Try next RSS URL candidate
            }
        }
        return emptyList()
    }

    private fun findAtomLink(xmlBlock: String): String? {
        val m = Pattern.compile("""<link[^>]*\bhref\s*=\s*["']([^"']+)["']""", Pattern.CASE_INSENSITIVE).matcher(xmlBlock)
        return if (m.find()) m.group(1)?.let { decodeHtmlEntities(it) } else null
    }

    private fun parseIsoDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val formats = listOf("yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss.SSSX")
        for (fmt in formats) {
            runCatching {
                val sdf = java.text.SimpleDateFormat(fmt, java.util.Locale.US)
                sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                return sdf.parse(raw.trim().take(24))?.time
            }
        }
        return null
    }

    private fun parseRssOrIsoDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        parseIsoDate(trimmed)?.let { return it }
        val rfcFormats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "dd MMM yyyy HH:mm:ss Z"
        )
        for (fmt in rfcFormats) {
            runCatching {
                val sdf = java.text.SimpleDateFormat(fmt, java.util.Locale.US)
                return sdf.parse(trimmed)?.time
            }
        }
        return null
    }

    private fun fetchViaOkHttp(
        normalizedUrl: String,
        domain: String,
        directYouTubeId: String?,
        directVimeoId: String?
    ): FetchOutcome {
        val origin = runCatching {
            val u = URI(normalizedUrl)
            "${u.scheme ?: "https"}://${u.host}"
        }.getOrDefault(normalizedUrl)
        val attempts = listOf(
            false to "$origin/",
            true to "https://www.google.com/"
        )
        var lastBlocked: Int? = null
        var lastFailure: Throwable? = null
        for ((isMobile, referer) in attempts) {
            try {
                val request = Request.Builder()
                    .url(normalizedUrl)
                    .applyBrowserHeaders(origin = origin, isMobile = isMobile, referer = referer)
                    .header("Cache-Control", "no-cache")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code in BLOCKED_HTTP_CODES) {
                        lastBlocked = code
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastFailure = IllegalStateException("Website responded with HTTP $code.")
                        return@use
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.startsWith("video/")) {
                        return FetchOutcome.Success(
                            ExtractedPageMetadata(
                                normalizedUrl = normalizedUrl,
                                domain = domain,
                                title = "Video from $domain",
                                excerpt = "Direct video stream from $domain. Plays natively right inside Folio.",
                                fullText = "Direct video stream hosted at $normalizedUrl.",
                                coverImageUrl = null,
                                faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                                videoUrl = normalizedUrl,
                                videoType = VideoType.DIRECT_MEDIA
                            )
                        )
                    }
                    val source = response.body?.source()
                    source?.request(1_200_000L)
                    val html = source?.buffer?.clone()?.readUtf8().orEmpty()
                    if (looksLikeChallengePage(findTagContent(html, "title").orEmpty(), html.take(4000))) {
                        lastBlocked = 403
                        return@use
                    }
                    return FetchOutcome.Success(parseHtml(normalizedUrl, domain, html, directYouTubeId, directVimeoId))
                }
            } catch (e: Exception) {
                lastFailure = e
            }
        }
        return when {
            lastBlocked != null -> FetchOutcome.Blocked(lastBlocked)
            else -> FetchOutcome.Failure(lastFailure ?: IllegalStateException("Could not load website"))
        }
    }

    /**
     * Tries common RSS/Atom feeds (works reliably on WordPress & editorial sites like
     * beforesandafters.com even when HTML pages sit behind strict bot rules).
     */
    private fun tryFetchRssFallback(normalizedUrl: String, domain: String): ExtractedPageMetadata? {
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return null
        val origin = "${uri.scheme ?: "https"}://${uri.host}"
        val candidates = listOf(
            "$origin/feed/",
            "$origin/rss/",
            "$origin/rss.xml",
            "$origin/atom.xml"
        )
        for (feedUrl in candidates) {
            try {
                val req = Request.Builder()
                    .url(feedUrl)
                    .applyBrowserHeaders(
                        origin = origin,
                        isMobile = false,
                        referer = "$origin/",
                        accept = "application/rss+xml,application/atom+xml,application/xml,text/xml;q=0.9,*/*;q=0.8",
                        fetchDest = "empty",
                        fetchMode = "cors"
                    )
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val source = response.body?.source()
                    source?.request(500_000L)
                    val xml = source?.buffer?.clone()?.readUtf8().orEmpty()
                    if (!xml.contains("<rss", true) && !xml.contains("<feed", true)) return@use

                    val channelTitle = findTagContent(xml, "title")?.let { decodeCdataAndEntities(it) }?.trim()
                    val channelDesc = findTagContent(xml, "description")?.let { decodeCdataAndEntities(it) }
                        ?.replace(HTML_TAG_REGEX, " ")?.trim()

                    // Gather first few item titles & summaries for rich context & Facebook-style feed reading
                    val itemMatcher = RSS_ITEM_PATTERN.matcher(xml)
                    val itemSnippets = mutableListOf<String>()
                    var firstCover: String? = null
                    var firstVideo: String? = null
                    var firstVideoType = VideoType.NONE

                    while (itemMatcher.find() && itemSnippets.size < 4) {
                        val block = itemMatcher.group(1).orEmpty()
                        val itemTitle = findTagContent(block, "title")?.let { decodeCdataAndEntities(it) }?.trim()
                        val itemDesc = (findTagContent(block, "content:encoded") ?: findTagContent(block, "description"))
                            ?.let { decodeCdataAndEntities(it) }.orEmpty()

                        if (firstCover == null) {
                            firstCover = findFirstImageInHtml(itemDesc)?.let { resolveUrl(normalizedUrl, it) }
                                ?: findMediaThumbnail(block)?.let { resolveUrl(normalizedUrl, it) }
                        }
                        if (firstVideo == null) {
                            val (vUrl, vType) = detectVideo(normalizedUrl, itemDesc, null, null)
                            if (vUrl != null) {
                                firstVideo = vUrl
                                firstVideoType = vType
                            }
                        }
                        val plainSummary = itemDesc.replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim().take(240)
                        if (!itemTitle.isNullOrBlank()) {
                            itemSnippets.add(if (plainSummary.isNotBlank()) "$itemTitle — $plainSummary" else itemTitle)
                        }
                    }

                    val title = channelTitle?.takeIf { it.isNotBlank() } ?: deriveTitleFromUrl(normalizedUrl, domain)
                    val excerpt = (channelDesc?.takeIf { it.length > 25 } ?: itemSnippets.firstOrNull() ?: title).take(280)
                    val fullText = buildString {
                        if (!channelDesc.isNullOrBlank()) {
                            append(channelDesc)
                            append("\n\n")
                        }
                        if (itemSnippets.isNotEmpty()) {
                            append("Recent posts from $domain:\n\n")
                            itemSnippets.forEach { append("• ").append(it).append("\n\n") }
                        }
                    }.trim().ifBlank { excerpt }.take(4500)

                    return ExtractedPageMetadata(
                        normalizedUrl = normalizedUrl,
                        domain = domain,
                        title = title,
                        excerpt = excerpt,
                        fullText = fullText,
                        coverImageUrl = firstCover,
                        faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                        videoUrl = firstVideo,
                        videoType = firstVideoType
                    )
                }
            } catch (_: Exception) {
                // Try next RSS candidate
            }
        }
        return null
    }

    /**
     * Tries the standard WordPress public REST endpoint (/wp-json/wp/v2/posts) to cleanly pull
     * real titles, excerpts, featured images, and embedded videos without spawning WebView.
     */
    private fun tryFetchWordPressJsonFallback(normalizedUrl: String, domain: String): ExtractedPageMetadata? {
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return null
        val origin = "${uri.scheme ?: "https"}://${uri.host}"
        return try {
            val req = Request.Builder()
                .url("$origin/wp-json/wp/v2/posts?per_page=3&_embed=1")
                .applyBrowserHeaders(
                    origin = origin,
                    isMobile = false,
                    referer = "$origin/",
                    accept = "application/json",
                    fetchDest = "empty",
                    fetchMode = "cors"
                )
                .build()
            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (!body.trimStart().startsWith("[")) return@use null
                val arr = org.json.JSONArray(body)
                if (arr.length() == 0) return@use null

                val first = arr.getJSONObject(0)
                val firstTitle = first.optJSONObject("title")?.optString("rendered")
                    ?.let { decodeHtmlEntities(it.replace(HTML_TAG_REGEX, "").trim()) }.orEmpty()
                val firstExcerpt = first.optJSONObject("excerpt")?.optString("rendered")
                    ?.let { decodeHtmlEntities(it.replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim()) }.orEmpty()
                val firstContent = first.optJSONObject("content")?.optString("rendered").orEmpty()
                val featuredImage = first.optJSONObject("_embedded")
                    ?.optJSONArray("wp:featuredmedia")
                    ?.optJSONObject(0)
                    ?.optString("source_url")
                    ?.takeIf { it.isNotBlank() }

                val (videoUrl, videoType) = detectVideo(normalizedUrl, firstContent, null, null)
                val snippets = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val t = obj.optJSONObject("title")?.optString("rendered")
                        ?.let { decodeHtmlEntities(it.replace(HTML_TAG_REGEX, "").trim()) }.orEmpty()
                    val ex = obj.optJSONObject("excerpt")?.optString("rendered")
                        ?.let { decodeHtmlEntities(it.replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim()) }.orEmpty()
                        .take(220)
                    if (t.isNotBlank()) snippets.add(if (ex.isNotBlank()) "$t — $ex" else t)
                }

                ExtractedPageMetadata(
                    normalizedUrl = normalizedUrl,
                    domain = domain,
                    title = firstTitle.ifBlank { deriveTitleFromUrl(normalizedUrl, domain) }.take(180),
                    excerpt = firstExcerpt.ifBlank { snippets.firstOrNull().orEmpty() }.take(280),
                    fullText = buildString {
                        if (snippets.isNotEmpty()) {
                            append("Recent posts from $domain:\n\n")
                            snippets.forEach { append("• ").append(it).append("\n\n") }
                        }
                    }.trim().ifBlank { firstExcerpt }.take(4500),
                    coverImageUrl = featuredImage,
                    faviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                    videoUrl = videoUrl,
                    videoType = videoType
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Pure-HTTP smart listing scraper that works on both <article> blogs and general news sites
     * (scanning compact <article> cards first, then falling back to real headline <h1>/<h2>/<h3> links).
     */
    private fun parseHtmlListingArticles(
        html: String,
        pageUrl: String,
        domain: String
    ): List<com.example.data.repository.NewArticlePayload> {
        val out = mutableListOf<com.example.data.repository.NewArticlePayload>()
        val seenUrls = mutableSetOf<String>()
        val baseHost = runCatching { URI(pageUrl).host.orEmpty().removePrefix("www.") }.getOrDefault(domain)

        // Pass 1: Compact <article> blocks (avoid giant outer wrapper elements)
        val articleMatcher = HTML_ARTICLE_PATTERN.matcher(html)
        var index = 0
        while (articleMatcher.find() && out.size < 20) {
            val block = articleMatcher.group(1).orEmpty()
            // Skip massive page-wrapper <article> tags containing many sub-headings
            val headingCount = Pattern.compile("""<h[1-3]\b""", Pattern.CASE_INSENSITIVE).matcher(block)
                .let { m -> var c = 0; while (m.find()) c++; c }
            if (headingCount > 4) continue

            val headingRaw = (findTagContent(block, "h2")
                ?: findTagContent(block, "h3")
                ?: findTagContent(block, "h1"))
                ?.let { decodeHtmlEntities(it.replace(Regex("\\s+"), " ").trim()) }
                .orEmpty()
            if (!isLikelyArticleTitle(headingRaw)) continue

            // Prefer link inside the heading tag itself, fallback to first article link
            val headingBlockMatch = Pattern.compile(
                """<h[1-3][^>]*>(.*?)</h[1-3]>""",
                Pattern.CASE_INSENSITIVE or Pattern.DOTALL
            ).matcher(block)
            val href = if (headingBlockMatch.find()) {
                val lm = HTML_LINK_PATTERN.matcher(headingBlockMatch.group(1).orEmpty())
                if (lm.find()) lm.group(1)?.let { resolveUrl(pageUrl, it) } else null
            } else {
                val lm = HTML_LINK_PATTERN.matcher(block)
                if (lm.find()) lm.group(1)?.let { resolveUrl(pageUrl, it) } else null
            }
            val safeLink = href?.takeIf { isLikelyArticleUrl(it, baseHost) && seenUrls.add(it) } ?: continue

            val excerpt = (findTagContent(block, "p") ?: "")
                .let { decodeHtmlEntities(it.replace(Regex("\\s+"), " ").trim()) }
                .take(280)
            // Keep at most 4 images per card from HTML listing to avoid scraping entire-page image dumps
            val allImages = extractAllImagesFromHtml(block, pageUrl, null).take(4)
            val allVideos = extractAllVideosFromHtml(block, pageUrl, safeLink).take(2)
            val firstVideo = allVideos.firstOrNull()
            val coverUrl = allImages.firstOrNull() ?: firstVideo?.thumbnailUrl

            out.add(
                com.example.data.repository.NewArticlePayload(
                    url = safeLink,
                    title = headingRaw.take(200),
                    excerpt = excerpt.ifBlank { "Read on $domain" },
                    fullText = excerpt.ifBlank { "Open Live Page inside Folio to read the full article from $domain." },
                    coverImageUrl = coverUrl,
                    videoUrl = firstVideo?.url,
                    videoType = firstVideo?.type ?: VideoType.NONE,
                    publishedAtMillis = System.currentTimeMillis() - index * 3_600_000L,
                    imageUrls = allImages,
                    videos = allVideos
                )
            )
            index++
        }

        if (out.size >= 3) return out

        // Pass 2: News-site headline anchor scan (matches NDTV, BBC, blogs, magazines without <article> tags)
        val headlineAnchorPattern = Pattern.compile(
            """<h[1-4][^>]*>\s*<a[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>\s*</h[1-4]>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val matcher = headlineAnchorPattern.matcher(html)
        while (matcher.find() && out.size < 20) {
            val rawHref = matcher.group(1)?.let { decodeHtmlEntities(it) }.orEmpty()
            val safeLink = resolveUrl(pageUrl, rawHref)
            if (!isLikelyArticleUrl(safeLink, baseHost)) continue
            val rawTitle = matcher.group(2).orEmpty()
                .replace(HTML_TAG_REGEX, " ")
                .let { decodeHtmlEntities(it).replace(Regex("\\s+"), " ").trim() }
            if (!isLikelyArticleTitle(rawTitle)) continue
            if (!seenUrls.add(safeLink)) continue

            // Look in a small window immediately before/after the headline for its thumbnail image
            val winStart = (matcher.start() - 500).coerceAtLeast(0)
            val winEnd = (matcher.end() + 450).coerceAtMost(html.length)
            val snippet = html.substring(winStart, winEnd)
            val imgs = extractAllImagesFromHtml(snippet, pageUrl, null).take(1)
            val pMatch = PARAGRAPH_PATTERN.matcher(html.substring(matcher.end(), (matcher.end() + 500).coerceAtMost(html.length)))
            val excerpt = if (pMatch.find()) {
                decodeHtmlEntities(pMatch.group(1).orEmpty().replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim())
                    .take(260)
            } else ""

            out.add(
                com.example.data.repository.NewArticlePayload(
                    url = safeLink,
                    title = rawTitle.take(200),
                    excerpt = excerpt.ifBlank { "Read on $domain" },
                    fullText = excerpt.ifBlank { "Open Live Page inside Folio to read the full article from $domain." },
                    coverImageUrl = imgs.firstOrNull(),
                    videoUrl = null,
                    videoType = VideoType.NONE,
                    publishedAtMillis = System.currentTimeMillis() - index * 3_600_000L,
                    imageUrls = imgs,
                    videos = emptyList()
                )
            )
            index++
        }

        return out
    }

    private fun isLikelyArticleTitle(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.length < 18 || clean.length > 220) return false
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 3) return false
        val lower = clean.lowercase()
        val navLabels = setOf(
            "read more", "view all", "sign in", "log in", "subscribe now",
            "latest news", "breaking news", "trending now", "privacy policy",
            "terms of service", "contact us", "about us", "cookie policy"
        )
        return navLabels.none { lower == it }
    }

    private fun isLikelyArticleUrl(url: String, baseHost: String): Boolean {
        if (!url.startsWith("http", true)) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host.orEmpty().removePrefix("www.")
        val path = uri.path.orEmpty().lowercase()
        if (path.isBlank() || path == "/") return false
        // Skip obvious non-article utility/category links
        val badSegments = listOf(
            "/category/", "/tag/", "/author/", "/page/", "/login", "/signup",
            "/register", "/subscribe", "/contact", "/about", "/privacy", "/terms",
            "/advertise", "/careers", "/wp-content/", "/wp-admin/", "javascript:", "mailto:"
        )
        if (badSegments.any { path.contains(it) || url.lowercase().contains(it) }) return false
        // Allow same domain or its subdomains
        return host == baseHost || host.endsWith(".$baseHost") || baseHost.endsWith(".$host")
    }

    private fun parseHtml(
        normalizedUrl: String,
        domain: String,
        html: String,
        directYouTubeId: String?,
        directVimeoId: String?
    ): ExtractedPageMetadata {
        val ogTitle = findMetaContent(html, "property", "og:title")
            ?: findMetaContent(html, "name", "twitter:title")
        val pageTitle = findTagContent(html, "title")
        val title = decodeHtmlEntities((ogTitle ?: pageTitle ?: deriveTitleFromUrl(normalizedUrl, domain)).trim()).take(180)

        val ogDesc = findMetaContent(html, "property", "og:description")
            ?: findMetaContent(html, "name", "description")
            ?: findMetaContent(html, "name", "twitter:description")

        val ogImage = findMetaContent(html, "property", "og:image")
            ?: findMetaContent(html, "property", "og:image:secure_url")
            ?: findMetaContent(html, "name", "twitter:image")
        val resolvedCover = ogImage?.let { resolveUrl(normalizedUrl, it) }
            ?: directYouTubeId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }

        val favicon = findFavicon(html, normalizedUrl)
            ?: "https://www.google.com/s2/favicons?sz=128&domain=$domain"

        val (videoUrl, videoType) = detectVideo(
            normalizedUrl = normalizedUrl,
            html = html,
            directYouTubeId = directYouTubeId,
            directVimeoId = directVimeoId
        )

        val extractedParagraphs = extractReadableParagraphs(html)
        val fullText = buildString {
            if (!ogDesc.isNullOrBlank()) {
                append(decodeHtmlEntities(ogDesc.trim()))
            }
            if (extractedParagraphs.isNotEmpty()) {
                val joined = extractedParagraphs.joinToString("\n\n")
                if (isEmpty() || !joined.startsWith(take(40))) {
                    if (isNotEmpty()) append("\n\n")
                    append(joined)
                }
            }
            if (isEmpty()) {
                append("Saved from $domain. Open Live Page view inside Folio to read the full website.")
            }
        }.take(4500)

        val excerpt = decodeHtmlEntities(
            (ogDesc ?: extractedParagraphs.firstOrNull() ?: fullText).trim()
        ).take(280)

        return ExtractedPageMetadata(
            normalizedUrl = normalizedUrl,
            domain = domain,
            title = title,
            excerpt = excerpt,
            fullText = fullText,
            coverImageUrl = resolvedCover,
            faviconUrl = favicon,
            videoUrl = videoUrl,
            videoType = videoType
        )
    }

    private fun looksLikeChallengePage(title: String, body: String): Boolean {
        val combined = "$title $body".lowercase()
        return combined.contains("just a moment...") ||
            combined.contains("attention required! | cloudflare") ||
            combined.contains("checking your browser") ||
            combined.contains("verify you are human") ||
            combined.contains("access denied") && combined.length < 300
    }

    private fun deriveTitleFromUrl(normalizedUrl: String, domain: String): String {
        val uri = runCatching { URI(normalizedUrl) }.getOrNull()
        val lastSegment = uri?.path?.trim('/')?.substringAfterLast('/')
            ?.substringBeforeLast('.')
            ?.replace('-', ' ')
            ?.replace('_', ' ')
            ?.trim()
        return if (!lastSegment.isNullOrBlank() && lastSegment.length >= 4) {
            lastSegment.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } }
        } else {
            domain.substringBefore('.').replaceFirstChar { it.titlecase() }
                .ifBlank { domain }
        }
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotBlank()) { "Please paste a website URL." }
        val urlRegex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
        val matched = urlRegex.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
        if (matched != null) return matched
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun detectVideo(
        normalizedUrl: String,
        html: String,
        directYouTubeId: String?,
        directVimeoId: String?
    ): Pair<String?, VideoType> {
        if (directYouTubeId != null) {
            return "https://www.youtube.com/embed/$directYouTubeId?playsinline=1&rel=0" to VideoType.EMBED_WEB
        }
        if (directVimeoId != null) {
            return "https://player.vimeo.com/video/$directVimeoId" to VideoType.EMBED_WEB
        }

        val ogVideo = findMetaContent(html, "property", "og:video:secure_url")
            ?: findMetaContent(html, "property", "og:video:url")
            ?: findMetaContent(html, "property", "og:video")
            ?: findMetaContent(html, "name", "twitter:player:stream")
        if (!ogVideo.isNullOrBlank()) {
            val resolved = resolveUrl(normalizedUrl, ogVideo)
            if (isDirectVideoUrl(resolved)) return resolved to VideoType.DIRECT_MEDIA
            val yt = extractYouTubeId(resolved)
            if (yt != null) return "https://www.youtube.com/embed/$yt?playsinline=1&rel=0" to VideoType.EMBED_WEB
            val vimeo = extractVimeoId(resolved)
            if (vimeo != null) return "https://player.vimeo.com/video/$vimeo" to VideoType.EMBED_WEB
            return resolved to VideoType.EMBED_WEB
        }

        val videoSrcMatcher = VIDEO_SRC_PATTERN.matcher(html)
        while (videoSrcMatcher.find()) {
            val candidate = videoSrcMatcher.group(1)?.let { decodeHtmlEntities(it) } ?: continue
            val resolved = resolveUrl(normalizedUrl, candidate)
            if (isDirectVideoUrl(resolved)) return resolved to VideoType.DIRECT_MEDIA
        }

        val iframeMatcher = IFRAME_SRC_PATTERN.matcher(html)
        while (iframeMatcher.find()) {
            val src = iframeMatcher.group(1)?.let { decodeHtmlEntities(it) } ?: continue
            val resolved = resolveUrl(normalizedUrl, src)
            val yt = extractYouTubeId(resolved)
            if (yt != null) return "https://www.youtube.com/embed/$yt?playsinline=1&rel=0" to VideoType.EMBED_WEB
            val vimeo = extractVimeoId(resolved)
            if (vimeo != null) return "https://player.vimeo.com/video/$vimeo" to VideoType.EMBED_WEB
        }

        val ytRegex = Regex("""youtube(?:-nocookie)?\.com/embed/([a-zA-Z0-9_-]{11})""")
        ytRegex.find(html)?.groupValues?.getOrNull(1)?.let { id ->
            return "https://www.youtube.com/embed/$id?playsinline=1&rel=0" to VideoType.EMBED_WEB
        }

        val twitterPlayer = findMetaContent(html, "name", "twitter:player")
        if (!twitterPlayer.isNullOrBlank()) {
            return resolveUrl(normalizedUrl, twitterPlayer) to VideoType.EMBED_WEB
        }

        return null to VideoType.NONE
    }

    private fun extractYouTubeId(url: String): String? {
        val patterns = listOf(
            Regex("""[?&]v=([a-zA-Z0-9_-]{11})"""),
            Regex("""youtu\.be/([a-zA-Z0-9_-]{11})"""),
            Regex("""youtube(?:-nocookie)?\.com/embed/([a-zA-Z0-9_-]{11})"""),
            Regex("""youtube\.com/shorts/([a-zA-Z0-9_-]{11})""")
        )
        for (regex in patterns) {
            regex.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun extractVimeoId(url: String): String? {
        val regex = Regex("""vimeo\.com/(?:video/)?(\d{6,12})""")
        return regex.find(url)?.groupValues?.getOrNull(1)
    }

    private fun isDirectVideoUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".mp4") || path.endsWith(".webm") ||
            path.endsWith(".m3u8") || path.endsWith(".mov") || path.endsWith(".mkv")
    }

    private fun findMetaContent(html: String, attrName: String, attrValue: String): String? {
        val p1 = Pattern.compile(
            """<meta[^>]*\b$attrName\s*=\s*["']${Pattern.quote(attrValue)}["'][^>]*\bcontent\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        p1.matcher(html).let { if (it.find()) return it.group(1) }

        val p2 = Pattern.compile(
            """<meta[^>]*\bcontent\s*=\s*["']([^"']+)["'][^>]*\b$attrName\s*=\s*["']${Pattern.quote(attrValue)}["']""",
            Pattern.CASE_INSENSITIVE
        )
        p2.matcher(html).let { if (it.find()) return it.group(1) }
        return null
    }

    private fun findTagContent(html: String, tag: String): String? {
        val p = Pattern.compile(
            """<${Pattern.quote(tag)}[^>]*>(.*?)</${Pattern.quote(tag)}>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val m = p.matcher(html)
        return if (m.find()) m.group(1)?.replace(HTML_TAG_REGEX, "")?.trim() else null
    }

    private fun findFirstImageInHtml(html: String): String? {
        val m = IMG_SRC_PATTERN.matcher(html)
        return if (m.find()) m.group(1)?.let { decodeHtmlEntities(it) } else null
    }

    private fun findMediaThumbnail(xml: String): String? {
        val m = MEDIA_THUMB_PATTERN.matcher(xml)
        return if (m.find()) m.group(1)?.let { decodeHtmlEntities(it) } else null
    }

    private fun findFavicon(html: String, baseUrl: String): String? {
        val p = Pattern.compile(
            """<link[^>]*\brel\s*=\s*["'](?:shortcut )?icon["'][^>]*\bhref\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        val m = p.matcher(html)
        return if (m.find()) m.group(1)?.let { resolveUrl(baseUrl, it) } else null
    }

    private fun extractArticleBodyFromJsonLd(html: String): String? {
        val matcher = JSON_LD_PATTERN.matcher(html)
        var bestBody: String? = null
        while (matcher.find()) {
            val rawJson = matcher.group(1)?.trim() ?: continue
            val candidate = findArticleBodyInJsonString(rawJson)
            if (!candidate.isNullOrBlank() && candidate.length > (bestBody?.length ?: 0)) {
                bestBody = candidate
            }
        }
        return bestBody?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
    }

    private fun findArticleBodyInJsonString(rawJson: String): String? {
        return runCatching {
            val trimmed = rawJson.trimStart()
            var best: String? = null
            fun inspect(node: Any?) {
                when (node) {
                    is org.json.JSONObject -> {
                        val body = node.optString("articleBody", "").trim()
                        if (body.length > (best?.length ?: 0)) {
                            best = body
                        }
                        val graph = node.optJSONArray("@graph")
                        if (graph != null) inspect(graph)
                    }
                    is org.json.JSONArray -> {
                        for (i in 0 until node.length()) {
                            inspect(node.opt(i))
                        }
                    }
                }
            }
            if (trimmed.startsWith("{")) {
                inspect(org.json.JSONObject(trimmed))
            } else if (trimmed.startsWith("[")) {
                inspect(org.json.JSONArray(trimmed))
            }
            best
        }.getOrNull()
    }

    private fun formatJsonLdParagraphs(rawBody: String): List<String> {
        val normalized = rawBody
            .replace(Regex("(?i)</p>|<br\\s*/?>"), "\n\n")
            .replace(HTML_TAG_REGEX, " ")
            .replace(Regex("\\r\\n"), "\n")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
        val lines = normalized.split(Regex("\\n{2,}|\\n"))
            .map { it.trim() }
            .filter { it.length >= 25 && !isBoilerplateParagraph(it) }
        if (lines.size >= 2) return lines

        // If JSON-LD articleBody is one big block, split nicely every ~3 sentences for pleasant reading
        val sentences = normalized.split(Regex("(?<=[.!?])\\s+(?=[A-Z\"'])"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (sentences.size <= 3) return listOf(normalized)
        return sentences.chunked(3).map { it.joinToString(" ") }
    }

    private fun extractArticleContainerHtml(html: String): String? {
        val stripped = html
            .replace(SCRIPT_STYLE_PATTERN.toRegex(), " ")
            .replace(NOSCRIPT_NAV_PATTERN.toRegex(), " ")

        val candidates = listOf(
            Regex("""<(?:div|section)[^>]*\bid\s*=\s*["'](?:ins_storybody|storybody|story-body|article-body|main-content|content-body)["'][^>]*>(.*?)</(?:div|section)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            Regex("""<(?:div|section|article)[^>]*\bitemprop\s*=\s*["']articleBody["'][^>]*>(.*?)</(?:div|section|article)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            Regex("""<(?:div|section)[^>]*\bclass\s*=\s*["'][^"']*(?:story_details|story-body|story__content|article-body|article-content|article_content|entry-content|post-content|Art-exp_wr|sp-cn|full-article)[^"']*["'][^>]*>(.*?)(?:<div[^>]*\bclass\s*=\s*["'][^"']*(?:taboola|related|comments|share|footer|ad-container))""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        )
        for (regex in candidates) {
            val match = regex.find(stripped)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank() && match.length >= 250) {
                return match
            }
        }
        // Fallback: largest <article> block if it looks like a full article (contains >= 2 <p> tags)
        val matcher = HTML_ARTICLE_PATTERN.matcher(stripped)
        var best: String? = null
        while (matcher.find()) {
            val block = matcher.group(1).orEmpty()
            if (block.length > (best?.length ?: 0) && block.contains("<p", ignoreCase = true)) {
                best = block
            }
        }
        return best?.takeIf { it.length >= 250 }
    }

    private fun isBoilerplateParagraph(text: String): Boolean {
        val lower = text.lowercase()
        return lower.startsWith("read also:") ||
            lower.startsWith("also read:") ||
            lower.startsWith("advertisement") ||
            lower.startsWith("follow us on") ||
            lower.startsWith("download the ") ||
            lower.startsWith("subscribe to ") ||
            lower.contains("all rights reserved") ||
            lower.contains("click here to download") ||
            lower.contains("get the latest news") ||
            lower.contains("track latest news") ||
            lower.contains("this story has not been edited by")
    }

    private fun extractReadableParagraphs(
        html: String,
        maxParagraphs: Int = 40,
        minLen: Int = 50
    ): List<String> {
        val stripped = html
            .replace(SCRIPT_STYLE_PATTERN.toRegex(), " ")
            .replace(NOSCRIPT_NAV_PATTERN.toRegex(), " ")

        val paragraphs = mutableListOf<String>()
        val matcher = PARAGRAPH_PATTERN.matcher(stripped)
        while (matcher.find() && paragraphs.size < maxParagraphs) {
            val raw = matcher.group(1) ?: continue
            val clean = decodeHtmlEntities(raw.replace(HTML_TAG_REGEX, " "))
                .replace(Regex("\\s+"), " ")
                .trim()
            if (clean.length >= minLen && !isBoilerplateParagraph(clean) && !paragraphs.contains(clean)) {
                paragraphs.add(clean)
            }
        }
        return paragraphs
    }

    private fun resolveUrl(baseUrl: String, relative: String): String {
        val clean = decodeHtmlEntities(relative.trim())
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        if (clean.startsWith("//")) return "https:$clean"
        return runCatching { URI(baseUrl).resolve(clean).toString() }.getOrDefault(clean)
    }

    private fun decodeCdataAndEntities(input: String): String {
        val noCdata = input
            .removePrefix("<![CDATA[")
            .removeSuffix("]]>")
            .replace("<![CDATA[", "")
            .replace("]]>", "")
        return decodeHtmlEntities(noCdata)
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#8217;", "'")
            .replace("&#8216;", "'")
            .replace("&#8220;", "\"")
            .replace("&#8221;", "\"")
            .replace("&#8211;", "–")
            .replace("&#8212;", "—")
            .replace("&#8230;", "…")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&#x27;", "'")
            .replace("&#x2F;", "/")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
    }

    companion object {
        const val BROWSER_FALLBACK_SIGNAL = "BROWSER_FALLBACK"

        private val BLOCKED_HTTP_CODES = setOf(401, 403, 406, 429, 503)

        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"

        /**
         * Parses { fullText, excerpt, images, videos } returned by the attached WebView
         * full-article JS extractor. Returns null if the body is too short or invalid.
         */
        fun parseFullArticleJson(jsonStr: String, pageUrl: String): FullArticleContent? {
            return runCatching {
                val obj = org.json.JSONObject(jsonStr)
                if (obj.optBoolean("isChallenge", false)) return null
                val rawFullText = staticDecodeEntities(obj.optString("fullText").trim())
                    .replace(Regex("\\n{3,}"), "\n\n")
                    .take(25_000)
                if (rawFullText.length < 140) return null
                val rawExcerpt = staticDecodeEntities(obj.optString("excerpt").trim())
                    .ifBlank { rawFullText.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }
                    .take(280)

                val rawImages = mutableListOf<String>()
                val imagesArr = obj.optJSONArray("images")
                if (imagesArr != null) {
                    for (i in 0 until imagesArr.length()) {
                        val candidate = imagesArr.optString(i).trim()
                        if (candidate.startsWith("http", true)) {
                            val resolved = staticResolveUrl(pageUrl, candidate)
                            if (resolved.startsWith("http", true) && !isJunkImageUrl(resolved)) {
                                rawImages.add(resolved)
                            }
                        }
                    }
                }
                val cleanImages = deduplicateImages(rawImages).take(12)

                val videos = mutableListOf<ArticleVideoItem>()
                val videosArr = obj.optJSONArray("videos")
                if (videosArr != null) {
                    for (i in 0 until videosArr.length()) {
                        val candidate = videosArr.optString(i).trim()
                        if (candidate.isNotBlank()) {
                            val resolved = staticResolveUrl(pageUrl, candidate)
                            normalizeVideoCandidate(resolved)?.let { videos.add(it) }
                        }
                    }
                }
                val cleanVideos = videos.distinctBy { it.url }.take(8)

                FullArticleContent(
                    fullText = rawFullText,
                    excerpt = rawExcerpt,
                    imageUrls = cleanImages,
                    videos = cleanVideos
                )
            }.getOrNull()
        }

        private val SCRIPT_STYLE_PATTERN = Pattern.compile(
            """<(script|style|svg)[^>]*>.*?</\1>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val NOSCRIPT_NAV_PATTERN = Pattern.compile(
            """<(noscript|header|footer|nav|aside)[^>]*>.*?</\1>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val PARAGRAPH_PATTERN = Pattern.compile(
            """<p[^>]*>(.*?)</p>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val RSS_ITEM_PATTERN = Pattern.compile(
            """<(?:item|entry)[^>]*>(.*?)</(?:item|entry)>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val VIDEO_SRC_PATTERN = Pattern.compile(
            """<(?:video|source)[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val IFRAME_SRC_PATTERN = Pattern.compile(
            """<iframe[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val IMG_SRC_PATTERN = Pattern.compile(
            """<img[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val MEDIA_THUMB_PATTERN = Pattern.compile(
            """<(?:media:thumbnail|media:content|enclosure)[^>]*\burl\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val HTML_ARTICLE_PATTERN = Pattern.compile(
            """<article[^>]*>(.*?)</article>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        private val HTML_LINK_PATTERN = Pattern.compile(
            """<a[^>]*\bhref\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val JSON_LD_PATTERN = Pattern.compile(
            """<script[^>]*\btype\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )

        /**
         * Parses WordPress REST JSON (/wp-json/wp/v2/posts) returned either by OkHttp
         * or directly from the verified in-app Live Page WebView session.
         */
        fun parseWordPressJson(body: String, baseUrl: String): List<com.example.data.repository.NewArticlePayload> {
            return try {
                val trimmed = body.trimStart()
                if (!trimmed.startsWith("[")) return emptyList()
                val arr = org.json.JSONArray(trimmed)
                val out = mutableListOf<com.example.data.repository.NewArticlePayload>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val link = obj.optString("link").trim().ifBlank { continue }
                    val title = obj.optJSONObject("title")?.optString("rendered")
                        ?.let { staticDecodeEntities(it.replace(HTML_TAG_REGEX, "").trim()) }.orEmpty()
                    if (title.isBlank()) continue

                    val rawExcerpt = obj.optJSONObject("excerpt")?.optString("rendered").orEmpty()
                    val excerpt = staticDecodeEntities(
                        rawExcerpt.replace(HTML_TAG_REGEX, " ").replace(Regex("\\s+"), " ").trim()
                    ).take(300)

                    val rawContent = obj.optJSONObject("content")?.optString("rendered").orEmpty()
                    val cleanContent = staticDecodeEntities(
                        rawContent
                            .replace(Regex("(?i)</p>|<br\\s*/?>"), "\n\n")
                            .replace(HTML_TAG_REGEX, " ")
                            .replace(Regex("[ \\t]+"), " ")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()
                    ).take(4500)

                    val featuredMedia = obj.optJSONObject("_embedded")
                        ?.optJSONArray("wp:featuredmedia")
                        ?.optJSONObject(0)
                    val featuredUrl = featuredMedia?.optString("source_url")?.takeIf { it.isNotBlank() }
                    val allImages = extractAllImagesFromHtml(rawContent, baseUrl, featuredUrl)
                    val allVideos = extractAllVideosFromHtml(rawContent, baseUrl, link)
                    val firstVideo = allVideos.firstOrNull()
                    val coverUrl = allImages.firstOrNull() ?: firstVideo?.thumbnailUrl
                    val pubMillis = staticParseIsoDate(obj.optString("date_gmt").ifBlank { obj.optString("date") })
                        ?: (System.currentTimeMillis() - i * 3_600_000L)

                    out.add(
                        com.example.data.repository.NewArticlePayload(
                            url = link,
                            title = title.take(200),
                            excerpt = excerpt.ifBlank { cleanContent.take(260) },
                            fullText = cleanContent.ifBlank { excerpt },
                            coverImageUrl = coverUrl,
                            videoUrl = firstVideo?.url,
                            videoType = firstVideo?.type ?: VideoType.NONE,
                            publishedAtMillis = pubMillis,
                            imageUrls = allImages,
                            videos = allVideos
                        )
                    )
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        /**
         * Parses article card JSON extracted directly from a live verified WebView DOM.
         */
        fun parseLiveDomArticlesJson(jsonArrayStr: String, domain: String): List<com.example.data.repository.NewArticlePayload> {
            return try {
                val arr = org.json.JSONArray(jsonArrayStr)
                val out = mutableListOf<com.example.data.repository.NewArticlePayload>()
                val seen = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val url = obj.optString("url").trim().takeIf { it.startsWith("http", true) && seen.add(it) } ?: continue
                    val title = staticDecodeEntities(obj.optString("title").trim()).take(200)
                    val titleWords = title.split(Regex("\\s+")).filter { it.isNotBlank() }
                    if (title.length < 12 || titleWords.size < 2) continue
                    val excerpt = staticDecodeEntities(obj.optString("excerpt").trim()).take(300)

                    val imagesList = mutableListOf<String>()
                    val primaryImage = obj.optString("image").trim().takeIf { it.startsWith("http", true) && !isJunkImageUrl(it) }
                    if (primaryImage != null) imagesList.add(primaryImage)
                    val imagesArr = obj.optJSONArray("images")
                    if (imagesArr != null) {
                        for (j in 0 until imagesArr.length()) {
                            val candidate = imagesArr.optString(j).trim()
                            if (candidate.startsWith("http", true) && !isJunkImageUrl(candidate)) {
                                imagesList.add(candidate)
                            }
                        }
                    }
                    val dedupedImages = deduplicateImages(imagesList).take(12)

                    val videosList = mutableListOf<ArticleVideoItem>()
                    val rawVideos = mutableListOf<String>()
                    obj.optString("video").trim().takeIf { it.startsWith("http", true) }?.let { rawVideos.add(it) }
                    val videosArr = obj.optJSONArray("videos")
                    if (videosArr != null) {
                        for (j in 0 until videosArr.length()) {
                            val candidate = videosArr.optString(j).trim()
                            if (candidate.startsWith("http", true)) rawVideos.add(candidate)
                        }
                    }
                    for (rv in rawVideos) {
                        normalizeVideoCandidate(rv)?.let { videosList.add(it) }
                    }
                    val dedupedVideos = videosList.distinctBy { it.url }.take(8)
                    val firstVideo = dedupedVideos.firstOrNull()

                    out.add(
                        com.example.data.repository.NewArticlePayload(
                            url = url,
                            title = title,
                            excerpt = excerpt.ifBlank { "From $domain" },
                            fullText = excerpt.ifBlank { "Open Live Page inside Folio to read the full article from $domain." },
                            coverImageUrl = dedupedImages.firstOrNull() ?: firstVideo?.thumbnailUrl,
                            videoUrl = firstVideo?.url,
                            videoType = firstVideo?.type ?: VideoType.NONE,
                            publishedAtMillis = System.currentTimeMillis() - i * 3_600_000L,
                            imageUrls = dedupedImages,
                            videos = dedupedVideos
                        )
                    )
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        private val IMG_TAG_PATTERN = Pattern.compile("""<img\b[^>]*>""", Pattern.CASE_INSENSITIVE)
        private val ATTR_SRC_PATTERN = Pattern.compile(
            """\b(?:data-lazy-src|data-src|data-original|data-hi-res-src|src)\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val ATTR_SRCSET_PATTERN = Pattern.compile(
            """\b(?:data-lazy-srcset|data-srcset|srcset)\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val IFRAME_ANY_SRC_PATTERN = Pattern.compile(
            """<iframe[^>]*\b(?:data-src|data-lazy-src|src)\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val DIRECT_MEDIA_ATTR_PATTERN = Pattern.compile(
            """<(?:video|source)[^>]*\b(?:data-src|src)\s*=\s*["']([^"']+)["']""",
            Pattern.CASE_INSENSITIVE
        )
        private val ANY_YOUTUBE_URL_REGEX = Regex(
            """(?:https?:)?//(?:www\.|m\.)?(?:youtube(?:-nocookie)?\.com/(?:watch\?[^"'<>\s]*v=|embed/|shorts/)|youtu\.be/)([a-zA-Z0-9_-]{11})""",
            RegexOption.IGNORE_CASE
        )
        private val ANY_VIMEO_URL_REGEX = Regex(
            """(?:https?:)?//(?:player\.)?vimeo\.com/(?:video/)?(\d{6,12})""",
            RegexOption.IGNORE_CASE
        )
        private val WP_SIZE_SUFFIX_REGEX = Regex("""-\d{2,4}x\d{2,4}(?=\.(?:jpe?g|png|webp|gif)(?:\?|$))""", RegexOption.IGNORE_CASE)

        fun extractAllImagesFromHtml(html: String, baseUrl: String, primaryImage: String? = null): List<String> {
            val rawCandidates = mutableListOf<String>()
            if (!primaryImage.isNullOrBlank()) {
                val resolved = staticResolveUrl(baseUrl, primaryImage)
                if (resolved.startsWith("http", true) && !isJunkImageUrl(resolved)) {
                    rawCandidates.add(resolved)
                }
            }
            val imgMatcher = IMG_TAG_PATTERN.matcher(html)
            while (imgMatcher.find() && rawCandidates.size < 36) {
                val tag = imgMatcher.group().orEmpty()
                val lowerTag = tag.lowercase()
                // Skip tiny tracking/icon images explicitly declared as 1x1 or 24x24
                if (Regex("""\bwidth\s*=\s*["'](?:[0-9]|[1-4][0-9])["']""").containsMatchIn(lowerTag) &&
                    Regex("""\bheight\s*=\s*["'](?:[0-9]|[1-4][0-9])["']""").containsMatchIn(lowerTag)
                ) {
                    continue
                }
                // Prefer highest-resolution srcset entry first if available
                var picked: String? = null
                val srcsetMatcher = ATTR_SRCSET_PATTERN.matcher(tag)
                if (srcsetMatcher.find()) {
                    picked = pickLargestFromSrcset(srcsetMatcher.group(1).orEmpty())
                }
                if (picked.isNullOrBlank()) {
                    val srcMatcher = ATTR_SRC_PATTERN.matcher(tag)
                    while (srcMatcher.find()) {
                        val candidate = srcMatcher.group(1)?.let { staticDecodeEntities(it) }.orEmpty()
                        if (candidate.isNotBlank() && !candidate.startsWith("data:", true)) {
                            picked = candidate
                            break
                        }
                    }
                }
                if (!picked.isNullOrBlank()) {
                    val resolved = staticResolveUrl(baseUrl, picked)
                    if (resolved.startsWith("http", true) && !isJunkImageUrl(resolved)) {
                        rawCandidates.add(resolved)
                    }
                }
            }
            return deduplicateImages(rawCandidates).take(12)
        }

        fun extractAllVideosFromHtml(html: String, baseUrl: String, pageUrl: String = baseUrl): List<ArticleVideoItem> {
            val found = mutableListOf<ArticleVideoItem>()
            // 1. Check the article URL itself (e.g. direct YouTube/Vimeo/MP4 article)
            normalizeVideoCandidate(pageUrl)?.let { found.add(it) }

            // 2. Check all <iframe> src / data-src / data-lazy-src
            val iframeMatcher = IFRAME_ANY_SRC_PATTERN.matcher(html)
            while (iframeMatcher.find()) {
                val raw = iframeMatcher.group(1)?.let { staticDecodeEntities(it) } ?: continue
                val resolved = staticResolveUrl(baseUrl, raw)
                normalizeVideoCandidate(resolved)?.let { found.add(it) }
            }

            // 3. Check all <video> and <source> src attributes
            val videoMatcher = DIRECT_MEDIA_ATTR_PATTERN.matcher(html)
            while (videoMatcher.find()) {
                val raw = videoMatcher.group(1)?.let { staticDecodeEntities(it) } ?: continue
                val resolved = staticResolveUrl(baseUrl, raw)
                normalizeVideoCandidate(resolved)?.let { found.add(it) }
            }

            // 4. Scan raw HTML for WordPress embed blocks, plain watch?v=, youtu.be/, shorts/, and vimeo.com links
            val decodedHtml = staticDecodeEntities(html)
            ANY_YOUTUBE_URL_REGEX.findAll(decodedHtml).forEach { match ->
                val id = match.groupValues.getOrNull(1).orEmpty()
                if (id.length == 11) {
                    found.add(
                        ArticleVideoItem(
                            url = "https://www.youtube.com/embed/$id?playsinline=1&rel=0",
                            type = VideoType.EMBED_WEB,
                            thumbnailUrl = "https://img.youtube.com/vi/$id/hqdefault.jpg"
                        )
                    )
                }
            }
            ANY_VIMEO_URL_REGEX.findAll(decodedHtml).forEach { match ->
                val id = match.groupValues.getOrNull(1).orEmpty()
                if (id.isNotBlank()) {
                    found.add(
                        ArticleVideoItem(
                            url = "https://player.vimeo.com/video/$id",
                            type = VideoType.EMBED_WEB,
                            thumbnailUrl = null
                        )
                    )
                }
            }

            return found.distinctBy { it.url }.take(8)
        }

        private fun normalizeVideoCandidate(url: String): ArticleVideoItem? {
            val clean = url.trim()
            if (clean.isBlank()) return null
            val lowerPath = clean.substringBefore('?').substringBefore('#').lowercase()
            if (lowerPath.endsWith(".mp4") || lowerPath.endsWith(".webm") ||
                lowerPath.endsWith(".m3u8") || lowerPath.endsWith(".mov") || lowerPath.endsWith(".mkv")
            ) {
                return ArticleVideoItem(url = clean, type = VideoType.DIRECT_MEDIA, thumbnailUrl = null)
            }
            val ytPatterns = listOf(
                Regex("""[?&]v=([a-zA-Z0-9_-]{11})"""),
                Regex("""youtu\.be/([a-zA-Z0-9_-]{11})"""),
                Regex("""youtube(?:-nocookie)?\.com/embed/([a-zA-Z0-9_-]{11})"""),
                Regex("""youtube\.com/shorts/([a-zA-Z0-9_-]{11})""")
            )
            for (regex in ytPatterns) {
                regex.find(clean)?.groupValues?.getOrNull(1)?.let { id ->
                    return ArticleVideoItem(
                        url = "https://www.youtube.com/embed/$id?playsinline=1&rel=0",
                        type = VideoType.EMBED_WEB,
                        thumbnailUrl = "https://img.youtube.com/vi/$id/hqdefault.jpg"
                    )
                }
            }
            Regex("""vimeo\.com/(?:video/)?(\d{6,12})""").find(clean)?.groupValues?.getOrNull(1)?.let { id ->
                return ArticleVideoItem(
                    url = "https://player.vimeo.com/video/$id",
                    type = VideoType.EMBED_WEB,
                    thumbnailUrl = null
                )
            }
            return null
        }

        private fun pickLargestFromSrcset(srcset: String): String? {
            var bestUrl: String? = null
            var bestWidth = -1
            for (entry in srcset.split(',')) {
                val parts = entry.trim().split(Regex("\\s+"))
                val candidate = parts.firstOrNull()?.takeIf { it.isNotBlank() && !it.startsWith("data:", true) } ?: continue
                val width = parts.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: 0
                if (width >= bestWidth) {
                    bestWidth = width
                    bestUrl = candidate
                }
            }
            return bestUrl
        }

        private fun isJunkImageUrl(url: String): Boolean {
            val lower = url.lowercase()
            if (lower.startsWith("data:")) return true
            if (lower.substringBefore('?').endsWith(".svg")) return true
            val badTokens = listOf(
                "gravatar.com", "/emoji/", "twemoji", "spinner", "loading.", "placeholder",
                "1x1", "spacer.", "pixel.", "blank.gif", "clear.gif", "avatar-", "/avatars/",
                "wp-includes/images/smilies", "feedburner", "doubleclick", "facebook.com/tr"
            )
            return badTokens.any { lower.contains(it) }
        }

        private fun deduplicateImages(urls: List<String>): List<String> {
            val seenKeys = mutableSetOf<String>()
            val result = mutableListOf<String>()
            for (u in urls) {
                val canonical = u.substringBefore('?').replace(WP_SIZE_SUFFIX_REGEX, "").lowercase()
                if (seenKeys.add(canonical)) {
                    result.add(u)
                }
            }
            return result
        }

        private fun staticDecodeEntities(input: String): String = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#8217;", "'")
            .replace("&#8216;", "'")
            .replace("&#8220;", "\"")
            .replace("&#8221;", "\"")
            .replace("&#8211;", "–")
            .replace("&#8212;", "—")
            .replace("&#8230;", "…")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&#x27;", "'")
            .replace("&#x2F;", "/")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")

        private fun staticResolveUrl(baseUrl: String, relative: String): String {
            val clean = staticDecodeEntities(relative.trim())
            if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
            if (clean.startsWith("//")) return "https:$clean"
            return runCatching { URI(baseUrl).resolve(clean).toString() }.getOrDefault(clean)
        }

        private fun staticParseIsoDate(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            val formats = listOf("yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss.SSSX")
            for (fmt in formats) {
                runCatching {
                    val sdf = java.text.SimpleDateFormat(fmt, java.util.Locale.US)
                    sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                    return sdf.parse(raw.trim().take(24))?.time
                }
            }
            return null
        }

        private fun staticDetectEmbedVideo(html: String): Pair<String?, VideoType> {
            val ytRegex = Regex("""youtube(?:-nocookie)?\.com/embed/([a-zA-Z0-9_-]{11})""")
            ytRegex.find(html)?.groupValues?.getOrNull(1)?.let { id ->
                return "https://www.youtube.com/embed/$id?playsinline=1&rel=0" to VideoType.EMBED_WEB
            }
            val vimeoRegex = Regex("""vimeo\.com/(?:video/)?(\d{6,12})""")
            vimeoRegex.find(html)?.groupValues?.getOrNull(1)?.let { id ->
                return "https://player.vimeo.com/video/$id" to VideoType.EMBED_WEB
            }
            return null to VideoType.NONE
        }
    }
}
