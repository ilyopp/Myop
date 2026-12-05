package com.myop.app.data

import android.content.res.Resources
import com.myop.app.R
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class ImportResult(val added: Int, val duplicates: Int, val failed: Int) {
    fun summary(res: Resources): String {
        val parts = mutableListOf(res.getQuantityString(R.plurals.imported_count, added, added))
        if (duplicates > 0) parts += res.getQuantityString(R.plurals.duplicates_count, duplicates, duplicates)
        if (failed > 0) parts += res.getQuantityString(R.plurals.failed_count, failed, failed)
        return parts.joinToString(", ") + "."
    }
}

class TrackImporter(private val context: Context, private val dao: TrackDao) {
    enum class Outcome { Added, Duplicate }

    private val musicDir: File = File(context.filesDir, "music").apply { mkdirs() }

    suspend fun import(uris: List<Uri>, onProgress: (Int) -> Unit): ImportResult {
        var added = 0
        var duplicates = 0
        var failed = 0
        uris.forEachIndexed { index, uri ->
            try {
                val (name, size) = nameAndSize(uri)
                when (importOne({ context.contentResolver.openInputStream(uri) }, name, size)) {
                    Outcome.Added -> added++
                    Outcome.Duplicate -> duplicates++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            }
            onProgress(index + 1)
        }
        return ImportResult(added, duplicates, failed)
    }

    suspend fun importOnline(file: File, title: String, artist: String, thumbnail: ByteArray?): Outcome =
        importOne({ file.inputStream() }, file.name, file.length(), title, artist, thumbnail)

    private suspend fun importOne(
        open: () -> java.io.InputStream?,
        displayName: String,
        size: Long,
        title: String? = null,
        artist: String? = null,
        thumbnail: ByteArray? = null,
    ): Outcome {
        val tmp = File(musicDir, "import-${System.nanoTime()}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val input = open() ?: throw IOException("Unreadable")
            input.use { src ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }

            if (dao.countBySha(sha) > 0) {
                tmp.delete()
                return Outcome.Duplicate
            }

            val ext = displayName.substringAfterLast('.', "mp3")
                .lowercase().filter { it.isLetterOrDigit() }.take(5).ifEmpty { "mp3" }
            val dest = File(musicDir, "$sha.$ext")
            if (!tmp.renameTo(dest)) throw IOException("Cannot move file")

            val meta = readMetadata(dest)
            val cover = thumbnail?.let { CoverExtractor.fromThumbnail(context, it, sha) }
                ?: CoverExtractor.extract(context, dest, sha) ?: ""
            val inserted = dao.insert(
                TrackEntity(
                    path = dest.absolutePath,
                    sha256 = sha,
                    title = (title ?: meta.title).orFallback(displayName.substringBeforeLast('.')),
                    artist = (artist ?: meta.artist).orFallback(context.getString(R.string.unknown_artist)),
                    album = meta.album.orFallback(context.getString(R.string.unknown_album)),
                    genre = meta.genre.orFallback(context.getString(R.string.unknown_genre)),
                    durationMs = meta.durationMs,
                    sizeBytes = if (size > 0) size else dest.length(),
                    importedAt = System.currentTimeMillis(),
                    coverPath = cover,
                    ext = ext,
                ),
            )
            if (inserted == -1L) {
                dest.delete()
                return Outcome.Duplicate
            }
            return Outcome.Added
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun nameAndSize(uri: Uri): Pair<String, Long> {
        var name = context.getString(R.string.unknown_title)
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        return name to size
    }

    private class Meta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val genre: String?,
        val durationMs: Long,
    )

    private fun readMetadata(file: File): Meta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            Meta(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L,
            )
        } catch (e: Exception) {
            Meta(null, null, null, null, 0L)
        } finally {
            retriever.release()
        }
    }

    private fun String?.orFallback(fallback: String): String =
        if (this.isNullOrBlank()) fallback else this
}
