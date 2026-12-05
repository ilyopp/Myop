package com.myop.app.ui

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import android.content.res.Resources
import androidx.compose.ui.res.pluralStringResource
import com.myop.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myop.app.LibraryViewModel
import com.myop.app.PlayerViewModel
import com.myop.app.data.PlaylistEntity
import com.myop.app.data.TrackEntity
import kotlinx.coroutines.delay
import java.text.Collator
import java.util.Locale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

private val Sections = listOf(R.string.section_tracks, R.string.section_albums, R.string.section_artists, R.string.section_playlists)

private data class Group(val name: String, val subtitle: String, val tracks: List<TrackEntity>, val image: String? = null) {
    val cover: String? get() = image ?: tracks.firstOrNull { !it.coverPath.isNullOrEmpty() }?.coverPath
}

private val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }

private fun albums(res: Resources, tracks: List<TrackEntity>) = tracks.groupBy { it.album }.map { (album, list) ->
    val artists = list.map { it.artist }.distinct()
    Group(album, if (artists.size == 1) artists[0] else res.getString(R.string.various_artists), list)
}.sortedWith(compareBy(collator) { it.name })

private fun artists(res: Resources, tracks: List<TrackEntity>) = tracks.groupBy { it.artist }.map { (artist, list) ->
    val albums = list.map { it.album }.distinct().size
    Group(artist, "${res.getQuantityString(R.plurals.tracks_count, list.size, list.size)} · ${res.getQuantityString(R.plurals.albums_count, albums, albums)}", list.sortedWith(compareBy(collator) { it.album }))
}.sortedWith(compareBy(collator) { it.name })

private enum class EditField { Artist, Album }

private data class EditTarget(val track: TrackEntity, val field: EditField)

private sealed interface NameTarget {
    data class New(val first: TrackEntity?) : NameTarget
    data class Rename(val playlist: PlaylistEntity) : NameTarget
}

