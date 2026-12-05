package com.myop.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myop.app.data.MyopDatabase
import com.myop.app.data.Online
import com.myop.app.data.OnlineResult
import com.myop.app.data.TrackImporter
import com.myop.app.data.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.launch
import java.text.Normalizer

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = MyopDatabase.get(app).trackDao()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val total: StateFlow<Int> = dao.observeAll()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val results: StateFlow<List<TrackEntity>> = combine(dao.observeAll(), _query) { tracks, query ->
        search(tracks, query)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(value: String) {
        _query.value = value
        if (value.trim() != _online.value.query) {
            searchJob?.cancel()
            if (_online.value.previewing != null) stopPreview()
            _online.update { it.copy(query = "", loading = false, results = emptyList(), error = null) }
        }
    }

    private val importer = TrackImporter(app, dao)
    private var previewJob: Job? = null
    private val _online = MutableStateFlow(OnlineState())
    val online: StateFlow<OnlineState> = _online.asStateFlow()
    private var searchJob: Job? = null

    private val preview = ExoPlayer.Builder(app)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            true,
        )
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) stopPreview()
                    else _online.update { it.copy(previewLoading = playbackState == Player.STATE_BUFFERING) }
                }

                override fun onPlayerError(error: PlaybackException) {
                    stopPreview()
                    _online.update { it.copy(error = text(R.string.preview_failed)) }
                }
            })
        }

    fun togglePreview(result: OnlineResult) {
        if (_online.value.previewing == result.url) return stopPreview()
        stopPreview()
        _online.update { it.copy(previewing = result.url, previewLoading = true, error = null) }
        previewJob = viewModelScope.launch {
            runCatching { Online.streamUrl(getApplication(), result.url) }
                .onSuccess { url ->
                    preview.setMediaItem(MediaItem.fromUri(url))
                    preview.prepare()
                    preview.play()
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    stopPreview()
                    _online.update { it.copy(error = text(e, R.string.preview_failed)) }
                }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        preview.stop()
        preview.clearMediaItems()
        _online.update { it.copy(previewing = null, previewLoading = false) }
    }

    override fun onCleared() {
        preview.release()
    }

    fun searchOnline() {
        val text = _query.value.trim()
        if (text.isEmpty()) return
        stopPreview()
        searchJob?.cancel()
        _online.update { it.copy(query = text, loading = true, results = emptyList(), error = null) }
        searchJob = viewModelScope.launch {
            runCatching { Online.search(getApplication(), text) }
                .onSuccess { list ->
                    _online.update {
                        it.copy(loading = false, results = list, error = if (list.isEmpty()) text(R.string.no_online_results) else null)
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _online.update { it.copy(loading = false, error = text(e, R.string.search_failed)) }
                }
        }
    }

    fun add(result: OnlineResult) {
        if (result.url in _online.value.adding || result.url in _online.value.added) return
        _online.update { it.copy(adding = it.adding + result.url, error = null) }
        viewModelScope.launch {
            val outcome = runCatching { Online.download(getApplication(), importer, result) }
            _online.update {
                it.copy(
                    adding = it.adding - result.url,
                    added = if (outcome.isSuccess) it.added + result.url else it.added,
                    error = outcome.exceptionOrNull()?.let { e -> text(e, R.string.download_failed) }
                        ?: if (outcome.getOrNull() == false) text(R.string.already_in_library) else null,
                )
            }
        }
    }

    private fun text(res: Int): String = getApplication<Application>().getString(res)

    private fun text(e: Throwable, fallback: Int): String = text((e as? com.myop.app.data.OnlineException)?.res ?: fallback)

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    private fun search(tracks: List<TrackEntity>, query: String): List<TrackEntity> {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        return tracks.mapNotNull { track ->
            val title = normalize(track.title)
            val everything = "$title ${normalize(track.artist)} ${normalize(track.album)} ${normalize(track.genre)}"
            if (words.all { it in everything }) {
                val rank = when {
                    title.startsWith(words.first()) -> 0
                    words.all { it in title } -> 1
                    else -> 2
                }
                rank to track
            } else {
                null
            }
        }
            .sortedWith(compareBy<Pair<Int, TrackEntity>>({ it.first }, { it.second.title.lowercase() }))
            .map { it.second }
    }
}

data class OnlineState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<OnlineResult> = emptyList(),
    val adding: Set<String> = emptySet(),
    val added: Set<String> = emptySet(),
    val error: String? = null,
    val previewing: String? = null,
    val previewLoading: Boolean = false,
)
