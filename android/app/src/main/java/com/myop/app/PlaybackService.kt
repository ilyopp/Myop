@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package com.myop.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.myop.app.data.MyopDatabase
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Language.wrap(newBase))

    override fun onCreate() {
        super.onCreate()

        val dataSources = ResolvingDataSource.Factory(FileDataSource.Factory(), TrackResolver(this))
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(openApp).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

private class TrackResolver(private val context: Context) : ResolvingDataSource.Resolver {
    private val dao = MyopDatabase.get(context).trackDao()

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != TRACK_URI_SCHEME) return dataSpec

        val sha = dataSpec.uri.lastPathSegment?.substringBeforeLast('.')
            ?: throw IOException(context.getString(R.string.unknown_track))
        val track = runBlocking { dao.getBySha(sha) }
            ?: throw IOException(context.getString(R.string.track_not_in_library))
        val file = File(track.path)
        if (!file.exists()) throw IOException(context.getString(R.string.file_missing))
        return dataSpec.withUri(Uri.fromFile(file))
    }
}
