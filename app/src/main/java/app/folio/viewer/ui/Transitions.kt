package app.folio.viewer.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import app.folio.viewer.ui.theme.Motion

val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Container transform: the tapped file card grows into the viewer and shrinks back.
 * Springs keep it interruptible (predictive back can scrub it).
 */
private val containerBounds = BoundsTransform { _: Rect, _: Rect ->
    spring(dampingRatio = 0.86f, stiffness = 380f, visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f))
}

@Composable
fun Modifier.docContainer(sharedKey: String?, cornerRadius: Int = 20): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    if (sharedKey == null) return this
    return with(shared) {
        this@docContainer.sharedBounds(
            sharedContentState = rememberSharedContentState(sharedKey),
            animatedVisibilityScope = nav,
            enter = fadeIn(tween(Motion.Medium, delayMillis = 60, easing = Motion.EmphasizedDecelerate)),
            exit = fadeOut(tween(Motion.Short, easing = Motion.EmphasizedAccelerate)),
            boundsTransform = containerBounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(cornerRadius.dp)),
        )
    }
}

/** Small elements (like the file badge) that fly between screens on their own. */
@Composable
fun Modifier.sharedPiece(key: String?): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    if (key == null) return this
    return with(shared) {
        this@sharedPiece.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = nav,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f)) },
        )
    }
}
