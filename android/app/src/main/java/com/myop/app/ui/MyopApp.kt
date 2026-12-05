package com.myop.app.ui

import androidx.compose.ui.res.painterResource
import com.myop.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myop.app.PlayerViewModel

@Composable
fun MyopApp() {
    val player: PlayerViewModel = viewModel()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    val items = listOf(
        stringResource(R.string.tab_library) to R.drawable.ic_house,
        stringResource(R.string.tab_search) to R.drawable.ic_search,
        stringResource(R.string.tab_import) to R.drawable.ic_plus,
        stringResource(R.string.tab_settings) to R.drawable.ic_settings,
    )

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    items.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(painterResource(icon), contentDescription = label) },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                PlayerErrorBar(player)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = tab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            (
                                fadeIn(tween(280, delayMillis = 60)) +
                                    slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> direction * w / 10 }
                                ) togetherWith (
                                fadeOut(tween(160)) +
                                    slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { w -> -direction * w / 10 }
                                )
                        },
                        label = "tabs",
                    ) { currentTab ->
                        when (currentTab) {
                            0 -> LibraryScreen()
                            1 -> SearchScreen()
                            2 -> ImportScreen()
                            else -> SettingsScreen()
                        }
                    }
                    NowPlayingCover(
                        vm = player,
                        onOpen = { playerOpen = true },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        val growOrigin = TransformOrigin(0.5f, 0.92f)
        AnimatedVisibility(
            visible = playerOpen,
            enter = fadeIn(tween(250)) + scaleIn(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.25f,
                transformOrigin = growOrigin,
            ),
            exit = fadeOut(tween(250)) + scaleOut(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                targetScale = 0.25f,
                transformOrigin = growOrigin,
            ),
        ) {
            val corner by transition.animateDp(label = "corner") { enterExit ->
                if (enterExit == EnterExitState.Visible) 0.dp else 40.dp
            }
            PlayerScreen(player, onClose = { playerOpen = false }, corner = corner)
        }
    }
}

@Composable
private fun PlayerErrorBar(player: PlayerViewModel) {
    val state by player.state.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = state.error != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth().clickable { player.clearError() },
        ) {
            Text(
                stringResource(R.string.tap_to_close, state.error ?: ""),
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
