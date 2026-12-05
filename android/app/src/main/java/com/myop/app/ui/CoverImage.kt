package com.myop.app.ui

import com.myop.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import android.graphics.BitmapFactory
import android.util.LruCache
import okhttp3.OkHttpClient
import okhttp3.Request
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun decodeSampled(path: String, targetPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}

@Composable
fun rememberCoverBitmap(path: String?, targetPx: Int): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path, targetPx) {
        value = if (path.isNullOrEmpty()) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSampled(path, targetPx) }
        }
    }
    return bitmap
}

@Composable
fun CoverImage(path: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 6.dp) {
    val targetPx = with(LocalDensity.current) { size.roundToPx() }
    CoverFrame(rememberCoverBitmap(path, targetPx), size, modifier, corner)
}

private val webClient = OkHttpClient()
private val webCovers = LruCache<String, ImageBitmap>(80)

@Composable
fun WebCover(url: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 6.dp) {
    val image by produceState(url?.let { webCovers.get(it) }, url) {
        if (url == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                webClient.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    r.body?.bytes()?.takeIf { r.isSuccessful }?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                }
            }.getOrNull()
        }?.also { webCovers.put(url, it) }
    }
    CoverFrame(image, size, modifier, corner)
}

@Composable
private fun CoverFrame(image: ImageBitmap?, size: Dp, modifier: Modifier, corner: Dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(painterResource(R.drawable.ic_music), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size * 0.45f))
        }
    }
}
