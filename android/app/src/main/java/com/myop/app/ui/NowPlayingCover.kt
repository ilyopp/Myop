package com.myop.app.ui

import androidx.compose.ui.res.painterResource
import com.myop.app.R
import androidx.compose.ui.res.stringResource
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlinx.coroutines.withTimeoutOrNull
import com.myop.app.RepeatMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myop.app.PlayerViewModel
import com.myop.app.QueueUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CoverSize = 88.dp
private val StripHeight = CoverSize + 16.dp
private const val PENDING_MS = 1_500L

@Composable
fun NowPlayingCover(vm: PlayerViewModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val queueState by vm.queueState.collectAsStateWithLifecycle()

    var displayedQueue by remember { mutableStateOf(queueState) }
    LaunchedEffect(queueState) { if (queueState.tracks.isNotEmpty()) displayedQueue = queueState }

    val playScale by animateFloatAsState(
        targetValue = if (state.playing) 1f else 0.9f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "playScale",
    )

    AnimatedVisibility(
        visible = state.track != null,
        modifier = modifier.fillMaxWidth().offset(y = StripHeight / 2),
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        ) { it } + fadeIn(tween(250)) + scaleIn(initialScale = 0.6f),
        exit = slideOutVertically(animationSpec = tween(300)) { it } + fadeOut(tween(200)) + scaleOut(targetScale = 0.6f),
    ) {
        if (displayedQueue.tracks.isNotEmpty()) {
            key(displayedQueue.tracks.map { it.id }) {
                CoverCarousel(vm, displayedQueue, state.playing, state.shuffle, state.repeat, { playScale }, onOpen)
            }
        }
    }
}

@Composable
private fun CoverCarousel(
    vm: PlayerViewModel,
    queue: QueueUiState,
    playing: Boolean,
    shuffle: Boolean,
    repeat: RepeatMode,
    playScale: () -> Float,
    onOpen: () -> Unit,
) {
    val tracks = queue.tracks
    val sequence = queue.sequence.takeIf { it.size == tracks.size } ?: tracks.indices.toList()
    val target = sequence.indexOf(queue.index).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = target) { sequence.size }
    val currentSequence by rememberUpdatedState(sequence)
    val currentTarget by rememberUpdatedState(target)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dragged by pagerState.interactionSource.collectIsDraggedAsState()
    var requested by remember { mutableStateOf<Int?>(null) }
    var requestedAt by remember { mutableLongStateOf(0L) }
    var menuOpen by remember { mutableStateOf(false) }
    var hovered by remember { mutableStateOf<Int?>(null) }
    val actions = listOf(
        QuickAction(R.drawable.ic_shuffle, stringResource(R.string.shuffle), shuffle) { vm.toggleShuffle() },
        QuickAction(R.drawable.ic_skip_back, stringResource(R.string.previous)) { vm.previous() },
        QuickAction(if (playing) R.drawable.ic_pause else R.drawable.ic_play, stringResource(if (playing) R.string.pause else R.string.play)) { vm.toggle() },
        QuickAction(R.drawable.ic_skip_forward, stringResource(R.string.next)) { vm.next() },
        QuickAction(if (repeat == RepeatMode.One) R.drawable.ic_repeat_1 else R.drawable.ic_repeat, stringResource(R.string.repeat), repeat != RepeatMode.Off) { vm.cycleRepeat() },
    )
    val currentActions by rememberUpdatedState(actions)
    val centerTrack = tracks.getOrNull(sequence.getOrNull(pagerState.currentPage) ?: -1)

    LaunchedEffect(target, sequence) {
        val pending = requested
        if (pending != null && pending != queue.index && SystemClock.uptimeMillis() - requestedAt < PENDING_MS) {
            return@LaunchedEffect
        }
        requested = null
        snapshotFlow { pagerState.isScrollInProgress }.first { !it }
        if (pagerState.currentPage != target) {
            if (abs(pagerState.currentPage - target) <= 3) {
                pagerState.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
            } else {
                pagerState.scrollToPage(target)
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .filter { (scrolling, _) -> !scrolling }
            .map { it.second }
            .distinctUntilChanged()
            .collect { page ->
                val media = currentSequence.getOrNull(page) ?: return@collect
                if (media != vm.queueState.value.index) {
                    requested = media
                    requestedAt = SystemClock.uptimeMillis()
                    vm.playIndex(media)
                    scope.launch {
                        delay(PENDING_MS)
                        if (requested == media && vm.queueState.value.index != media && !pagerState.isScrollInProgress) {
                            requested = null
                            pagerState.animateScrollToPage(currentTarget)
                        }
                    }
                }
            }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect {
            if (pagerState.isScrollInProgress) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val localDensity = LocalDensity.current
    val radiusPx = with(localDensity) { MenuRadius.toPx() }
    val hitPx = with(localDensity) { (MenuButton * 0.75f).toPx() }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    AnimatedContent(
        targetState = centerTrack?.title.takeUnless { menuOpen },
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
        label = "title",
    ) { title ->
        if (title != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                modifier = Modifier.padding(bottom = 2.dp).widthIn(max = 240.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        } else {
            Spacer(Modifier.height(22.dp))
        }
    }
    Box(Modifier.fillMaxWidth().height(StripHeight)) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(StripHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, 0.2f to Color.Black, 0.8f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(StripHeight),
            contentPadding = PaddingValues(horizontal = (maxWidth - CoverSize) / 2),
            pageSize = PageSize.Fixed(CoverSize),
            pageSpacing = 10.dp,
            beyondViewportPageCount = 3,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(6),
                snapAnimationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            ),
            verticalAlignment = Alignment.CenterVertically,
            key = { page -> "$page:${tracks.getOrNull(sequence.getOrNull(page) ?: -1)?.id}" },
        ) { page ->
            val track = tracks.getOrNull(sequence.getOrNull(page) ?: -1) ?: return@HorizontalPager
            Box(
                Modifier
                    .graphicsLayer {
                        val offset = pageOffset(pagerState, page)
                        val near = abs(offset).coerceAtMost(1f)
                        val scale = lerp(1f, 0.74f, near) * lerp(playScale(), 1f, near)
                        scaleX = scale
                        scaleY = scale
                        rotationY = offset.coerceIn(-1.5f, 1.5f) * -22f
                        cameraDistance = 14f * density
                        translationY = near * 6.dp.toPx()
                        alpha = 1f - 0.35f * (abs(offset) - 1f).coerceIn(0f, 1f)
                    }
                    .shadow(if (dragged) 4.dp else 8.dp, shape)
                    .clip(shape)
                    .pointerInput(page) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var up: PointerInputChange? = null
                            val waited = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                up = waitForUpOrCancellation()
                            }
                            if (waited != null) {
                                up?.let {
                                    it.consume()
                                    if (page == pagerState.currentPage && !pagerState.isScrollInProgress) onOpen()
                                    else scope.launch { pagerState.animateScrollToPage(page) }
                                }
                                return@awaitEachGesture
                            }
                            if (page != pagerState.currentPage || pagerState.isScrollInProgress) return@awaitEachGesture
                            val center = Offset(size.width / 2f, size.height / 2f)
                            menuOpen = true
                            hovered = null
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                val target = menuSlot(change.position - center, currentActions.size, radiusPx, hitPx)
                                if (target != hovered) {
                                    hovered = target
                                    if (target != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                                if (!change.pressed) break
                            }
                            hovered?.let { currentActions.getOrNull(it)?.run() }
                            } finally {
                                hovered = null
                                menuOpen = false
                            }
                        }
                    },
            ) {
                CoverImage(track.coverPath, CoverSize, corner = 16.dp)
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = abs(pageOffset(pagerState, page)).coerceAtMost(1f) * 0.5f }
                        .background(Color.Black),
                )
            }
        }
    }
    QuickMenu(menuOpen, actions, hovered, Modifier.align(Alignment.Center))
    }
    }
}

