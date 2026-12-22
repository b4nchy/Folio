package app.folio.viewer.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.folio.viewer.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * A draggable handle on the right edge. Drag it to jump anywhere in the document;
 * while dragging, a bubble shows which page you will land on.
 *
 * @param fraction current scroll position, 0 (top) to 1 (bottom)
 * @param activity bumps whenever the document scrolls, to wake the handle
 * @param label text for the bubble while dragging, e.g. "Page 4 of 12"
 */
@Composable
fun FastScroller(
    fraction: Float,
    activity: Int,
    label: String?,
    forceVisible: Boolean,
    onDrag: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val drag by rememberUpdatedState(onDrag)
    val dragState by rememberUpdatedState(onDragStateChange)

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recent by remember { mutableStateOf(false) }
    LaunchedEffect(activity) {
        if (activity > 0) { recent = true; delay(1600); recent = false }
    }
    val shown = dragging || recent || forceVisible
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) Motion.Short else Motion.Long), label = "alpha")

    // Haptic tick each time the label (the page) changes while dragging.
    LaunchedEffect(label) { if (dragging) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }

    val thumbHeight = 56.dp
    val thumbWidth by animateDpAsState(if (dragging) 8.dp else 5.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "w")
    val thumbColor = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

    BoxWithConstraints(modifier.fillMaxHeight().width(160.dp)) {
        val trackPx = with(density) { (maxHeight - thumbHeight).toPx() }.coerceAtLeast(1f)
        val shownFraction = if (dragging) dragFraction else fraction.coerceIn(0f, 1f)
        val thumbY = (shownFraction * trackPx).roundToInt()

        // Bubble with the target page, to the left of the handle.
        AnimatedVisibility(
            visible = dragging && label != null,
            enter = fadeIn(tween(Motion.Short)) + scaleIn(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate), initialScale = 0.7f, transformOrigin = TransformOrigin(1f, 0.5f)),
            exit = fadeOut(tween(Motion.Short)) + scaleOut(tween(Motion.Short), targetScale = 0.8f, transformOrigin = TransformOrigin(1f, 0.5f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(-with(density) { 36.dp.roundToPx() }, thumbY + with(density) { 6.dp.roundToPx() }) },
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 3.dp,
            ) {
                Text(
                    label.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }

        // The handle: a slim pill with a generous invisible touch area.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbY) }
                .size(width = 40.dp, height = thumbHeight)
                .then(if (alpha > 0.05f) Modifier.pointerInput(trackPx) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragFraction = fraction.coerceIn(0f, 1f)
                            dragging = true
                            dragState(true)
                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        },
                        onDragEnd = { dragging = false; dragState(false) },
                        onDragCancel = { dragging = false; dragState(false) },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            dragFraction = (dragFraction + dy / trackPx).coerceIn(0f, 1f)
                            drag(dragFraction)
                        },
                    )
                } else Modifier),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(thumbWidth)
                        .height(thumbHeight - 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(thumbColor.copy(alpha = thumbColor.alpha * alpha)),
                )
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}
