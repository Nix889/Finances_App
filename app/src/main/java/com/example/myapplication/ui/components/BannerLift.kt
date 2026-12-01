package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where the app-wide banner (the "Saved · Undo" message) may sit. By default it floats above a floating action
 * button; a screen with its own controls along the bottom reports them so the banner stays above them.
 */
class BannerLift {
    /** Top edge, in window coordinates, of the controls along the bottom of the screen; null when there are none. */
    var controlsTop by mutableStateOf<Float?>(null)

    /** Width kept free at one side (a side panel with buttons); [reservedAtEnd] says which side. */
    var reservedSide by mutableStateOf(0.dp)
    var reservedAtEnd by mutableStateOf(true)
}

val LocalBannerLift = staticCompositionLocalOf { BannerLift() }

/** Marks this as the controls along the bottom of the screen: the banner is shown above them. */
@Composable
fun Modifier.bannerStaysAbove(): Modifier {
    val lift = LocalBannerLift.current
    DisposableEffect(lift) { onDispose { lift.controlsTop = null } }
    return onGloballyPositioned { lift.controlsTop = it.boundsInWindow().top }
}

/** Keeps the banner clear of a side panel of [width] for as long as this is composed. */
@Composable
fun ReserveBannerSide(width: Dp, atEnd: Boolean) {
    val lift = LocalBannerLift.current
    DisposableEffect(lift, width, atEnd) {
        lift.reservedSide = width
        lift.reservedAtEnd = atEnd
        onDispose { lift.reservedSide = 0.dp }
    }
}

/** A banner that goes away when swiped sideways. */
@Composable
fun SwipeableBanner(data: SnackbarData, modifier: Modifier = Modifier) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.Settled) {
                false
            } else {
                data.dismiss()
                true
            }
        }
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = {},
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp)
    ) {
        Snackbar(data)
    }
}
