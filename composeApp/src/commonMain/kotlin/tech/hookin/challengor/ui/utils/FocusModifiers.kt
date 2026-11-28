package tech.hookin.challengor.ui.utils

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager

/** Where the text fields inside a [ClearFocusOnTapOutside] currently are, in window coordinates. */
class TextFieldAreas {
    internal val areas = mutableMapOf<Any, Rect>()
    internal var root: LayoutCoordinates? = null
}

val LocalTextFieldAreas = staticCompositionLocalOf<TextFieldAreas?> { null }

/**
 * Clears focus (and so closes the keyboard) on every tap inside [content] that doesn't land on a
 * text field marked with [keepsFocusOnTap]. Taps on buttons, cards or empty space all count.
 * Only watches the pointer, never consumes it, so clicks, scrolling and swipes keep working.
 */
@Composable
fun ClearFocusOnTapOutside(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val focusManager = LocalFocusManager.current
    val fields = remember { TextFieldAreas() }
    Box(
        modifier
            .onGloballyPositioned { fields.root = it }
            .pointerInput(fields) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        // A drag (scroll, swipe) isn't a tap.
                        if ((change.position - down.position).getDistance() > slop) return@awaitEachGesture
                        if (!change.pressed) break
                    }
                    val root = fields.root ?: return@awaitEachGesture
                    val tap = root.localToWindow(down.position)
                    if (fields.areas.values.none { it.contains(tap) }) focusManager.clearFocus()
                }
            },
    ) {
        CompositionLocalProvider(LocalTextFieldAreas provides fields, content = content)
    }
}

/** Marks a text field so tapping it doesn't clear focus in the surrounding [ClearFocusOnTapOutside]. */
fun Modifier.keepsFocusOnTap(): Modifier = composed {
    val fields = LocalTextFieldAreas.current ?: return@composed Modifier
    val key = remember { Any() }
    DisposableEffect(fields) { onDispose { fields.areas.remove(key) } }
    Modifier.onGloballyPositioned { fields.areas[key] = it.boundsInWindow() }
}
