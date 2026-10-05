package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Width classes (same breakpoints as Material): phones, tablets/landscape phones, large tablets. */
enum class WindowWidth { Compact, Medium, Expanded }

fun windowWidthOf(widthDp: Int): WindowWidth = when {
    widthDp < 600 -> WindowWidth.Compact
    widthDp < 840 -> WindowWidth.Medium
    else -> WindowWidth.Expanded
}

@Composable
fun rememberWindowWidth(): WindowWidth = windowWidthOf(LocalConfiguration.current.screenWidthDp)

/** True from Medium up: the layout may use a side rail and several columns. */
val WindowWidth.isWide: Boolean get() = this != WindowWidth.Compact

val ContentMaxWidthNarrow = 840.dp
val ContentMaxWidthWide = 1200.dp

/** Centres [content] and never lets it grow wider than [max], so lists and forms do not stretch on tablets. */
@Composable
fun CenteredContent(max: Dp = ContentMaxWidthNarrow, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxHeight().widthIn(max = max).fillMaxWidth()) { content() }
    }
}
