package com.bacojaco.galleryscroll

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

val RemoveColor = Color(0xFFFF4D4D)
val KeepColor = Color(0xFF3DDC84)

private const val HOLD_MS = 350L

/** A card that follows the finger and flies off once a swipe commits. */
@Composable
fun SwipeCard(
    vibrate: Boolean,
    canHold: Boolean,
    onHold: (Boolean) -> Unit,
    onTap: () -> Unit,
    onSwipe: (Direction, Set<Long>?) -> Unit,
    content: @Composable (commit: (Direction, Set<Long>?) -> Unit) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val hold by rememberUpdatedState(onHold)
    val tap by rememberUpdatedState(onTap)
    val swipe by rememberUpdatedState(onSwipe)
    val buzz by rememberUpdatedState(vibrate)
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var leaving by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf<Job?>(null) }

    fun commit(direction: Direction, kept: Set<Long>? = null) {
        if (leaving) return
        leaving = true
        settling?.cancel()
        if (buzz) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val target = when (direction) {
            Direction.LEFT -> Offset(-size.width * 1.35f, offset.y)
            Direction.RIGHT -> Offset(size.width * 1.35f, offset.y)
            Direction.UP -> Offset(offset.x, -size.height * 1.1f)
        }
        scope.launch {
            animate(Offset.VectorConverter, offset, target, animationSpec = tween(180)) { value, _ -> offset = value }
            swipe(direction, kept)
        }
    }

    val gestures = Modifier.pointerInput(canHold) {
        val far = 96.dp.toPx()
        val short = 24.dp.toPx()
        val quick = 700.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown()
            if (leaving) return@awaitEachGesture
            settling?.cancel()
            val start = offset
            val tracker = VelocityTracker()
            var moved = false
            var held = false
            var drag = Offset.Zero
            var released = false
            try {
                while (true) {
                    val event = if (canHold && !moved && !held) {
                        val left = HOLD_MS - (SystemClock.uptimeMillis() - down.uptimeMillis)
                        withTimeoutOrNull(left.coerceAtLeast(1)) { awaitPointerEvent() }
                    } else {
                        awaitPointerEvent()
                    }
                    if (event == null) {
                        held = true
                        hold(true)
                        continue
                    }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    drag = change.position - down.position
                    // Measured before checking for release: a quick flick can be all in the last event.
                    if (!moved && drag.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && !held) {
                        offset = Offset(start.x + drag.x, min(0f, start.y + drag.y))
                        change.consume()
                    }
                    if (!change.pressed) {
                        released = true
                        break
                    }
                    tracker.addPosition(change.uptimeMillis, change.position)
                }
            } finally {
                if (held) hold(false)
            }
            if (released && !held) {
                if (!moved) {
                    tap()
                } else {
                    val speed = tracker.calculateVelocity()
                    fun commits(distance: Float, velocity: Float) =
                        distance > far || (distance > short && velocity > quick)
                    val sideways = abs(offset.x) > abs(offset.y)
                    when {
                        sideways && offset.x < 0 && commits(-offset.x, -speed.x) -> commit(Direction.LEFT)
                        sideways && offset.x > 0 && commits(offset.x, speed.x) -> commit(Direction.RIGHT)
                        !sideways && commits(-offset.y, -speed.y) -> commit(Direction.UP)
                    }
                }
            }
            if (!leaving && offset != Offset.Zero) {
                settling = scope.launch {
                    animate(Offset.VectorConverter, offset, Offset.Zero, animationSpec = tween(200)) { value, _ -> offset = value }
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .systemGestureExclusion() // or a swipe from the edge would go back instead
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Remove") { commit(Direction.LEFT); true },
                    CustomAccessibilityAction("Keep") { commit(Direction.RIGHT); true },
                    CustomAccessibilityAction("Skip") { commit(Direction.UP); true },
                )
            }
            .then(gestures)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    size = IntSize(this.size.width.toInt(), this.size.height.toInt())
                    translationX = offset.x
                    translationY = offset.y
                    rotationZ = offset.x / this.size.width.coerceAtLeast(1f) * 14f
                }
                .drawWithContent {
                    drawContent()
                    if (abs(offset.x) > abs(offset.y)) {
                        val strength = (abs(offset.x) / this.size.width).coerceAtMost(0.45f)
                        drawRect(if (offset.x < 0) RemoveColor else KeepColor, alpha = strength)
                    }
                }
                .background(Color.Black)
        ) { content(::commit) }
    }
}
