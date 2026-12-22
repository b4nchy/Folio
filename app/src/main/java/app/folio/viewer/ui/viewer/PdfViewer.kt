package app.folio.viewer.ui.viewer

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.sqrt

/** Pan/zoom state layered over a LazyColumn; vertical travel beyond the zoom slack scrolls the list. */
@Stable
class ZoomState(private val list: LazyListState) {
    var scale by mutableFloatStateOf(1f)
        private set
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set
    var width = 0f
    var height = 0f

    fun zoomTo(newScale: Float, focus: Offset) {
        val target = newScale.coerceIn(MIN, MAX)
        val f = target / scale
        offsetX = focus.x - (focus.x - offsetX) * f
        val desiredY = focus.y - (focus.y - offsetY) * f
        scale = target
        offsetX = offsetX.coerceIn(minX(), 0f)
        val clampedY = desiredY.coerceIn(minY(), 0f)
        val leftover = desiredY - clampedY
        offsetY = clampedY
        if (leftover != 0f) list.dispatchRawDelta(-leftover / scale)
    }

    fun pan(dx: Float, dy: Float): Boolean {
        val oldX = offsetX
        offsetX = (offsetX + dx).coerceIn(minX(), 0f)
        val desiredY = offsetY + dy
        val clampedY = desiredY.coerceIn(minY(), 0f)
        val leftover = desiredY - clampedY
        val oldY = offsetY
        offsetY = clampedY
        var consumed = 0f
        if (leftover != 0f) consumed = list.dispatchRawDelta(-leftover / scale)
        return oldX != offsetX || oldY != offsetY || consumed != 0f
    }

    private fun minX() = width - width * scale
    private fun minY() = height - height * scale

    companion object {
        const val MIN = 1f
        const val MAX = 5f
    }
}

@Composable
fun PdfViewer(
    pdf: PdfDocument,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onTap: () -> Unit,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zoom = remember(listState) { ZoomState(listState) }

    // The page under the middle of the screen, accounting for zoom and pan.
    LaunchedEffect(zoom) {
        snapshotFlow {
            val info = listState.layoutInfo
            val centerY = (zoom.height / 2f - zoom.offsetY) / zoom.scale + info.viewportStartOffset
            val items = info.visibleItemsInfo
            (items.firstOrNull { centerY >= it.offset && centerY < it.offset + it.size + 12 }
                ?: items.minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - centerY) })?.index ?: 0
        }.collect { onPageChanged(it + 1) }
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val decay = remember(density) { splineBasedDecay<Float>(density) }

    // Re-render visible pages sharper once a zoom gesture settles.
    var renderBucket by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(zoom) {
        snapshotFlow { zoom.scale }.debounce(180).collect { s ->
            renderBucket = when {
                s < 1.4f -> 1f
                s < 2.4f -> 2f
                else -> ceil(s.coerceAtMost(4f))
            }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .clip(androidx.compose.ui.graphics.RectangleShape)
            .pointerInput(zoom) {
                var flingJob: Job? = null
                var pendingTap: Job? = null
                var lastTapTime = 0L
                var lastTapPos = Offset.Zero
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    flingJob?.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var moved = false
                    var multi = false
                    var handled = false
                    var upTime = down.uptimeMillis
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = ev.changes.count { it.pressed }
                        if (pressed == 0) {
                            upTime = ev.changes.maxOf { it.uptimeMillis }
                            break
                        }
                        if (pressed > 1) multi = true
                        val primary = ev.changes.firstOrNull { it.id == down.id }
                        if (!moved && primary != null && (primary.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (pressed > 1 || (zoom.scale > 1.01f && moved)) {
                            val z = ev.calculateZoom()
                            val p = ev.calculatePan()
                            val c = ev.calculateCentroid(useCurrent = true)
                            if (pressed > 1 && z != 1f) zoom.zoomTo(zoom.scale * z, c)
                            zoom.pan(p.x, p.y)
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                            handled = true
                            if (pressed == 1 && primary != null) tracker.addPosition(primary.uptimeMillis, primary.position)
                            else tracker.resetTracking()
                        }
                    }

                    if (handled && !multi && zoom.scale > 1.01f) {
                        val v = tracker.calculateVelocity()
                        flingJob = scope.launch {
                            var lastX = 0f
                            var lastY = 0f
                            val ax = Animatable(0f)
                            val ay = Animatable(0f)
                            launch { ax.animateDecay(v.x, decay) { zoom.pan(value - lastX, 0f); lastX = value } }
                            launch { ay.animateDecay(v.y, decay) { zoom.pan(0f, value - lastY); lastY = value } }
                        }
                    }

                    val isTap = !moved && !multi && upTime - down.uptimeMillis < 300
                    if (isTap) {
                        val pos = down.position
                        if (down.uptimeMillis - lastTapTime < 320 && (pos - lastTapPos).getDistance() < 80.dp.toPx()) {
                            pendingTap?.cancel()
                            lastTapTime = 0L
                            val target = if (zoom.scale > 1.3f) 1f else 2.5f
                            flingJob = scope.launch {
                                val anim = Animatable(zoom.scale)
                                anim.animateTo(target, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) {
                                    zoom.zoomTo(value, pos)
                                }
                            }
                        } else {
                            lastTapTime = down.uptimeMillis
                            lastTapPos = pos
                            pendingTap = scope.launch { delay(280); onTap() }
                        }
                    }
                }
            },
    ) {
        zoom.width = constraints.maxWidth.toFloat()
        zoom.height = constraints.maxHeight.toFloat()
        val sidePadding = 10.dp
        val pageWidthPx = with(density) { (maxWidth - sidePadding * 2).roundToPx() }.coerceAtLeast(1)

        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offsetX
                    translationY = zoom.offsetY
                },
        ) {
            itemsIndexed(pdf.pageSizes, key = { i, _ -> i }) { index, size ->
                PdfPage(
                    pdf = pdf,
                    index = index,
                    aspect = size.width.toFloat() / size.height.toFloat(),
                    baseWidthPx = pageWidthPx,
                    bucket = renderBucket,
                    sidePadding = sidePadding,
                )
            }
        }
    }
}

@Composable
private fun PdfPage(pdf: PdfDocument, index: Int, aspect: Float, baseWidthPx: Int, bucket: Float, sidePadding: Dp) {
    // Cap bitmap size (~ 12 MP) so huge pages at high zoom can't exhaust memory.
    val pageHeightPx = baseWidthPx / aspect
    val maxScale = sqrt(12_000_000f / (baseWidthPx * pageHeightPx)).coerceAtLeast(1f)
    val renderWidth = (baseWidthPx * bucket.coerceAtMost(maxScale)).toInt().coerceIn(1, 4096)
    val bitmap by produceState<Bitmap?>(pdf.cached(index, renderWidth) ?: pdf.anyCached(index), index, renderWidth) {
        pdf.render(index, renderWidth)?.let { value = it }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = sidePadding)
            .aspectRatio(aspect)
            .shadow(3.dp, RoundedCornerShape(3.dp))
            .background(Color.White),
    ) {
        bitmap?.let {
            Image(
                it.asImageBitmap(),
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