private data class QuickAction(val icon: Int, val label: String, val active: Boolean = false, val run: () -> Unit)

private val MenuRadius = 118.dp
private val MenuButton = 54.dp

private fun slotAngle(i: Int, count: Int): Double = Math.toRadians(160.0 - 140.0 * i / (count - 1))

private fun menuSlot(delta: Offset, count: Int, radius: Float, hit: Float): Int? =
    (0 until count).minByOrNull { i ->
        val a = slotAngle(i, count)
        (delta - Offset((radius * cos(a)).toFloat(), (-radius * sin(a)).toFloat())).getDistance()
    }?.takeIf { i ->
        val a = slotAngle(i, count)
        (delta - Offset((radius * cos(a)).toFloat(), (-radius * sin(a)).toFloat())).getDistance() < hit
    }

@Composable
private fun QuickMenu(open: Boolean, actions: List<QuickAction>, hovered: Int?, modifier: Modifier) {
    val progress by animateFloatAsState(
        if (open) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "menu",
    )
    if (progress <= 0.01f && !open) return
    val halo = MaterialTheme.colorScheme.background
    Box(modifier.size(1.dp)) {
        Box(
            Modifier
                .align(Alignment.Center)
                .wrapContentSize(unbounded = true)
                .size(MenuRadius * 2 + MenuButton * 3.4f)
                .graphicsLayer {
                    scaleX = progress.coerceIn(0f, 1f)
                    scaleY = progress.coerceIn(0f, 1f)
                    alpha = progress.coerceIn(0f, 1f)
                }
                .background(Brush.radialGradient(0f to halo.copy(alpha = 0.96f), 0.7f to halo.copy(alpha = 0.88f), 1f to Color.Transparent)),
        )
        hovered?.let { i ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                modifier = Modifier
                    .align(Alignment.Center)
                    .wrapContentSize(unbounded = true)
                    .offset { IntOffset(0, (-(MenuRadius + MenuButton * 0.95f)).roundToPx()) },
            ) {
                Text(
                    actions[i].label,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        actions.forEachIndexed { i, action ->
            val focus by animateFloatAsState(if (hovered == i) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "focus$i")
            val a = slotAngle(i, actions.size)
            val stagger = (progress * 1.25f - 0.06f * i).coerceIn(0f, 1f)
            Surface(
                shape = CircleShape,
                color = lerpColor(
                    if (action.active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    MaterialTheme.colorScheme.primary,
                    focus,
                ),
                contentColor = lerpColor(
                    if (action.active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    MaterialTheme.colorScheme.onPrimary,
                    focus,
                ),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .wrapContentSize(unbounded = true)
                    .offset {
                        val r = MenuRadius.toPx() * stagger
                        IntOffset((r * cos(a)).roundToInt(), (-r * sin(a)).roundToInt())
                    }
                    .graphicsLayer {
                        val scale = stagger * (1f + 0.22f * focus)
                        scaleX = scale
                        scaleY = scale
                        alpha = stagger
                    }
                    .size(MenuButton),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(action.icon), contentDescription = action.label, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

private fun pageOffset(state: PagerState, page: Int): Float =
    (page - state.currentPage) - state.currentPageOffsetFraction
