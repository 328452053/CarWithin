package com.example.carwithin

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

enum class PreviewSlotKind { Home, Fullscreen }

/**
 * Geometry of the placeholder that currently hosts the live preview. The single [PreviewView] is
 * owned at the Activity root so its Surface (and the MediaCodec attached to it) survives navigation
 * between the home preview card, fullscreen and PiP.
 */
data class PreviewSlot(
    val token: Any,
    val kind: PreviewSlotKind,
    val bounds: Rect,
    val radius: Dp,
    val border: Color?,
    val active: Boolean,
    val present: Boolean,
    val viewport: Rect?,
)

@Stable
class PreviewHostState {
    var slot by mutableStateOf<PreviewSlot?>(null)
        private set
    var rootOrigin by mutableStateOf(Offset.Zero)
        private set
    var homeViewport by mutableStateOf<Rect?>(null)
        private set

    fun register(slot: PreviewSlot) {
        this.slot = if (slot.kind == PreviewSlotKind.Home) {
            slot.copy(viewport = homeViewport)
        } else {
            slot
        }
    }

    /** Placeholder still composed but should not sit above content (e.g. while waiting for a frame). */
    fun detach(token: Any) {
        val current = slot ?: return
        if (current.token !== token) return
        slot = current.copy(active = false, present = false)
    }

    fun updateRootOrigin(origin: Offset) {
        if (rootOrigin != origin) rootOrigin = origin
    }

    fun updateHomeViewport(rect: Rect?) {
        homeViewport = rect
        val current = slot ?: return
        if (current.kind == PreviewSlotKind.Home) slot = current.copy(viewport = rect)
    }
}

/** Placeholder that reserves the on-screen area for the shared preview and reports its geometry. */
@Composable
fun PreviewSlotBox(
    host: PreviewHostState,
    kind: PreviewSlotKind,
    active: Boolean,
    radius: Dp,
    border: Color?,
    modifier: Modifier = Modifier,
) {
    val token = remember { Any() }
    var bounds by remember { mutableStateOf<Rect?>(null) }

    DisposableEffect(token) {
        onDispose { host.detach(token) }
    }
    Box(
        modifier.onGloballyPositioned { coordinates ->
            val topLeft = coordinates.positionInRoot()
            val next = Rect(
                topLeft.x,
                topLeft.y,
                topLeft.x + coordinates.size.width,
                topLeft.y + coordinates.size.height,
            )
            if (next != bounds) bounds = next
        },
    )
    val currentBounds = bounds
    SideEffect {
        val rect = currentBounds ?: return@SideEffect
        host.register(
            PreviewSlot(
                token = token,
                kind = kind,
                bounds = rect,
                radius = radius,
                border = border,
                active = active,
                present = true,
                viewport = null,
            ),
        )
    }
}

/** Clips an off-screen-mounted preview to the visible scroll viewport. */
internal class RectClipShape(private val localRect: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (localRect.width <= 0f || localRect.height <= 0f) {
            Outline.Rectangle(Rect.Zero)
        } else {
            Outline.Rectangle(localRect)
        }
}

internal const val PREVIEW_OFFSCREEN_OFFSET = -10_000
internal val PreviewDefaultRadius = 0.dp
