package com.example.engine.search

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SearchResultItem(
    val title: String,
    val description: String,
    val source: String,
    val url: String,
    val publishedAt: String = ""
)

data class SearchResponse(
    val query: String,
    val summary: String,
    val results: List<SearchResultItem>,
    val engineUsed: String,
    val isSuccess: Boolean,
    val errorMessage: String? = null
)

/**
 * Live HTTPS Internet Search Engine for NEXOR.
 *
 * - Executes live HTTPS queries against public endpoints without requiring embedded private API keys.
 * - Supports News & Current Events (Google News RSS), YouTube Video Search, DuckDuckGo Instant Answer & Web, and Wikipedia.
 * - Never fabricates search results; returns explicit, honest failure states when offline or empty.
 */
class InternetSearchEngine(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val googleNewsBaseUrl: String = "https://news.google.com/rss/search",
    private val duckDuckGoApiBaseUrl: String = "https://api.duckduckgo.com/",
    private val duckDuckGoHtmlBaseUrl: String = "https://html.duckduckgo.com/html/",
    private val wikipediaBaseUrl: String = "https://en.wikipedia.org/w/api.php",
    private val youtubeSearchBaseUrl: String = "https://www.youtube.com/results"
) {
    private val tag = "InternetSearchEngine"
    private val userAgent = "Mozilla/5.0 (Linux; Android 15; OPPO CPH2667) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    companion object {
        fun serializeResults(results: List<SearchResultItem>): String {
            val arr = JSONArray()
            results.forEach { item ->
                arr.put(JSONObject().apply {
                    put("title", item.title)
                    put("description", item.description)
                    put("source", item.source)
                    put("url", item.url)
                    put("publishedAt", item.publishedAt)
                })
            }
            return arr.toString()
        }

        fun deserializeResults(json: String?): List<SearchResultItem> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title", "").trim()
                        val url = obj.optString("url", "").trim()
                        if (title.isNotBlank() && url.isNotBlank()) {
                            add(
                                SearchResultItem(
                                    title = title,
                                    description = obj.optString("description", ""),
                                    source = obj.optString("source", "Web"),
                                    url = url,
                                    publishedAt = obj.optString("publishedAt", "")
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun stripHtmlTags(raw: String): String {
            return raw
                .replace(Regex("<[^>]*>"), " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }

    suspend fun search(rawQuery: String): SearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = rawQuery.trim()
        if (cleanQuery.isBlank()) {
            return@withContext SearchResponse(
                query = rawQuery,
                summary = "Please provide a search topic.",
                results = emptyList(),
                engineUsed = "NONE",
                isSuccess = false,
                errorMessage = "Empty search query"
            )
        }

        val lower = cleanQuery.lowercase(Locale.ROOT)
        val isYouTubeQuery = lower.contains("youtube")
        val isNewsQuery = lower.contains("news") || lower.contains("today") ||
            lower.contains("happened") || lower.contains("latest") ||
            lower.contains("khabar") || lower.contains("khobor") ||
            lower.contains("india") || lower.contains("bangla news") ||
            lower.contains("bengali news") ||
            lower.contains("sports") || lower.contains("cricket") || lower.contains("score") ||
            cleanQuery.contains("खबर") || cleanQuery.contains("समाचार") ||
            cleanQuery.contains("খবর") || cleanQuery.contains("সংবাদ")

        val isWeatherQuery = lower.contains("weather") || lower.contains("temperature") ||
            lower.contains("forecast") || lower.contains("mausam") || lower.contains("abohawa") ||
            cleanQuery.contains("আবহাওয়া") || cleanQuery.contains("मौसम")

        val normalizedQuery = cleanQuery
            .replace(Regex("^(?:search\\s+youtube\\s+for|youtube\\s+search|search\\s+the\\s+web\\s+for|search\\s+for|search|find\\s+the|find|google|look\\s+up|what's\\s+the|whats\\s+the)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:on|in)\\s+youtube$", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { cleanQuery }

        try {
            if (isYouTubeQuery) {
                val ytResults = searchYouTube(normalizedQuery)
                if (ytResults.isNotEmpty()) {
                    val top = ytResults.first()
                    return@withContext SearchResponse(
                        query = normalizedQuery,
                        summary = "Live YouTube search found ${ytResults.size} results for \"$normalizedQuery\". Top video: \"${top.title}\" by ${top.source}.",
                        results = ytResults,
                        engineUsed = "YouTube Live Search",
                        isSuccess = true
                    )
                }
            }

            if (isNewsQuery) {
                val newsResults = searchGoogleNewsRss(normalizedQuery)
                if (newsResults.isNotEmpty()) {
                    val top = newsResults.first()
                    val pubNote = if (top.publishedAt.isNotBlank()) " (${top.publishedAt})" else ""
                    val second = newsResults.getOrNull(1)
                    val secondText = if (second != null) " Also from ${second.source}: ${second.title}." else ""
                    return@withContext SearchResponse(
                        query = normalizedQuery,
                        summary = "Live news update for \"$normalizedQuery\": ${top.title} — ${top.source}$pubNote.$secondText",
                        results = newsResults,
                        engineUsed = "Google News RSS",
                        isSuccess = true
                    )
                }
            }

            if (isWeatherQuery) {
                val weatherInstant = searchDuckDuckGoInstant(normalizedQuery)
                val weatherWeb = if (weatherInstant.isEmpty()) searchDuckDuckGoHtml(normalizedQuery) else emptyList()
                val weatherNews = if (weatherInstant.isEmpty() && weatherWeb.isEmpty()) searchGoogleNewsRss(normalizedQuery) else emptyList()
                val combined = (weatherInstant + weatherWeb + weatherNews).distinctBy { it.url.trim().lowercase(Locale.ROOT) }.take(5)
                if (combined.isNotEmpty()) {
                    val top = combined.first()
                    val snippet = if (top.description.isNotBlank()) " — ${top.description.take(150)}" else ""
                    return@withContext SearchResponse(
                        query = normalizedQuery,
                        summary = "Live weather search from ${top.source}: ${top.title}$snippet",
                        results = combined,
                        engineUsed = "Live Weather Search",
                        isSuccess = true
                    )
                }
            }

            // General search: combine DuckDuckGo Instant Answer, DuckDuckGo Web, Wikipedia, and Google News RSS if sparse
            val collected = mutableListOf<SearchResultItem>()
            var engineName = "Live Web Search"

            val ddgInstant = searchDuckDuckGoInstant(normalizedQuery)
            if (ddgInstant.isNotEmpty()) {
                collected.addAll(ddgInstant)
                engineName = "DuckDuckGo"
            }

            val ddgWeb = searchDuckDuckGoHtml(normalizedQuery)
            if (ddgWeb.isNotEmpty()) {
                collected.addAll(ddgWeb)
                engineName = "DuckDuckGo Web"
            }

            if (collected.size < 3) {
                val wiki = searchWikipedia(normalizedQuery)
                if (wiki.isNotEmpty()) {
                    collected.addAll(wiki)
                    if (collected.size == wiki.size) engineName = "Wikipedia"
                }
            }

            if (collected.size < 3) {
                val newsFallback = searchGoogleNewsRss(normalizedQuery)
                if (newsFallback.isNotEmpty()) {
                    collected.addAll(newsFallback)
                    if (collected.size == newsFallback.size) engineName = "Google News RSS"
                }
            }

            val deduplicated = collected
                .distinctBy { it.url.trim().lowercase(Locale.ROOT) }
                .take(6)

            if (deduplicated.isEmpty()) {
                return@withContext SearchResponse(
                    query = normalizedQuery,
                    summary = "I searched the live web for \"$normalizedQuery\" but found no matching results. Try rephrasing with more specific keywords.",
                    results = emptyList(),
                    engineUsed = engineName,
                    isSuccess = false,
                    errorMessage = "No search results returned."
                )
            }

            val top = deduplicated.first()
            val leadSnippet = if (top.description.isNotBlank()) " — ${top.description.take(140)}" else ""
            return@withContext SearchResponse(
                query = normalizedQuery,
                summary = "Found ${deduplicated.size} live results for \"$normalizedQuery\". Top match from ${top.source}: ${top.title}$leadSnippet",
                results = deduplicated,
                engineUsed = engineName,
                isSuccess = true
            )
        } catch (e: Exception) {
            Log.w(tag, "Live internet search failed: ${e.javaClass.simpleName}: ${e.message}")
            return@withContext SearchResponse(
                query = normalizedQuery,
                summary = "Live internet search could not complete right now (${e.localizedMessage ?: "network unavailable"}). Check Wi-Fi or mobile data and try again.",
                results = emptyList(),
                engineUsed = "OFFLINE_OR_ERROR",
                isSuccess = false,
                errorMessage = e.localizedMessage ?: "Network error"
            )
        }
    }

    internal fun searchGoogleNewsRss(query: String): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val lower = query.lowercase(Locale.ROOT)
        val hasBengali = query.any { it in '\u0980'..'\u09FF' } ||
            lower.contains("bengali") || lower.contains("bangla") || lower.contains("khobor")
        val hasHindi = query.any { it in '\u0900'..'\u097F' } ||
            lower.contains("hindi") || lower.contains("khabar")
        val (hl, ceid) = when {
            hasBengali -> "bn" to "IN:bn"
            hasHindi -> "hi" to "IN:hi"
            else -> "en-IN" to "IN:en"
        }
        val url = "$googleNewsBaseUrl?q=$encoded&hl=$hl&gl=IN&ceid=$ceid"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .get()
            .build()

        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("News feed HTTP ${res.code}")
            val xml = res.body?.string().orEmpty()
            return parseGoogleNewsRssXml(xml)
        }
    }

    internal fun parseGoogleNewsRssXml(xml: String): List<SearchResultItem> {
        if (xml.isBlank()) return emptyList()
        val results = mutableListOf<SearchResultItem>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var insideItem = false
        var currentTag = ""
        var title = ""
        var link = ""
        var description = ""
        var source = ""
        var pubDate = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name ?: ""
                    if (currentTag == "item") {
                        insideItem = true
                        title = ""
                        link = ""
                        description = ""
                        source = ""
                        pubDate = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text ?: ""
                        when (currentTag) {
                            "title" -> title += text
                            "link" -> link += text
                            "description" -> description += text
                            "source" -> source += text
                            "pubDate" -> pubDate += text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item" && insideItem) {
                        val cleanTitle = stripHtmlTags(title)
                        val cleanLink = link.trim()
                        val cleanSource = stripHtmlTags(source).ifBlank {
                            cleanTitle.substringAfterLast(" - ", "News")
                        }
                        val cleanDesc = stripHtmlTags(description)
                            .ifBlank { cleanTitle }
                            .take(220)
                        if (cleanTitle.isNotBlank() && cleanLink.startsWith("http")) {
                            results.add(
                                SearchResultItem(
                                    title = cleanTitle.substringBeforeLast(" - $cleanSource").trim().ifBlank { cleanTitle },
                                    description = cleanDesc,
                                    source = cleanSource,
                                    url = cleanLink,
                                    publishedAt = pubDate.trim().take(22)
                                )
                            )
                        }
                        insideItem = false
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return results.take(6)
    }

    internal fun searchDuckDuckGoInstant(query: String): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$duckDuckGoApiBaseUrl?q=$encoded&format=json&no_html=1&skip_disambig=1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .get()
            .build()

        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            return parseDuckDuckGoInstantJson(body)
        }
    }

    internal fun parseDuckDuckGoInstantJson(jsonBody: String): List<SearchResultItem> {
        if (jsonBody.isBlank()) return emptyList()
        return try {
            val root = JSONObject(jsonBody)
            val list = mutableListOf<SearchResultItem>()
            val abstractText = root.optString("AbstractText", "").trim()
            val abstractUrl = root.optString("AbstractURL", "").trim()
            val heading = root.optString("Heading", "").trim()
            val source = root.optString("AbstractSource", "DuckDuckGo").trim()

            if (abstractText.isNotBlank() && abstractUrl.startsWith("http")) {
                list.add(
                    SearchResultItem(
                        title = heading.ifBlank { source },
                        description = abstractText.take(240),
                        source = source.ifBlank { "Web" },
                        url = abstractUrl
                    )
                )
            }

            val related = root.optJSONArray("RelatedTopics")
            if (related != null) {
                for (i in 0 until related.length()) {
                    if (list.size >= 5) break
                    val obj = related.optJSONObject(i) ?: continue
                    val text = obj.optString("Text", "").trim()
                    val firstUrl = obj.optString("FirstURL", "").trim()
                    if (text.isNotBlank() && firstUrl.startsWith("http")) {
                        val splitTitle = text.substringBefore(" - ").take(90)
                        list.add(
                            SearchResultItem(
                                title = splitTitle,
                                description = text.take(220),
                                source = "DuckDuckGo",
                                url = firstUrl
                            )
                        )
                    }
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun searchDuckDuckGoHtml(query: String): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$duckDuckGoHtmlBaseUrl?q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .get()
            .build()

        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val html = res.body?.string().orEmpty()
            return parseDuckDuckGoHtml(html)
        }
    }

    internal fun parseDuckDuckGoHtml(html: String): List<SearchResultItem> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<SearchResultItem>()
        val linkRegex = Regex(
            "<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val snippetRegex = Regex(
            "<a[^>]*class=\"result__snippet\"[^>]*>(.*?)</a>|<div[^>]*class=\"result__snippet\"[^>]*>(.*?)</div>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )

        val linkMatches = linkRegex.findAll(html).toList()
        val snippetMatches = snippetRegex.findAll(html).toList()

        for (i in linkMatches.indices) {
            if (results.size >= 5) break
            var rawUrl = stripHtmlTags(linkMatches[i].groupValues[1])
            // Extract uddg redirect target if present
            if (rawUrl.contains("uddg=")) {
                val target = rawUrl.substringAfter("uddg=").substringBefore("&")
                rawUrl = try {
                    java.net.URLDecoder.decode(target, "UTF-8")
                } catch (_: Exception) {
                    rawUrl
                }
            }
            if (rawUrl.startsWith("//")) rawUrl = "https:$rawUrl"
            if (!rawUrl.startsWith("http")) continue

            val title = stripHtmlTags(linkMatches[i].groupValues[2])
            val snippetRaw = snippetMatches.getOrNull(i)?.let {
                it.groupValues[1].ifBlank { it.groupValues[2] }
            } ?: ""
            val snippet = stripHtmlTags(snippetRaw).take(220)
            val sourceHost = try {
                java.net.URI(rawUrl).host?.removePrefix("www.") ?: "Web"
            } catch (_: Exception) {
                "Web"
            }

            if (title.isNotBlank()) {
                results.add(
                    SearchResultItem(
                        title = title,
                        description = snippet.ifBlank { "Result from $sourceHost" },
                        source = sourceHost,
                        url = rawUrl
                    )
                )
            }
        }
        return results
    }

    internal fun searchWikipedia(query: String): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$wikipediaBaseUrl?action=query&list=search&srsearch=$encoded&format=json&utf8=1&srlimit=4"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "NEXOR-Android-Assistant/1.0")
            .get()
            .build()

        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            return parseWikipediaJson(body)
        }
    }

    internal fun parseWikipediaJson(jsonBody: String): List<SearchResultItem> {
        if (jsonBody.isBlank()) return emptyList()
        return try {
            val root = JSONObject(jsonBody)
            val searchArr = root.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
            buildList {
                for (i in 0 until searchArr.length()) {
                    val item = searchArr.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    val snippet = stripHtmlTags(item.optString("snippet", ""))
                    if (title.isNotBlank()) {
                        val pageSlug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                        add(
                            SearchResultItem(
                                title = title,
                                description = snippet.take(220),
                                source = "Wikipedia",
                                url = "https://en.wikipedia.org/wiki/$pageSlug"
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun searchYouTube(query: String): List<SearchResultItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$youtubeSearchBaseUrl?search_query=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()

        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val html = res.body?.string().orEmpty()
            return parseYouTubeSearchHtml(html)
        }
    }

    internal fun parseYouTubeSearchHtml(html: String): List<SearchResultItem> {
        if (html.isBlank()) return emptyList()
        val marker = "var ytInitialData = "
        val startIdx = html.indexOf(marker)
        if (startIdx == -1) return emptyList()

        val jsonStart = startIdx + marker.length
        val endIdx = html.indexOf(";</script>", jsonStart).takeIf { it > jsonStart } ?: return emptyList()
        val jsonText = html.substring(jsonStart, endIdx)

        return try {
            val root = JSONObject(jsonText)
            val results = mutableListOf<SearchResultItem>()
            extractVideoRenderers(root, results)
            results.distinctBy { it.url }.take(5)
        } catch (e: Exception) {
            Log.w(tag, "Failed parsing YouTube ytInitialData: ${e.message}")
            emptyList()
        }
    }

    private fun extractVideoRenderers(node: Any?, out: MutableList<SearchResultItem>) {
        if (out.size >= 8 || node == null) return
        when (node) {
            is JSONObject -> {
                if (node.has("videoRenderer")) {
                    val vr = node.optJSONObject("videoRenderer")
                    if (vr != null) {
                        val videoId = vr.optString("videoId", "").trim()
                        val title = extractRunsText(vr.optJSONObject("title"))
                        val channel = extractRunsText(vr.optJSONObject("ownerText"))
                            .ifBlank { extractRunsText(vr.optJSONObject("longBylineText")) }
                            .ifBlank { "YouTube" }
                        val lengthText = vr.optJSONObject("lengthText")?.optString("simpleText", "") ?: ""
                        val viewText = vr.optJSONObject("shortViewCountText")?.optString("simpleText", "")
                            ?: vr.optJSONObject("viewCountText")?.optString("simpleText", "") ?: ""
                        val desc = listOfNotNull(
                            channel.takeIf { it.isNotBlank() },
                            lengthText.takeIf { it.isNotBlank() },
                            viewText.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")

                        if (videoId.isNotBlank() && title.isNotBlank()) {
                            out.add(
                                SearchResultItem(
                                    title = title,
                                    description = desc.ifBlank { "YouTube video tutorial" },
                                    source = "YouTube • $channel",
                                    url = "https://www.youtube.com/watch?v=$videoId"
                                )
                            )
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    extractVideoRenderers(node.opt(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun extractRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText", "").trim()
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "") ?: "")
        }
        return sb.toString().trim()
    }
}
