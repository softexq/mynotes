package com.mynotes.app

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The smallest and largest a note can be shown, as in the original. */
const val MIN_ZOOM = 0.75f
const val MAX_ZOOM = 6f

/**
 * How large the page is shown and which part of it. The page still scrolls by itself; this moves
 * what is seen inside the window, and hands what is left over to the scrolling.
 */
class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set

    /** The size the page had when the fingers were last lifted. */
    var settled by mutableFloatStateOf(1f)
        private set

    var size by mutableStateOf(IntSize.Zero)

    /** Whether two fingers are sizing the page right now, so that the figure is shown. */
    var pinching by mutableStateOf(false)

    private var x by mutableFloatStateOf(0f)
    private var y by mutableFloatStateOf(0f)

    // A page smaller than the window sits in the middle of it.
    private fun across(value: Float, at: Float) =
        if (at < 1) size.width * (1 - at) / 2 else value.coerceIn(size.width * (1 - at), 0f)

    private fun down(value: Float, at: Float) = if (at < 1) 0f else value.coerceIn(size.height * (1 - at), 0f)

    /** Where the window's left and top edges are on screen. */
    val left get() = across(x, scale)
    val top get() = down(y, scale)

    fun onScreen(point: Offset) = Offset(point.x * scale + left, point.y * scale + top)

    /** Moves the page by [by] on screen and makes it [to] large, keeping what is at [centre] there. */
    fun move(by: Offset, scroll: ScrollState, centre: Offset = Offset.Zero, to: Float = scale) {
        val next = to.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val grown = next / scale
        val wantedX = centre.x - (centre.x - left) * grown + by.x
        val wantedY = centre.y - (centre.y - top) * grown + by.y
        scale = next
        x = across(wantedX, next)
        y = down(wantedY, next)
        if (wantedY != y) scroll.dispatchRawDelta((y - wantedY) / next)
    }

    fun settle() {
        settled = scale
        pinching = false
    }
}

/**
 * Two fingers make the page larger or smaller and move it. When it is larger than the window,
 * one finger moves it in every direction, unless [oneFingerMoves] is off because the finger draws.
 */
@Composable
fun Modifier.zoomGestures(zoom: Zoom, scroll: ScrollState, oneFingerMoves: Boolean): Modifier {
    val moves by rememberUpdatedState(oneFingerMoves)
    val coroutines = rememberCoroutineScope()
    val gliding = remember { arrayOfNulls<Job>(1) }
    return onSizeChanged { zoom.size = it }.pointerInput(zoom) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            gliding[0]?.cancel()
            if (first.type != PointerType.Touch) return@awaitEachGesture
            var pinched = false
            var dragging = false
            var wanted = zoom.scale
            var travelled = Offset.Zero
            val speed = VelocityTracker()
            speed.addPosition(first.uptimeMillis, travelled)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                // With the S Pen on the screen, a second touch is a resting hand.
                if (event.changes.any { it.pressed && it.type != PointerType.Touch }) {
                    zoom.settle()
                    return@awaitEachGesture
                }
                val fingers = event.changes.filter { it.pressed }
                if (fingers.isEmpty()) break
                if (fingers.size >= 2) {
                    pinched = true
                    wanted = (wanted * event.calculateZoom()).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    // It holds a little at the ordinary size.
                    val next = if (wanted in 0.96f..1.04f) 1f else wanted
                    zoom.move(event.calculatePan(), scroll, event.calculateCentroid(useCurrent = false), next)
                    zoom.pinching = true
                    event.changes.forEach { it.consume() }
                } else {
                    val finger = fingers.single()
                    // A finger that rests first is selecting text, and is left alone.
                    if (!dragging && !pinched && moves && zoom.scale > 1f &&
                        finger.uptimeMillis - first.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                        (finger.position - first.position).getDistance() > viewConfiguration.touchSlop
                    ) {
                        dragging = true
                    }
                    if (dragging || pinched) {
                        if (dragging) {
                            val by = finger.positionChange()
                            zoom.move(by, scroll)
                            travelled += by
                            speed.addPosition(finger.uptimeMillis, travelled)
                        }
                        finger.consume()
                    }
                }
            }
            zoom.settle()
            if (dragging && !pinched) {
                val velocity = speed.calculateVelocity()
                gliding[0] = coroutines.launch {
                    var last = Offset.Zero
                    AnimationState(Offset.VectorConverter, last, Offset(velocity.x, velocity.y))
                        .animateDecay(exponentialDecay(frictionMultiplier = 1.5f)) {
                            zoom.move(value - last, scroll)
                            last = value
                        }
                }
            }
        }
    }
}

/** The size as a percentage, shown while pinching and a moment after. */
@Composable
fun ZoomFigure(zoom: Zoom, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(zoom.pinching) {
        if (zoom.pinching) {
            shown = true
        } else {
            delay(700)
            shown = false
        }
    }
    if (shown) {
        Text(
            "${(zoom.scale * 100).roundToInt()}%",
            modifier.clip(RoundedCornerShape(20.dp)).background(Colors.offPage).padding(horizontal = 13.dp, vertical = 7.dp),
            Colors.text, fontSize = 15.sp,
        )
    }
}
