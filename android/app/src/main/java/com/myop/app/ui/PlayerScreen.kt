package com.myop.app.ui

import androidx.compose.ui.res.painterResource
import com.myop.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material3.Icon
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myop.app.PlayerViewModel
import com.myop.app.RepeatMode
import kotlin.math.abs

private const val SWIPE_RIGHT_IS_NEXT = true

private fun formatTime(ms: Int): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun Modifier.entrance(visible: Boolean, order: Int): Modifier {
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 480, delayMillis = 140 + order * 70, easing = FastOutSlowInEasing),
        label = "entrance",
    )
    return graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 28.dp.toPx()
    }
}

@Composable
fun PlayerScreen(vm: PlayerViewModel, onClose: () -> Unit, corner: Dp = 0.dp) {
    val state by vm.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    val track = state.track
    if (track == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    var entered by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val duration = state.durationMs.coerceAtLeast(1).toFloat()
    val position = state.positionMs.toFloat().coerceIn(0f, duration)
    val animatedPosition = remember { Animatable(0f) }
    LaunchedEffect(state.positionMs) {
        if (abs(position - animatedPosition.value) > 1200f || !state.playing) {
            animatedPosition.snapTo(position)
        } else {
            animatedPosition.animateTo(position, tween(400, easing = LinearEasing))
        }
    }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val shown = (if (dragging) dragValue else animatedPosition.value).coerceIn(0f, duration)
    val queueState by vm.queueState.collectAsStateWithLifecycle()
    val tracks = queueState.tracks
    val pagerState = rememberPagerState(
        initialPage = queueState.index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0)),
    ) { tracks.size }

    LaunchedEffect(queueState.index, tracks.size) {
        val target = queueState.index
        if (target in tracks.indices && pagerState.settledPage != target) {
            if (abs(pagerState.settledPage - target) <= 1) pagerState.animateScrollToPage(target)
            else pagerState.scrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != vm.queueState.value.index) vm.playIndex(page)
        }
    }

    val drift = rememberInfiniteTransition(label = "drift").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(26_000, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "drift",
    )

    Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(corner)) {
        Box(Modifier.fillMaxSize()) {
            Crossfade(
                targetState = track.coverPath,
                animationSpec = tween(700),
                label = "background",
            ) { path ->
                val backgroundCover = rememberCoverBitmap(path, 256)
                if (backgroundCover != null) {
                    Box(Modifier.fillMaxSize()) {
                        Image(
                            bitmap = backgroundCover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.6f) }),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val t = drift.value
                                    scaleX = 1.4f + 0.12f * t
                                    scaleY = 1.4f + 0.12f * t
                                    rotationZ = -5f + 10f * t
                                    translationX = (t - 0.5f) * 40.dp.toPx()
                                }
                                .blur(72.dp, BlurredEdgeTreatment.Rectangle),
                        )
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.30f),
                                    0.45f to Color.Black.copy(alpha = 0.42f),
                                    1f to Color.Black.copy(alpha = 0.82f),
                                ),
                            ),
                        )
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth().entrance(entered, 0),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_chevron_down), contentDescription = stringResource(R.string.close_player)) }
                }

                Spacer(Modifier.height(8.dp))

                BoxWithConstraints(Modifier.fillMaxWidth().entrance(entered, 1), contentAlignment = Alignment.Center) {
                    val coverSide = minOf(maxWidth, 340.dp)
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = (maxWidth - coverSide) / 2),
                        pageSize = PageSize.Fixed(coverSide),
                        pageSpacing = 20.dp,
                        reverseLayout = SWIPE_RIGHT_IS_NEXT,
                        key = { tracks.getOrNull(it)?.id ?: it },
                    ) { page ->
                        val pageTrack = tracks.getOrNull(page) ?: return@HorizontalPager
                        val distance = abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, 1f)
                        Box(
                            Modifier.graphicsLayer {
                                val scale = lerp(1f, 0.85f, distance)
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(1f, 0.5f, distance)
                            },
                        ) {
                            CoverImage(pageTrack.coverPath, coverSide, corner = 12.dp)
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                AnimatedContent(
                    targetState = track.title to track.artist,
                    modifier = Modifier.entrance(entered, 2),
                    transitionSpec = {
                        fadeIn(tween(350, delayMillis = 120)) togetherWith fadeOut(tween(200))
                    },
                    label = "titles",
                ) { (title, artist) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            artist,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                Row(
                    Modifier.fillMaxWidth().entrance(entered, 3),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) {
                        Icon(painterResource(R.drawable.ic_skip_back_lg), contentDescription = stringResource(R.string.previous), modifier = Modifier.size(36.dp))
                    }
                    FilledIconButton(onClick = { vm.toggle() }, modifier = Modifier.size(72.dp)) {
                        AnimatedContent(
                            targetState = state.playing,
                            transitionSpec = {
                                (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.5f)) togetherWith
                                    (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.5f))
                            },
                            label = "playPause",
                        ) { playing ->
                            Icon(painterResource(if (playing) R.drawable.ic_pause_lg else R.drawable.ic_play_lg),
                                contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = { vm.next() },
                        enabled = state.hasNext,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_skip_forward_lg), contentDescription = stringResource(R.string.next), modifier = Modifier.size(36.dp))
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    Modifier.fillMaxWidth().entrance(entered, 3),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val active = MaterialTheme.colorScheme.primary
                    val idle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    IconButton(onClick = { vm.toggleShuffle() }) {
                        Icon(painterResource(R.drawable.ic_shuffle), contentDescription = stringResource(R.string.shuffle), tint = if (state.shuffle) active else idle)
                    }
                    IconButton(onClick = { vm.cycleRepeat() }) {
                        Icon(painterResource(if (state.repeat == RepeatMode.One) R.drawable.ic_repeat_1 else R.drawable.ic_repeat),
                            contentDescription = stringResource(R.string.repeat),
                            tint = if (state.repeat == RepeatMode.Off) idle else active,
                        )
                    }
                    IconButton(onClick = { showQueue = true }) {
                        Icon(painterResource(R.drawable.ic_list_music), contentDescription = stringResource(R.string.queue), tint = idle)
                    }
                }

                Spacer(Modifier.height(16.dp))

                Column(Modifier.fillMaxWidth().entrance(entered, 4)) {
                    Slider(
                        value = shown,
                        onValueChange = {
                            dragging = true
                            dragValue = it
                        },
                        onValueChangeFinished = {
                            vm.seekTo(dragValue.toInt())
                            dragging = false
                        },
                        valueRange = 0f..duration,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(shown.toInt()), style = MaterialTheme.typography.bodySmall)
                        Text(formatTime(state.durationMs), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            QueueOverlay(visible = showQueue, vm = vm, onClose = { showQueue = false })
        }
    }
}

@Composable
private fun QueueOverlay(visible: Boolean, vm: PlayerViewModel, onClose: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(350, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(250)),
        exit = slideOutVertically(tween(300)) { it } + fadeOut(tween(200)),
    ) {
        val queueState by vm.queueState.collectAsStateWithLifecycle()
        BackHandler(onBack = onClose)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background.copy(alpha = 0.97f)) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.play_queue), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    itemsIndexed(queueState.order, key = { _, index -> index }) { position, index ->
                        val track = queueState.tracks.getOrNull(index) ?: return@itemsIndexed
                        ListItem(
                            modifier = Modifier.clickable { vm.playIndex(index) },
                            overlineContent = if (position <= 1) {
                                { Text(stringResource(if (position == 0) R.string.now_playing else R.string.up_next)) }
                            } else {
                                null
                            },
                            leadingContent = { CoverImage(track.coverPath, 48.dp) },
                            headlineContent = {
                                Text(
                                    track.title,
                                    maxLines = 1,
                                    color = if (position == 0) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                )
                            },
                            supportingContent = { Text(track.artist, maxLines = 1) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}
