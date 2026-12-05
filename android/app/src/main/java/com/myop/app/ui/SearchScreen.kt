package com.myop.app.ui

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import com.myop.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myop.app.PlayerViewModel
import com.myop.app.SearchViewModel

@Composable
fun SearchScreen(
    vm: SearchViewModel = viewModel(),
    player: PlayerViewModel = viewModel(),
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (vm.query.value.isEmpty()) runCatching { focusRequester.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { vm.setQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { vm.setQuery("") }) {
                        Icon(painterResource(R.drawable.ic_x), contentDescription = stringResource(R.string.clear_search))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focusManager.clearFocus()
                vm.searchOnline()
            }),
        )

        if (query.isBlank()) {
            Text(
                if (total == 0) stringResource(R.string.library_empty_search)
                else stringResource(R.string.search_intro, pluralStringResource(R.plurals.tracks_count, total, total)),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "local") {
                Text(
                    if (results.isEmpty()) stringResource(R.string.nothing_in_library, query.trim()) else stringResource(R.string.library_count, results.size),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            items(results, key = { it.id }) { track ->
                ListItem(
                    modifier = Modifier.animateItem().clickable {
                        focusManager.clearFocus()
                        player.playQueue(results, results.indexOfFirst { it.id == track.id })
                    },
                    leadingContent = { CoverImage(track.coverPath, 56.dp) },
                    headlineContent = { Text(track.title, maxLines = 1) },
                    supportingContent = {
                        Text(
                            "${track.artist} · ${track.album}",
                            maxLines = 1,
                        )
                    },
                )
            }
            item(key = "online") {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 4.dp)) {
                    Text(stringResource(R.string.online), style = MaterialTheme.typography.titleMedium)
                    when {
                        online.loading -> {
                            Text(stringResource(R.string.searching), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        online.query.isEmpty() -> FilledTonalButton(
                            onClick = {
                                focusManager.clearFocus()
                                vm.searchOnline()
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_globe), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.search_online_for, query.trim().take(40)), maxLines = 1)
                        }
                    }
                    online.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            items(online.results, key = { "web:" + it.url }) { result ->
                val adding = result.url in online.adding
                val added = result.url in online.added
                val listening = online.previewing == result.url
                ListItem(
                    modifier = Modifier.animateItem().clickable(onClickLabel = stringResource(if (listening) R.string.stop_preview else R.string.preview)) {
                        focusManager.clearFocus()
                        vm.togglePreview(result)
                    },
                    leadingContent = {
                        Box(contentAlignment = Alignment.Center) {
                            WebCover(result.thumbnail, 56.dp)
                            Surface(shape = CircleShape, color = Color.Black.copy(alpha = if (listening) 0.6f else 0.35f)) {
                                when {
                                    listening && online.previewLoading -> CircularProgressIndicator(
                                        Modifier.padding(6.dp).size(20.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                    )
                                    else -> Icon(painterResource(if (listening) R.drawable.ic_square else R.drawable.ic_play),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.padding(4.dp).size(24.dp),
                                    )
                                }
                            }
                        }
                    },
                    headlineContent = {
                        Text(result.title, maxLines = 2, color = if (listening) MaterialTheme.colorScheme.primary else Color.Unspecified)
                    },
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                result.artist.ifEmpty { stringResource(R.string.unknown_artist) },
                                result.durationMs.takeIf { it > 0 }?.let { duration(it) },
                                sourceName(result.source),
                            ).joinToString(" · "),
                            maxLines = 1,
                        )
                    },
                    trailingContent = {
                        when {
                            adding -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            added -> Icon(painterResource(R.drawable.ic_circle_check), contentDescription = stringResource(R.string.added), tint = MaterialTheme.colorScheme.primary)
                            else -> IconButton(onClick = { vm.add(result) }) {
                                Icon(painterResource(R.drawable.ic_list_plus), contentDescription = stringResource(R.string.add_to_library))
                            }
                        }
                    },
                )
            }
        }
    }
}

private fun duration(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}

private fun sourceName(source: String): String? = when (source) {
    "youtube" -> "YouTube"
    "soundcloud" -> "SoundCloud"
    else -> null
}
