package com.example.stationops.ui.station_detail

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.stationops.data.model.Upload
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Full-screen, swipeable image viewer.
 * - Swipe left/right to move between the station's images.
 * - Pinch or double-tap to zoom; drag to pan while zoomed.
 * - Swipe down (when not zoomed), tap, the ✕ button or Back to close.
 */
@Composable
fun FullScreenImageViewer(
    images: List<Upload>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size }
    )
    var dragY by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var zoomed by remember { mutableStateOf(false) }

    val fade = (1f - abs(dragY) / 1200f).coerceIn(0.3f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = fade))
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { images[it].id },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragY }
        ) { page ->
            val upload = images[page]
            ZoomableImage(
                url = upload.url.ifEmpty { upload.previewUrl },
                placeholderUrl = upload.previewUrl,
                isCurrentPage = pagerState.currentPage == page,
                onZoomChanged = { zoomed = it },
                onTap = onDismiss,
                onVerticalDrag = { dy -> dragY += dy },
                onVerticalDragEnd = {
                    scope.launch {
                        if (abs(dragY) > 300f) onDismiss()
                        else animate(dragY, 0f) { value, _ -> dragY = value }
                    }
                }
            )
        }

        if (images.size > 1) {
            Text(
                text = "${pagerState.currentPage + 1} / ${images.size}",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
            )
        }

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun ZoomableImage(
    url: String,
    placeholderUrl: String,
    isCurrentPage: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onVerticalDragEnd: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    // Reset zoom when the page is swiped away.
    if (!isCurrentPage && scale != 1f) {
        scale = 1f
        offset = Offset.Zero
    }

    fun clampOffset(raw: Offset, s: Float): Offset {
        val maxX = (size.width * (s - 1f)) / 2f
        val maxY = (size.height * (s - 1f)) / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    fun setZoom(newScale: Float, newOffset: Offset) {
        val wasZoomed = scale > 1f
        scale = newScale.coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else clampOffset(newOffset, scale)
        val isZoomed = scale > 1f
        if (wasZoomed != isZoomed) onZoomChanged(isZoomed)
    }

    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .placeholderMemoryCacheKey(placeholderUrl.ifEmpty { null })
            .crossfade(true)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale > 1f) {
                            setZoom(1f, Offset.Zero)
                        } else {
                            // Zoom towards the tapped point.
                            val center = Offset(size.width / 2f, size.height / 2f)
                            setZoom(2.5f, (center - tap) * 1.5f)
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                // Custom gesture loop: only consumes events it handles (pinch, pan while zoomed,
                // vertical swipe-to-dismiss). Plain horizontal swipes fall through to the pager.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDismiss = false
                    var decided = false
                    var totalDrag = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val pan = event.calculatePan()

                        if (pressed >= 2 || scale > 1f) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            val factor = newScale / scale
                            // Keep the pinch centroid steady while zooming.
                            val newOffset = (offset + pan) * factor + (centroid - center) * (1 - factor)
                            setZoom(newScale, newOffset)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (pressed == 1) {
                            totalDrag += pan
                            if (!decided && totalDrag.getDistance() > viewConfiguration.touchSlop) {
                                decided = true
                                verticalDismiss = abs(totalDrag.y) > abs(totalDrag.x) * 1.5f
                            }
                            if (verticalDismiss) {
                                onVerticalDrag(pan.y)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (verticalDismiss) onVerticalDragEnd()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // The grid thumbnail (already in memory) is shown instantly while the full image loads.
        AsyncImage(
            model = request,
            contentDescription = "Full Screen Image",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}
