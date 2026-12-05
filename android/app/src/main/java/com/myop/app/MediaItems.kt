package com.myop.app

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.myop.app.data.TrackEntity
import java.io.File

const val TRACK_URI_SCHEME = "myop"

fun TrackEntity.toMediaItem(): MediaItem {
    val uri = Uri.parse("$TRACK_URI_SCHEME://track/$sha256.$ext")
    val artwork = coverPath?.takeIf { it.isNotEmpty() }?.let { Uri.fromFile(File(it)) }
    return MediaItem.Builder()
        .setMediaId(sha256)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artwork)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()
}