@Composable
fun LibraryScreen(
    vm: LibraryViewModel = viewModel(),
    player: PlayerViewModel = viewModel(),
) {
    val res = LocalContext.current.resources
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val images by vm.images.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val playing by player.state.collectAsStateWithLifecycle()
    val currentId = playing.track?.id
    LaunchedEffect(message) {
        if (message != null) {
            delay(3_500)
            vm.clearMessage()
        }
    }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var openKind by rememberSaveable { mutableStateOf<String?>(null) }
    var openKey by rememberSaveable { mutableStateOf("") }

    var toDelete by remember { mutableStateOf<TrackEntity?>(null) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var coverTarget by remember { mutableStateOf<TrackEntity?>(null) }
    var detailForImage by remember { mutableStateOf<Group?>(null) }
    var addTarget by remember { mutableStateOf<TrackEntity?>(null) }
    var naming by remember { mutableStateOf<NameTarget?>(null) }
    var playlistToDelete by remember { mutableStateOf<PlaylistEntity?>(null) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = coverTarget
        if (uri != null && target != null) vm.setCover(target, uri) { player.onTrackChanged(it) }
        coverTarget = null
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val group = detailForImage
        if (uri != null && group != null) {
            when (openKind) {
                "album" -> vm.setAlbumCover(group.tracks, uri) { player.onTrackChanged(it) }
                "artist" -> vm.setImage("artist", openKey, group.name, uri)
                "playlist" -> vm.setImage("playlist", openKey, group.name, uri)
            }
        }
    }

    val bySha = remember(tracks) { tracks.associateBy { it.sha256 } }
    val openPlaylist = playlists.firstOrNull { openKind == "playlist" && it.id == openKey }
    val detail: Group? = when (openKind) {
        "album" -> albums(res, tracks).firstOrNull { it.name == openKey }
        "artist" -> artists(res, tracks).firstOrNull { it.name == openKey }?.copy(image = images["artist:$openKey"])
        "playlist" -> openPlaylist?.let { p ->
            val list = p.shas.mapNotNull { bySha[it] }
            Group(p.name, pluralStringResource(R.plurals.tracks_count, list.size, list.size), list, images["playlist:${p.id}"])
        }
        else -> null
    }
    detailForImage = detail
    val close = { openKind = null }
    BackHandler(enabled = detail != null, onBack = close)

    val rowActions = TrackActions(
        onCover = {
            coverTarget = it
            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onArtist = { editing = EditTarget(it, EditField.Artist) },
        onAlbum = { editing = EditTarget(it, EditField.Album) },
        onAddToPlaylist = { addTarget = it },
        onDelete = { toDelete = it },
        onRemoveFromPlaylist = openPlaylist?.let { p -> { t: TrackEntity -> vm.removeFromPlaylist(p, t) } },
    )

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = detail != null,
            transitionSpec = {
                val dir = if (targetState) 1 else -1
                (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { dir * it / 8 }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { -dir * it / 8 })
            },
            label = "detail",
        ) { showDetail ->
            if (showDetail && detail != null) {
                DetailPage(
                    group = detail,
                    round = openKind == "artist",
                    onBack = close,
                    onPlay = { list, i -> player.playQueue(list, i) },
                    currentId = currentId,
                    actions = rowActions,
                    onChangeImage = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    playlistMenu = openPlaylist?.let { p ->
                        {
                            PlaylistMenu(
                                onRename = { naming = NameTarget.Rename(p) },
                                onDelete = { playlistToDelete = p },
                            )
                        }
                    },
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    Text(
                        stringResource(R.string.tab_library),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Sections.forEachIndexed { i, label ->
                            FilterChip(selected = section == i, onClick = { section = i }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (tracks.isEmpty() && section != 3) {
                        Text(
                            stringResource(R.string.library_empty),
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        when (section) {
                            0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 92.dp)) {
                                items(tracks, key = { it.id }) { track ->
                                    TrackRow(
                                        track,
                                        track.id == currentId,
                                        Modifier.animateItem(),
                                        actions = rowActions,
                                        onClick = { player.playQueue(tracks, tracks.indexOf(track)) },
                                    )
                                }
                            }
                            1 -> GroupGrid(albums(res, tracks)) {
                                openKey = it.name
                                openKind = "album"
                            }
                            2 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 92.dp)) {
                                items(artists(res, tracks).map { it.copy(image = images["artist:${it.name}"]) }, key = { it.name }) { g ->
                                    GroupRow(g, round = true) {
                                        openKey = g.name
                                        openKind = "artist"
                                    }
                                }
                            }
                            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 92.dp)) {
                                item {
                                    ListItem(
                                        modifier = Modifier.clickable { naming = NameTarget.New(null) },
                                        leadingContent = {
                                            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                                                Icon(painterResource(R.drawable.ic_plus), contentDescription = null)
                                            }
                                        },
                                        headlineContent = { Text(stringResource(R.string.new_playlist)) },
                                    )
                                }
                                items(playlists, key = { it.id }) { p ->
                                    val list = p.shas.mapNotNull { bySha[it] }
                                    GroupRow(Group(p.name, pluralStringResource(R.plurals.tracks_count, list.size, list.size), list, images["playlist:${p.id}"]), round = false) {
                                        openKey = p.id
                                        openKind = "playlist"
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        var lastMessage by remember { mutableStateOf("") }
        if (message != null) lastMessage = message!!
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 92.dp).fillMaxWidth().clickable { vm.clearMessage() },
            ) {
                Text(lastMessage, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    editing?.let { target ->
        val isArtist = target.field == EditField.Artist
        TextDialog(
            title = if (isArtist) stringResource(R.string.edit_artist) else stringResource(R.string.edit_album),
            label = stringResource(if (isArtist) R.string.artist else R.string.album),
            initial = if (isArtist) target.track.artist else target.track.album,
            onDismiss = { editing = null },
            onSave = { value ->
                if (isArtist) vm.updateArtist(target.track, value) { player.onTrackChanged(it) }
                else vm.updateAlbum(target.track, value) { player.onTrackChanged(it) }
                editing = null
            },
        )
    }

    naming?.let { target ->
        TextDialog(
            title = if (target is NameTarget.Rename) stringResource(R.string.rename_playlist) else stringResource(R.string.new_playlist),
            label = stringResource(R.string.name),
            initial = (target as? NameTarget.Rename)?.playlist?.name ?: "",
            onDismiss = { naming = null },
            onSave = { name ->
                when (target) {
                    is NameTarget.New -> vm.createPlaylist(name, target.first)
                    is NameTarget.Rename -> vm.renamePlaylist(target.playlist, name)
                }
                naming = null
            },
        )
    }

    addTarget?.let { track ->
        AlertDialog(
            onDismissRequest = { addTarget = null },
            title = { Text(stringResource(R.string.add_to_playlist)) },
            text = {
                LazyColumn {
                    item {
                        ListItem(
                            modifier = Modifier.clickable {
                                naming = NameTarget.New(track)
                                addTarget = null
                            },
                            leadingContent = { Icon(painterResource(R.drawable.ic_plus), contentDescription = null) },
                            headlineContent = { Text(stringResource(R.string.new_playlist)) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    }
                    items(playlists, key = { it.id }) { p ->
                        ListItem(
                            modifier = Modifier.clickable {
                                vm.addToPlaylist(p, track)
                                addTarget = null
                            },
                            headlineContent = { Text(p.name) },
                            supportingContent = { Text(pluralStringResource(R.plurals.tracks_count, p.shas.size, p.shas.size)) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    playlistToDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            title = { Text(stringResource(R.string.delete_playlist_question, p.name)) },
            text = { Text(stringResource(R.string.delete_playlist_text)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePlaylist(p)
                    playlistToDelete = null
                    close()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { playlistToDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    toDelete?.let { track ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_track_question)) },
            text = {
                Text(stringResource(R.string.delete_track_text, track.title))
            },
            confirmButton = {
                TextButton(onClick = {
                    player.onTrackDeleted(track.id)
                    vm.delete(track)
                    toDelete = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private class TrackActions(
    val onCover: (TrackEntity) -> Unit,
    val onArtist: (TrackEntity) -> Unit,
    val onAlbum: (TrackEntity) -> Unit,
    val onAddToPlaylist: (TrackEntity) -> Unit,
    val onDelete: (TrackEntity) -> Unit,
    val onRemoveFromPlaylist: ((TrackEntity) -> Unit)?,
)

@Composable
private fun TrackRow(
    track: TrackEntity,
    current: Boolean,
    modifier: Modifier = Modifier,
    actions: TrackActions,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        leadingContent = { CoverImage(track.coverPath, 52.dp, corner = 8.dp) },
        headlineContent = {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            Text(
                "${track.artist} · ${track.album}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { TrackMenu(track, actions) },
    )
}

@Composable
private fun TrackMenu(track: TrackEntity, actions: TrackActions) {
    var open by remember { mutableStateOf(false) }
    val entries = buildList {
        add(stringResource(R.string.add_to_playlist) to actions.onAddToPlaylist)
        actions.onRemoveFromPlaylist?.let { add(stringResource(R.string.remove_from_playlist) to it) }
        add(stringResource(R.string.change_cover) to actions.onCover)
        add(stringResource(R.string.change_artist) to actions.onArtist)
        add(stringResource(R.string.change_album) to actions.onAlbum)
        add(stringResource(R.string.delete) to actions.onDelete)
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_ellipsis_vertical), contentDescription = stringResource(R.string.options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    action(track)
                })
            }
        }
    }
}

@Composable
private fun PlaylistMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_ellipsis_vertical), contentDescription = stringResource(R.string.playlist_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { open = false; onRename() })
            DropdownMenuItem(text = { Text(stringResource(R.string.delete_playlist)) }, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
private fun GroupRow(group: Group, round: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { GroupCover(group.cover, 56.dp, round) },
        headlineContent = { Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(group.subtitle, maxLines = 1) },
    )
}

@Composable
private fun GroupCover(path: String?, size: Dp, round: Boolean) {
    if (round) CoverImage(path, size, Modifier.clip(CircleShape), corner = size / 2)
    else CoverImage(path, size, corner = 10.dp)
}

@Composable
private fun GroupGrid(groups: List<Group>, onOpen: (Group) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 100.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(groups, key = { it.name }) { g ->
            Column(Modifier.clip(MaterialTheme.shapes.medium).clickable { onOpen(g) }) {
                BoxWithConstraints(Modifier.fillMaxWidth()) { CoverImage(g.cover, maxWidth, corner = 12.dp) }
                Text(
                    g.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                )
                Text(
                    g.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun DetailPage(
    group: Group,
    round: Boolean,
    onBack: () -> Unit,
    onPlay: (List<TrackEntity>, Int) -> Unit,
    currentId: Long?,
    actions: TrackActions,
    onChangeImage: () -> Unit,
    playlistMenu: (@Composable () -> Unit)?,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 92.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = stringResource(R.string.back)) }
                    Spacer(Modifier.weight(1f))
                    playlistMenu?.invoke()
                }
                Box(Modifier.clip(if (round) CircleShape else RoundedCornerShape(10.dp)).clickable(onClick = onChangeImage)) {
                    GroupCover(group.cover, 180.dp, round)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(if (round) 14.dp else 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_pencil), contentDescription = stringResource(R.string.change_image), modifier = Modifier.padding(8.dp).size(18.dp))
                    }
                }
                Text(
                    group.name,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 16.dp, start = 24.dp, end = 24.dp),
                )
                Text(group.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { onPlay(group.tracks, 0) }, enabled = group.tracks.isNotEmpty()) {
                        Icon(painterResource(R.drawable.ic_play), contentDescription = null)
                        Text(stringResource(R.string.play), Modifier.padding(start = 6.dp))
                    }
                    FilledTonalButton(onClick = { onPlay(group.tracks.shuffled(), 0) }, enabled = group.tracks.isNotEmpty()) {
                        Text(stringResource(R.string.shuffle))
                    }
                }
            }
        }
        if (group.tracks.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.playlist_empty),
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(group.tracks.size) { i ->
            val t = group.tracks[i]
            TrackRow(t, t.id == currentId, actions = actions, onClick = { onPlay(group.tracks, i) })
        }
    }
}

@Composable
private fun TextDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(100) },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
