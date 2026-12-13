package com.example.stationops.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shows [message] in a snackbar when it becomes non-null, then calls [onShown] so the
 * ViewModel can clear it (otherwise the same error would be shown again on recomposition).
 */
@Composable
fun ErrorSnackbarEffect(
    message: String?,
    snackbarHostState: SnackbarHostState,
    onShown: () -> Unit
) {
    LaunchedEffect(message) {
        if (message != null) {
            onShown()
            snackbarHostState.showSnackbar(
                message = message,
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
        }
    }
}

/**
 * A pulsing alpha shared by all placeholder blocks on screen. Animating alpha in the
 * graphics layer only redraws; it never recomposes or re-measures the skeleton.
 */
@Composable
private fun rememberPulseAlpha(): State<Float> {
    val transition = rememberInfiniteTransition(label = "skeleton")
    return transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
}

@Composable
private fun SkeletonBlock(
    modifier: Modifier,
    alpha: State<Float>,
    shapeRadius: Dp = 8.dp
) {
    Box(
        modifier
            .graphicsLayer { this.alpha = alpha.value }
            .clip(RoundedCornerShape(shapeRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

/** Placeholder list shown while stations or groups load for the first time. */
@Composable
fun ListSkeleton(rows: Int = 6, modifier: Modifier = Modifier) {
    val alpha = rememberPulseAlpha()
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        repeat(rows) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .graphicsLayer { this.alpha = alpha.value }
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(16.dp), alpha)
                    Spacer(Modifier.height(8.dp))
                    SkeletonBlock(Modifier.width(64.dp).height(12.dp), alpha)
                }
            }
        }
    }
}

/** Placeholder 3-column grid shown while a station's uploads load for the first time. */
@Composable
fun GridSkeleton(rows: Int = 5, modifier: Modifier = Modifier) {
    val alpha = rememberPulseAlpha()
    Column(modifier.fillMaxSize().padding(8.dp)) {
        SkeletonBlock(Modifier.padding(8.dp).width(110.dp).height(16.dp), alpha)
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                repeat(3) {
                    SkeletonBlock(
                        Modifier
                            .weight(1f)
                            .padding(4.dp)
                            .height(110.dp),
                        alpha,
                        shapeRadius = 12.dp
                    )
                }
            }
        }
    }
}
