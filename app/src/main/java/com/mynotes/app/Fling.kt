package com.mynotes.app

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.withContext
import kotlin.math.abs

// After a swipe Samsung's lists glide further, and for longer, than Android's standard ones. These say
// how many times further, by the speed the finger leaves with (dp per second), as measured against
// Samsung Notes: a lot for a gentle swipe, hardly at all for a very hard one.
private val Further = listOf(230f to 2.5f, 870f to 1.9f, 1300f to 1.64f, 2440f to 1.22f, 3900f to 1f)

private fun further(speed: Float): Float {
    if (speed <= Further.first().first) return Further.first().second
    for ((slow, fast) in Further.zipWithNext()) {
        if (speed <= fast.first) {
            return slow.second + (fast.second - slow.second) * (speed - slow.first) / (fast.first - slow.first)
        }
    }
    return Further.last().second
}

/** Glides run at normal speed even when the phone's animations are turned off. */
private object FullMotion : MotionDurationScale {
    override val scaleFactor = 1f
}

/** Compose's exponential decay loses speed at this rate per second when its multiplier is 1. */
private const val DECAY_RATE = 4.2f

/** Where a glide ends, in pixels per second. */
private const val STOPPED = 50f

/** The fling for note lists, matched to the original's: its distance, and a long soft slow-down. */
@Composable
fun rememberListFling(): FlingBehavior {
    val standard = rememberSplineBasedDecay<Float>()
    val density = LocalDensity.current.density
    return remember(standard, density) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (abs(initialVelocity) <= STOPPED) return initialVelocity
                val travel = abs(standard.calculateTargetValue(0f, initialVelocity)) *
                    further(abs(initialVelocity) / density)
                if (travel < 1f) return initialVelocity
                val decay = exponentialDecay<Float>(abs(initialVelocity) / travel / DECAY_RATE, STOPPED)
                var moved = 0f
                var left = 0f
                withContext(FullMotion) {
                    AnimationState(0f, initialVelocity).animateDecay(decay) {
                        val step = value - moved
                        moved = value
                        // The list has reached an end: hand on what speed is left.
                        if (abs(step - scrollBy(step)) > 0.5f) {
                            left = velocity
                            cancelAnimation()
                        }
                    }
                }
                return left
            }
        }
    }
}
