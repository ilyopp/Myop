package com.myop.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

object CoverExtractor {
    private const val TARGET = 1024

    fun extract(context: Context, audioFile: File, sha256: String): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            val bytes = retriever.embeddedPicture ?: return null
            val bitmap = decodeBytes(bytes) ?: return null
            saveJpeg(context, bitmap, "${sha256}_1024.jpg")
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    fun fromImage(context: Context, uri: Uri, sha256: String): String? {
        val bitmap = decodeUri(context, uri) ?: return null
        return saveJpeg(context, bitmap, "${sha256}_${System.currentTimeMillis()}_1024.jpg")
    }

    fun fromThumbnail(context: Context, bytes: ByteArray, sha256: String): String? {
        val bitmap = decodeBytes(bytes) ?: return null
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        if (square !== bitmap) bitmap.recycle()
        return saveJpeg(context, square, "${sha256}_1024.jpg")
    }

    private fun decodeBytes(bytes: ByteArray): Bitmap? =
        decodeWithImageDecoder { ImageDecoder.createSource(ByteBuffer.wrap(bytes)) }
            ?: decodeBytesLegacy(bytes)

    private fun decodeUri(context: Context, uri: Uri): Bitmap? =
        decodeWithImageDecoder { ImageDecoder.createSource(context.contentResolver, uri) }
            ?: decodeUriLegacy(context, uri)

    private fun decodeWithImageDecoder(createSource: () -> ImageDecoder.Source): Bitmap? =
        try {
            ImageDecoder.decodeBitmap(createSource()) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > TARGET) {
                    val scale = TARGET.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (e: Exception) {
            null
        }

    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= TARGET && height / (sample * 2) >= TARGET) sample *= 2
        return sample
    }

    private fun decodeBytesLegacy(bytes: ByteArray): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (e: Exception) {
        null
    }

    private fun decodeUriLegacy(context: Context, uri: Uri): Bitmap? = try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }

    private fun saveJpeg(context: Context, bitmap: Bitmap, fileName: String): String? = try {
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.BLACK)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val out = File(dir, fileName)
        out.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        flat.recycle()
        bitmap.recycle()
        out.absolutePath
    } catch (e: Exception) {
        null
    }
}
