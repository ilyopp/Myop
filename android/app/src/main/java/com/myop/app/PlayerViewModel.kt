package com.myop.app

import android.app.Application
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.myop.app.data.ColorExtractor
import com.myop.app.data.MyopDatabase
import com.myop.app.data.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class RepeatMode { Off, All, One }

data class PlayerUiState(
    val track: TrackEntity? = null,
    val playing: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val direction: Int = 0,
    val repeat: RepeatMode = RepeatMode.Off,
    val shuffle: Boolean = false,
    val error: String? = null,
)

data class QueueUiState(
    val tracks: List<TrackEntity> = emptyList(),
    val index: Int = -1,
    val order: List<Int> = emptyList(),
    val sequence: List<Int> = emptyList(),
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = MyopDatabase.get(app).trackDao()

    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    private var queue: List<TrackEntity> = emptyList()
    private var lastIndex = -1
    private var lastDirection = 0
    private var errorMessage: String? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _queueState = MutableStateFlow(QueueUiState())
    val queueState: StateFlow<QueueUiState> = _queueState.asStateFlow()

    private val _accent = MutableStateFlow<Int?>(null)
    val accent: StateFlow<Int?> = _accent.asStateFlow()
    private val accentCache = HashMap<Long, Int?>()
    private var accentJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                val newIndex = player.currentMediaItemIndex
                lastDirection = when {
                    lastIndex < 0 -> 0
                    newIndex > lastIndex -> 1
                    newIndex < lastIndex -> -1
                    else -> 0
                }
                lastIndex = newIndex
                errorMessage = null
                queue.getOrNull(newIndex)?.let(::updateAccent)
            }
            refresh()
        }

        override fun onPlayerError(error: PlaybackException) {
            errorMessage = error.cause?.message ?: error.message ?: getApplication<Application>().getString(R.string.playback_failed)
            refresh()
        }
    }

    init {
        connect()

        viewModelScope.launch {
            while (isActive) {
                delay(400)
                val c = controller ?: continue
                if (c.isPlaying) {
                    _state.update { it.copy(positionMs = c.currentPosition.toInt().coerceAtLeast(0)) }
                }
            }
        }
    }

    private fun connect() {
        val context = getApplication<Application>()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                try {
                    onConnected(future.get())
                } catch (e: Exception) {
                    errorMessage = getApplication<Application>().getString(R.string.player_unavailable)
                    refresh()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun onConnected(c: MediaController) {
        controller = c
        c.addListener(listener)
        restoreQueue(c)
        pending.forEach { it(c) }
        pending.clear()
        refresh()
    }

    private fun restoreQueue(c: MediaController) {
        if (c.mediaItemCount == 0 || queue.isNotEmpty()) return
        val ids = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        viewModelScope.launch {
            val tracks = ids.mapNotNull { dao.getBySha(it) }
            if (tracks.size == ids.size) {
                queue = tracks
                lastIndex = c.currentMediaItemIndex
                tracks.getOrNull(lastIndex)?.let { updateAccent(it) }
                refresh()
            } else {
                c.stop()
                c.clearMediaItems()
            }
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending += block
    }

    fun playQueue(tracks: List<TrackEntity>, startIndex: Int) {
        if (startIndex !in tracks.indices) return
        queue = tracks
        lastIndex = startIndex
        lastDirection = 0
        errorMessage = null
        updateAccent(tracks[startIndex])
        withController { c ->
            c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0L)
            c.prepare()
            c.play()
            refresh()
        }
    }

    fun playIndex(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount && index != c.currentMediaItemIndex) {
            errorMessage = null
            c.seekTo(index, 0L)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun toggle() = withController { c ->
        val running = c.playWhenReady && c.playbackState != Player.STATE_ENDED && c.playbackState != Player.STATE_IDLE
        if (running) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(c.currentMediaItemIndex, 0L)
            c.play()
        }
    }

    fun next() = withController { c ->
        if (c.hasNextMediaItem()) {
            errorMessage = null
            c.seekToNextMediaItem()
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun previous() = withController { c ->
        errorMessage = null
        c.seekToPrevious()
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    fun seekTo(positionMs: Int) = withController { it.seekTo(positionMs.toLong()) }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun stop() {
        withController { c ->
            c.stop()
            c.clearMediaItems()
        }
        queue = emptyList()
        lastIndex = -1
        errorMessage = null
        accentJob?.cancel()
        _accent.value = null
        _state.value = PlayerUiState()
        _queueState.value = QueueUiState()
    }

    fun clearError() {
        errorMessage = null
        refresh()
    }

    fun onTrackDeleted(id: Long) {
        val position = queue.indexOfFirst { it.id == id }
        if (position < 0) return
        if (position == (controller?.currentMediaItemIndex ?: -1)) {
            stop()
            return
        }
        queue = queue.filterIndexed { i, _ -> i != position }
        if (position < lastIndex) lastIndex--
        withController { it.removeMediaItem(position) }
        refresh()
    }

    fun onTrackChanged(updated: TrackEntity) {
        val position = queue.indexOfFirst { it.id == updated.id }
        if (position < 0) return
        queue = queue.mapIndexed { i, t -> if (i == position) updated else t }
        accentCache.remove(updated.id)
        withController { c ->
            if (position in 0 until c.mediaItemCount) c.replaceMediaItem(position, updated.toMediaItem())
        }
        if (position == (controller?.currentMediaItemIndex ?: -1)) updateAccent(updated)
        refresh()
    }

    private fun refresh() {
        val c = controller
        val index = c?.currentMediaItemIndex ?: -1
        val track = queue.getOrNull(index)
        if (c == null || c.mediaItemCount == 0 || track == null) {
            _state.value = PlayerUiState(error = errorMessage)
            _queueState.value = QueueUiState(queue, index)
            return
        }

        val playbackState = c.playbackState
        val realDuration = c.duration
        _state.value = PlayerUiState(
            track = track,
            playing = c.playWhenReady &&
                (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING),
            positionMs = c.currentPosition.toInt().coerceAtLeast(0),
            durationMs = if (realDuration == C.TIME_UNSET || realDuration <= 0) track.durationMs.toInt() else realDuration.toInt(),
            hasPrevious = c.hasPreviousMediaItem(),
            hasNext = c.hasNextMediaItem(),
            direction = lastDirection,
            repeat = when (c.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.All
                Player.REPEAT_MODE_ONE -> RepeatMode.One
                else -> RepeatMode.Off
            },
            shuffle = c.shuffleModeEnabled,
            error = errorMessage,
        )
        _queueState.value = QueueUiState(queue, index, playbackOrder(c), fullOrder(c))
    }

    private fun playbackOrder(c: MediaController): List<Int> {
        val timeline = c.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val order = ArrayList<Int>()
        var i = c.currentMediaItemIndex
        var guard = 0
        while (i != C.INDEX_UNSET && guard++ <= timeline.windowCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return order
    }

    private fun fullOrder(c: MediaController): List<Int> {
        val timeline = c.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val order = ArrayList<Int>()
        var i = timeline.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return order
    }

    private fun updateAccent(track: TrackEntity) {
        accentJob?.cancel()
        if (accentCache.containsKey(track.id)) {
            _accent.value = accentCache[track.id]
            return
        }
        accentJob = viewModelScope.launch {
            val color = withContext(Dispatchers.IO) {
                track.coverPath?.takeIf { it.isNotEmpty() }?.let { ColorExtractor.seedColor(it) }
            }
            accentCache[track.id] = color
            _accent.value = color
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }
}
