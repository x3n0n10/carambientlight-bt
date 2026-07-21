package dev.x3n0n10.carambientlight.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Comfortably fits every control this app has without stretching sliders/colour
 *  swatches edge-to-edge on an unusually wide/short screen (e.g. a fixed car head unit). */
private val MAX_CONTENT_WIDTH = 520.dp

/**
 * Centers [content] in a column whose width never exceeds [MAX_CONTENT_WIDTH]. A no-op on
 * ordinary portrait phone/tablet layouts narrower than the cap.
 *
 * When [scrollable] is true, the vertical-scroll gesture is attached to the *outer*,
 * full-width container - so on a screen wide enough for the cap to kick in, dragging
 * anywhere in the empty margin beside the content scrolls it too, not just drags started
 * directly over it.
 */
@Composable
fun ResponsiveContent(
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    content: @Composable () -> Unit,
) {
    val outerModifier = if (scrollable) {
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
    } else {
        modifier.fillMaxSize()
    }
    Box(modifier = outerModifier, contentAlignment = Alignment.TopCenter) {
        val innerModifier = Modifier.widthIn(max = MAX_CONTENT_WIDTH).let {
            if (scrollable) it else it.fillMaxSize()
        }
        Box(modifier = innerModifier) {
            content()
        }
    }
}
