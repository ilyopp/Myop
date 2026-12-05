package com.myop.app.data

import com.myop.app.R
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

sealed interface Query {
    data class Link(val url: String) : Query
    data class Search(val text: String) : Query
}

class LinkException(val res: Int) : Exception()

object LinkResolver {
    private const val AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    private const val LIMIT = 25
    private val FAILED = R.string.link_unreadable
    private val SHORT = setOf("spotify.link", "spoti.fi", "link.deezer.com", "deezer.page.link", "dzr.page.link", "amzn.to")
    private val STORES = listOf("tidal.com", "music.amazon.", "qobuz.com", "napster.com", "pandora.com")
    private val PREFIXES = listOf(
        "www.", "youtube.com/", "youtu.be/", "music.youtube.com/", "open.spotify.com/",
        "soundcloud.com/", "deezer.com/", "music.apple.com/",
    )

    private val doh = DnsOverHttps.Builder()
        .client(OkHttpClient())
        .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
        .bootstrapDnsHosts(InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1)), InetAddress.getByAddress(byteArrayOf(1, 0, 0, 1)))
        .build()

    private val dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val system = try {
                Dns.SYSTEM.lookup(hostname).filterNot { it.isAnyLocalAddress || it.isLoopbackAddress }
            } catch (e: UnknownHostException) {
                emptyList()
            }
            return system.ifEmpty { doh.lookup(hostname) }
        }
    }

    private val client = OkHttpClient.Builder().followRedirects(true).dns(dns).build()

    fun clean(input: String): String {
        val text = input.trim().trim('<', '>')
        val start = text.indexOf("https://").takeIf { it >= 0 } ?: text.indexOf("http://").takeIf { it >= 0 }
        if (start != null) {
            val rest = text.substring(start)
            val end = rest.indexOfFirst { it.isWhitespace() || it == ')' || it == ']' || it == '>' }
            return if (end < 0) rest else rest.substring(0, end)
        }
        if (PREFIXES.any { text.lowercase().startsWith(it) }) {
            return "https://" + text.substringBefore(' ').substringBefore('\t').substringBefore('\n')
        }
        return text
    }

    fun domain(url: String): String? {
        val rest = url.removePrefix("https://").takeIf { it != url } ?: url.removePrefix("http://").takeIf { it != url } ?: return null
        val host = rest.split('/', '?', '#').first()
        return host.removePrefix("www.").lowercase().ifEmpty { null }
    }

    fun isHost(name: String, site: String) = name == site || name.endsWith(".$site")

    fun storeHost(name: String, pattern: String): Boolean {
        if (!pattern.endsWith('.')) return isHost(name, pattern)
        if (!name.startsWith(pattern)) return false
        val labels = name.removePrefix(pattern).split('.')
        return labels.size <= 2 && labels.all { it.length in 2..3 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' } }
    }

    private fun segment(url: String, kind: String): String? {
        val parts = url.split('?', '#').first().split('/')
        val at = parts.indexOf(kind)
        return parts.getOrNull(at + 1)?.takeIf { at >= 0 && it.isNotEmpty() }
    }

    private fun decode(value: String) = value.replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    suspend fun avatar(profile: String): String? = withContext(Dispatchers.IO) {
        try {
            meta(page(profile, attempts = 2).second, "og:image")?.takeIf { it.startsWith("https://") }
        } catch (e: LinkException) {
            null
        }
    }

    fun meta(body: String, property: String): String? {
        for (key in listOf("property=\"$property\"", "name=\"$property\"")) {
            var from = 0
            while (true) {
                val at = body.indexOf(key, from).takeIf { it >= 0 } ?: break
                val start = body.lastIndexOf('<', at).takeIf { it >= 0 } ?: return null
                val end = body.indexOf('>', at).takeIf { it >= 0 } ?: return null
                val tag = body.substring(start, end + 1)
                val value = tag.substringAfter("content=\"", "").substringBefore('"')
                if (value.isNotBlank()) return decode(value).trim()
                from = at + key.length
            }
        }
        return null
    }

    private fun nextData(body: String): JSONObject? {
        val at = body.indexOf("id=\"__NEXT_DATA__\"").takeIf { it >= 0 } ?: return null
        val start = body.indexOf('>', at) + 1
        val end = body.indexOf("</script>", start).takeIf { it >= 0 } ?: return null
        return runCatching { JSONObject(body.substring(start, end)) }.getOrNull()
    }

    private suspend fun page(url: String, timeoutSeconds: Long = 12, attempts: Int = 3): Pair<String, String> {
        var wait = 600L
        val http = client.newBuilder().callTimeout(timeoutSeconds, TimeUnit.SECONDS).build()
        repeat(attempts) { attempt ->
            val last = attempt + 1 == attempts
            try {
                val request = Request.Builder().url(url).header("User-Agent", AGENT).header("Accept-Language", "en-US,en;q=0.9")
                    .apply { if ("youtube.com/" in url) header("Cookie", "SOCS=CAI") }.build()
                http.newCall(request).execute().use { response ->
                    if (response.isSuccessful) return response.request.url.toString() to response.body?.string().orEmpty()
                    if ((response.code == 429 || response.code >= 500) && !last) {
                        delay(response.header("retry-after")?.toLongOrNull()?.coerceAtMost(5)?.times(1000) ?: wait)
                        wait *= 2
                    } else {
                        throw LinkException(FAILED)
                    }
                }
            } catch (e: IOException) {
                if (last) throw LinkException(FAILED)
                delay(wait)
                wait *= 2
            } catch (e: IllegalArgumentException) {
                throw LinkException(FAILED)
            }
        }
        throw LinkException(FAILED)
    }

    private suspend fun quick(url: String) = try {
        page(url, 4, 1)
    } catch (e: LinkException) {
        null
    }

    private fun JSONObject.path(vararg keys: String): JSONObject? =
        keys.fold(this as JSONObject?) { o, k -> o?.optJSONObject(k) }

    private fun JSONObject.text(key: String): String? = optString(key, "").takeIf { has(key) && !isNull(key) && it.isNotEmpty() }

    private fun spotifyEntity(body: String): String? {
        val entity = nextData(body)?.path("props", "pageProps", "state", "data", "entity") ?: return null
        val title = entity.text("title") ?: entity.text("name") ?: return null
        val artist = entity.text("subtitle") ?: entity.optJSONArray("artists")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.text("name") }.joinToString(" ")
        } ?: ""
        return "$artist $title".trim()
    }

    private suspend fun spotifyTrack(id: String): Query = coroutineScope {
        quick("https://open.spotify.com/embed/track/$id")?.second?.let(::spotifyEntity)?.let {
            return@coroutineScope Query.Search(it)
        }
        val oembedAsync = async { quick("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$id") }
        val track = quick("https://open.spotify.com/track/$id")
        val oembed = oembedAsync.await()
        track?.second?.let { body ->
            meta(body, "og:title")?.let { title ->
                val artist = meta(body, "og:description")?.split('·')?.first()?.trim()
                    ?.takeIf { it.isNotEmpty() && "spotify" !in it.lowercase() } ?: ""
                return@coroutineScope Query.Search("$artist $title".trim())
            }
        }
        oembed?.second?.let { runCatching { JSONObject(it).text("title") }.getOrNull() }?.let {
            return@coroutineScope Query.Search(it)
        }
        throw LinkException(FAILED)
    }

    private suspend fun spotify(url: String): List<Query> {
        segment(url, "track")?.let { return listOf(spotifyTrack(it)) }
        for (kind in listOf("album", "playlist")) {
            val id = segment(url, kind) ?: continue
            val (_, body) = page("https://open.spotify.com/embed/$kind/$id")
            val list = nextData(body)?.path("props", "pageProps", "state", "data", "entity")?.optJSONArray("trackList")
                ?: throw LinkException(FAILED)
            val queries = (0 until list.length()).mapNotNull { i ->
                val item = list.optJSONObject(i) ?: return@mapNotNull null
                val title = item.text("title") ?: return@mapNotNull null
                Query.Search("${item.text("subtitle") ?: ""} $title".trim())
            }.take(LIMIT)
            return queries.ifEmpty { throw LinkException(FAILED) }
        }
        throw LinkException(R.string.link_spotify_unsupported)
    }

    private fun pair(item: JSONObject): String? {
        val title = item.text("title") ?: return null
        return "${item.optJSONObject("artist")?.text("name") ?: ""} $title".trim()
    }

    private suspend fun deezerJson(url: String): JSONObject {
        val body = page(url).second
        val value = runCatching { JSONObject(body) }.getOrElse { throw LinkException(FAILED) }
        if (value.has("error")) throw LinkException(FAILED)
        return value
    }

    private suspend fun deezer(url: String): List<Query> {
        segment(url, "track")?.let { id ->
            return listOf(Query.Search(pair(deezerJson("https://api.deezer.com/track/$id")) ?: throw LinkException(FAILED)))
        }
        for (kind in listOf("album", "playlist")) {
            val id = segment(url, kind) ?: continue
            val data: JSONArray = deezerJson("https://api.deezer.com/$kind/$id").path("tracks")?.optJSONArray("data")
                ?: throw LinkException(FAILED)
            val queries = (0 until data.length()).mapNotNull { data.optJSONObject(it)?.let(::pair) }.map { Query.Search(it) }.take(LIMIT)
            return queries.ifEmpty { throw LinkException(FAILED) }
        }
        throw LinkException(R.string.link_deezer_unsupported)
    }

    private suspend fun apple(url: String): List<Query> {
        if (!("?i=" in url || "&i=" in url || "/song/" in url)) {
            throw LinkException(R.string.link_apple_unsupported)
        }
        val title = meta(page(url).second, "og:title") ?: throw LinkException(FAILED)
        return listOf(
            Query.Search(
                title.replace(" on Apple Music", "").replace(" | Apple Music", "").replace(" - Apple Music", "").replace(" by ", " "),
            ),
        )
    }

    suspend fun resolve(input: String): List<Query> = withContext(Dispatchers.IO) { fetch(input) }

    private suspend fun fetch(input: String): List<Query> {
        if (!(input.startsWith("http://") || input.startsWith("https://"))) return listOf(Query.Search(input))
        var url = input
        var name = domain(url) ?: throw LinkException(FAILED)
        if (name in SHORT) {
            url = page(url).first
            name = domain(url) ?: throw LinkException(FAILED)
        }
        return when {
            isHost(name, "spotify.com") -> spotify(url)
            isHost(name, "deezer.com") -> deezer(url)
            name == "music.apple.com" -> apple(url)
            STORES.any { storeHost(name, it) } -> listOf(Query.Search(meta(page(url).second, "og:title") ?: throw LinkException(FAILED)))
            else -> listOf(Query.Link(url))
        }
    }
}
