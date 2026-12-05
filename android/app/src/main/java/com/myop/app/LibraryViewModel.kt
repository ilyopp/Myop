package com.myop.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myop.app.data.CoverExtractor
import com.myop.app.data.ImageEntity
import com.myop.app.data.MyopDatabase
import com.myop.app.data.PlaylistEntity
import com.myop.app.data.toTrackField
import com.myop.app.data.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.util.Locale
import java.util.UUID

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = MyopDatabase.get(app).trackDao()

    private val collator = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }

    val tracks: StateFlow<List<TrackEntity>> = dao.observeAll()
        .map { list -> list.sortedWith(compareBy(collator) { it.title }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val playlistDao = MyopDatabase.get(app).playlistDao()
    private val imageDao = MyopDatabase.get(app).imageDao()

    val images: StateFlow<Map<String, String>> = imageDao.observe()
        .map { list -> list.associate { "${it.kind}:${it.key}" to it.path } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val playlists: StateFlow<List<PlaylistEntity>> = playlistDao.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (track in dao.coversToExtract()) {
                if (!File(track.path).exists()) continue
                val oldCover = track.coverPath?.takeIf { it.isNotEmpty() }
                val cover = CoverExtractor.extract(getApplication(), File(track.path), track.sha256)
                if (cover == null && oldCover != null) continue
                val latest = dao.getById(track.id) ?: continue
                dao.update(latest.copy(coverPath = cover ?: ""))
                if (oldCover != null && oldCover != cover) File(oldCover).delete()
            }
        }
    }

    fun delete(track: TrackEntity) {
        viewModelScope.launch {
            _message.value = null
            dao.deleteById(track.id)
            withContext(Dispatchers.IO) {
                File(track.path).delete()
                track.coverPath?.takeIf { it.isNotEmpty() }?.let { File(it).delete() }
            }
            _message.value = text(R.string.track_deleted, track.title)
        }
    }

    fun updateArtist(track: TrackEntity, artist: String, onDone: (TrackEntity) -> Unit) =
        editInfo(track, onDone) { it.copy(artist = artist) }

    fun updateAlbum(track: TrackEntity, album: String, onDone: (TrackEntity) -> Unit) =
        editInfo(track, onDone) { it.copy(album = album) }

    private fun editInfo(track: TrackEntity, onDone: (TrackEntity) -> Unit, change: (TrackEntity) -> TrackEntity) {
        viewModelScope.launch {
            val latest = dao.getById(track.id) ?: return@launch
            val changed = change(latest)
            if (changed == latest) return@launch
            dao.update(changed)
            onDone(changed)
            _message.value = text(R.string.track_modified, changed.title)
        }
    }

    fun setCover(track: TrackEntity, image: Uri, onDone: (TrackEntity) -> Unit) {
        viewModelScope.launch {
            val updated = applyCover(track, image) ?: return@launch
            onDone(updated)
            _message.value = text(R.string.cover_changed, updated.title)
        }
    }

    fun setAlbumCover(tracks: List<TrackEntity>, image: Uri, onDone: (TrackEntity) -> Unit) {
        viewModelScope.launch {
            var changed = 0
            for (track in tracks) {
                val updated = applyCover(track, image) ?: break
                onDone(updated)
                changed++
            }
            if (changed > 0) {
                _message.value = text(R.string.album_cover_changed, tracks.first().album)
            }
        }
    }

    fun setImage(kind: String, key: String, name: String, image: Uri) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                CoverExtractor.fromImage(getApplication(), image, "img_${kind}_${key.hashCode().toUInt()}")
            }
            if (path == null) {
                _message.value = text(R.string.image_unreadable)
                return@launch
            }
            val old = imageDao.get(kind, key)
            imageDao.upsert(ImageEntity(kind, key, path))
            old?.path?.takeIf { it != path }?.let { File(it).delete() }
            _message.value = text(R.string.image_changed, name)
        }
    }

    private suspend fun applyCover(track: TrackEntity, image: Uri): TrackEntity? {
        val path = withContext(Dispatchers.IO) { CoverExtractor.fromImage(getApplication(), image, track.sha256) }
        if (path == null) {
            _message.value = text(R.string.image_unreadable)
            return null
        }
        val latest = dao.getById(track.id)
        if (latest == null) {
            File(path).delete()
            return null
        }
        val updated = latest.copy(coverPath = path)
        dao.update(updated)
        latest.coverPath?.takeIf { it.isNotEmpty() && it != path }?.let { File(it).delete() }
        return updated
    }

    fun createPlaylist(name: String, first: TrackEntity? = null) = savePlaylist(
        PlaylistEntity(UUID.randomUUID().toString(), name, listOfNotNull(first?.sha256).toTrackField(), System.currentTimeMillis()),
        text(R.string.playlist_created, name),
    )

    fun addToPlaylist(playlist: PlaylistEntity, track: TrackEntity) = editPlaylist(playlist.id) { p ->
        if (track.sha256 in p.shas) null else p.copy(tracks = (p.shas + track.sha256).toTrackField())
    }

    fun removeFromPlaylist(playlist: PlaylistEntity, track: TrackEntity) = editPlaylist(playlist.id) { p ->
        p.copy(tracks = (p.shas - track.sha256).toTrackField())
    }

    fun renamePlaylist(playlist: PlaylistEntity, name: String) = editPlaylist(playlist.id) { it.copy(name = name) }

    fun deletePlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch {
            playlistDao.delete(playlist.id)
            imageDao.get("playlist", playlist.id)?.let {
                imageDao.delete(it.kind, it.key)
                withContext(Dispatchers.IO) { File(it.path).delete() }
            }
        }
    }

    private fun editPlaylist(id: String, change: (PlaylistEntity) -> PlaylistEntity?) {
        viewModelScope.launch {
            val latest = playlistDao.getById(id) ?: return@launch
            val changed = change(latest) ?: run {
                _message.value = text(R.string.already_in_playlist, latest.name)
                return@launch
            }
            savePlaylist(changed, null)
        }
    }

    private fun savePlaylist(playlist: PlaylistEntity, note: String?) {
        viewModelScope.launch {
            playlistDao.upsert(playlist.copy(updatedAt = System.currentTimeMillis()))
            if (note != null) _message.value = note
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun text(res: Int, vararg args: Any): String = getApplication<Application>().getString(res, *args)
}
