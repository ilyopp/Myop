package com.myop.app.data

import com.myop.app.R
import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class OnlineResult(
    val url: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnail: String?,
    val source: String,
)

class OnlineException(val res: Int) : Exception()

object Online {
    private const val RESULTS = 12
    private const val SEARCH_TIMEOUT = 90_000L
    private const val DOWNLOAD_TIMEOUT = 300_000L
    private const val COVER_MAX = 8 * 1024 * 1024
    private const val UPDATE_EVERY = 24 * 3600 * 1000L
    private const val AUDIO = "bestaudio[ext=m4a]/bestaudio/best"

    private val setup = Mutex()
    private var ready = false
    private val searches = Semaphore(3)
    private val downloads = Semaphore(2)
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    private suspend fun prepare(context: Context) = withContext(Dispatchers.IO) {
        setup.withLock {
            if (ready) return@withLock
            context.cacheDir.listFiles { f -> f.name.startsWith("online-") }?.forEach { it.deleteRecursively() }
            try {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
            } catch (e: Throwable) {
                throw OnlineException(R.string.online_unavailable)
            }
            update(context.applicationContext)
            ready = true
        }
    }

    private suspend fun update(context: Context) {
        val prefs = context.getSharedPreferences("online", Context.MODE_PRIVATE)
        val last = prefs.getLong("updated", 0)
        if (System.currentTimeMillis() - last < UPDATE_EVERY) return
        withTimeoutOrNull(if (last == 0L) 120_000L else 30_000L) {
            runCatching {
                runInterruptible(Dispatchers.IO) { YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE) }
            }.onSuccess { prefs.edit().putLong("updated", System.currentTimeMillis()).apply() }
        }
    }

    private suspend fun ytdlp(context: Context, target: String, options: List<Pair<String, String?>>, limit: Long): String? {
        prepare(context)
        val request = YoutubeDLRequest(target)
        val base = listOf(
            "--socket-timeout" to "10", "--retries" to "3", "--extractor-retries" to "3", "--force-ipv4" to null,
            "--no-warnings" to null, "--cache-dir" to File(context.cacheDir, "ytdlp").absolutePath,
        )
        for ((name, value) in base + options) if (value == null) request.addOption(name) else request.addOption(name, value)
        val id = UUID.randomUUID().toString()
        return try {
            withTimeout(limit) { runInterruptible(Dispatchers.IO) { YoutubeDL.getInstance().execute(request, id, null).out } }
        } catch (e: TimeoutCancellationException) {
            YoutubeDL.getInstance().destroyProcessById(id)
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            YoutubeDL.getInstance().destroyProcessById(id)
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private val NOISE = setOf("official", "officiel", "clip", "lyric", "lyrics", "paroles", "audio", "video", "visualizer", "hd")

    fun cleanTitle(title: String): String {
        val out = StringBuilder()
        var rest = title
        while (true) {
            val start = rest.indexOfFirst { it == '(' || it == '[' }
            if (start < 0) break
            val close = if (rest[start] == '(') ')' else ']'
            val end = rest.indexOf(close, start)
            if (end < 0) break
            out.append(rest, 0, start)
            val words = rest.substring(start + 1, end).lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
            if (words.none { it in NOISE }) out.append(rest, start, end + 1)
            rest = rest.substring(end + 1)
        }
        out.append(rest)
        return out.toString().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun JSONObject.text(key: String): String? = if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotEmpty() } else null

    fun found(entry: JSONObject, source: String): OnlineResult? {
        val raw = (entry.text("track") ?: entry.text("title"))?.trim() ?: return null
        if (raw.isEmpty() || raw == "[Private video]" || raw == "[Deleted video]") return null
        val channel = (entry.text("artist") ?: entry.text("channel") ?: entry.text("uploader") ?: "").removeSuffix(" - Topic").trim()
        val split = raw.split(" - ", limit = 2)
        val (artist, title) = if (entry.text("track") == null && split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) {
            split[0].trim() to split[1]
        } else {
            channel to raw
        }
        val id = entry.text("id") ?: ""
        val youtube = source == "youtube" && id.isNotEmpty()
        val url = entry.text("webpage_url")?.takeIf { it.startsWith("http") }
            ?: entry.text("url")?.takeIf { it.startsWith("http") }
            ?: if (youtube) "https://www.youtube.com/watch?v=$id" else return null
        val thumbnail = if (youtube) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else entry.text("thumbnail")
            ?: entry.optJSONArray("thumbnails")?.let { t -> t.optJSONObject(t.length() - 1)?.text("url") }
        return OnlineResult(
            url = url,
            title = cleanTitle(title),
            artist = artist,
            durationMs = (entry.optDouble("duration", 0.0).takeIf { !it.isNaN() } ?: 0.0).times(1000).toLong(),
            thumbnail = thumbnail,
            source = source,
        )
    }

    private fun sourceOf(url: String): String {
        val d = LinkResolver.domain(url) ?: return "web"
        return when {
            "youtube.com" in d || d == "youtu.be" -> "youtube"
            "soundcloud.com" in d -> "soundcloud"
            else -> "web"
        }
    }

    private suspend fun flat(context: Context, target: String, source: String): List<OnlineResult> = searches.withPermit {
        val out = ytdlp(context, target, listOf("-J" to null, "--flat-playlist" to null), SEARCH_TIMEOUT) ?: return emptyList()
        val value = runCatching { JSONObject(out) }.getOrNull() ?: return emptyList()
        val entries = value.optJSONArray("entries") ?: return listOfNotNull(found(value, source))
        (0 until entries.length()).mapNotNull { i ->
            val e = entries.optJSONObject(i) ?: return@mapNotNull null
            val s = (e.text("url") ?: e.text("webpage_url"))?.let(::sourceOf) ?: source
            found(e, if (s == "web") source else s)
        }
    }

    private suspend fun searchText(context: Context, text: String, count: Int): List<OnlineResult> =
        flat(context, "ytsearch$count:$text", "youtube").ifEmpty { flat(context, "scsearch$count:$text", "soundcloud") }

    suspend fun search(context: Context, query: String): List<OnlineResult> {
        val input = LinkResolver.clean(query)
        if (input.isEmpty() || input.length > 300) throw OnlineException(R.string.invalid_search)
        val queries = try {
            LinkResolver.resolve(input)
        } catch (e: LinkException) {
            throw OnlineException(e.res)
        }
        val results = when {
            queries.size == 1 && queries[0] is Query.Search -> searchText(context, (queries[0] as Query.Search).text, RESULTS)
            queries.size == 1 -> (queries[0] as Query.Link).url.let { flat(context, it, sourceOf(it)).take(50) }
            else -> coroutineScope {
                queries.map { q ->
                    async {
                        when (q) {
                            is Query.Search -> searchText(context, q.text, 1).firstOrNull()
                            is Query.Link -> flat(context, q.url, sourceOf(q.url)).firstOrNull()
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }
        return results.distinctBy { it.url }
    }

    private fun checkUrl(url: String) {
        if (!(url.startsWith("https://") || url.startsWith("http://")) || url.length > 2000) throw OnlineException(R.string.invalid_link)
    }

    suspend fun streamUrl(context: Context, url: String): String {
        checkUrl(url)
        val out = ytdlp(context, url, listOf("-f" to AUDIO, "--no-playlist" to null, "-g" to null), SEARCH_TIMEOUT)
        return out?.lineSequence()?.map { it.trim() }?.firstOrNull { it.startsWith("http") }
            ?: throw OnlineException(R.string.preview_failed)
    }

    private fun thumbnail(url: String?): ByteArray? {
        url ?: return null
        val id = url.substringAfter("/vi/", "").substringBefore('/')
        val candidates = if ("ytimg.com" in url && id.isNotEmpty()) {
            listOf("maxresdefault", "hq720", "hqdefault", "mqdefault").map { "https://i.ytimg.com/vi/$id/$it.jpg" }
        } else {
            listOf(url)
        }
        for (candidate in candidates) {
            val bytes = runCatching {
                http.newCall(Request.Builder().url(candidate).build()).execute().use { r ->
                    if (r.isSuccessful) r.peekBody(COVER_MAX + 1L).bytes() else null
                }
            }.getOrNull() ?: continue
            if (bytes.size <= COVER_MAX) return bytes
        }
        return null
    }

    private suspend fun artistImage(context: Context, artist: String, profile: String?) {
        profile ?: return
        val images = MyopDatabase.get(context).imageDao()
        if (images.get("artist", artist) != null) return
        val url = LinkResolver.avatar(profile) ?: return
        val path = withContext(Dispatchers.IO) {
            thumbnail(url)?.let { CoverExtractor.fromThumbnail(context, it, "img_artist_${artist.hashCode().toUInt()}_source") }
        } ?: return
        if (images.get("artist", artist) == null) images.upsert(ImageEntity("artist", artist, path)) else File(path).delete()
    }

    suspend fun download(context: Context, importer: TrackImporter, result: OnlineResult): Boolean {
        checkUrl(result.url)
        return downloads.withPermit {
            val dir = File(context.cacheDir, "online-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val out = ytdlp(
                    context,
                    result.url,
                    listOf(
                        "-f" to AUDIO, "-x" to null, "--no-playlist" to null, "--max-filesize" to "300M",
                        "--no-simulate" to null, "--no-progress" to null, "-O" to "after_move:filepath", "-O" to "after_move:%(channel_url,uploader_url)s",
                        "-o" to File(dir, "audio.%(ext)s").absolutePath,
                    ),
                    DOWNLOAD_TIMEOUT,
                ) ?: throw OnlineException(R.string.download_failed)
                val file = out.lineSequence().map { File(it.trim()) }.lastOrNull { it.isFile && it.parentFile == dir }
                    ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith("audio.") && !it.name.endsWith(".part") }
                    ?: throw OnlineException(R.string.download_failed)
                val cover = withContext(Dispatchers.IO) { thumbnail(result.thumbnail) }
                val title = result.title.trim().filter { !it.isISOControl() }.take(200).ifEmpty { context.getString(R.string.unknown_title) }
                val artist = result.artist.trim().filter { !it.isISOControl() }.take(200).ifEmpty { context.getString(R.string.unknown_artist) }
                val added = withContext(Dispatchers.IO) { importer.importOnline(file, title, artist, cover) } == TrackImporter.Outcome.Added
                if (added && result.artist.isNotBlank()) {
                    artistImage(context, artist, out.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("https://") })
                }
                added
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
