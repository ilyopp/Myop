package com.myop.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
fun MyopTheme(accent: Int? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val animatedAccent by animateColorAsState(
        targetValue = if (accent != null) Color(accent) else Color.Gray,
        animationSpec = tween(durationMillis = 700),
        label = "accent",
    )
    MaterialTheme(
        colorScheme = if (accent != null) schemeFromSeed(animatedAccent) else dynamicDarkColorScheme(context),
        content = content,
    )
}
