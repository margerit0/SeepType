// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val SoftOut = CubicBezierEasing(.2f, .8f, .2f, 1f)
internal val SoftIn = CubicBezierEasing(.6f, 0f, .9f, .4f)
internal val SoftStandard = CubicBezierEasing(.4f, 0f, .2f, 1f)
internal val SoftBack = CubicBezierEasing(.3f, 1.7f, .5f, 1f)

internal const val SoftHoldDelay = 120
internal const val KeyLongPressMillis = 480L

internal fun phase(elapsed: Float, start: Int, duration: Int): Float =
    ((elapsed - start) / duration).coerceIn(0f, 1f)

// Zero at either end, with the peak at the specified fraction of the interval.
internal fun pulse(progress: Float, peak: Float): Float =
    if (progress < peak) progress / peak else (1f - progress) / (1f - peak)

@Stable
internal class SoftPopTransition<T>(initial: T, private val duration: Int) {
    var previous by mutableStateOf(initial)
        private set
    var current by mutableStateOf(initial)
        private set
    private val time = Animatable(duration.toFloat())
    val elapsed get() = time.value

    suspend fun update(value: T) {
        if (value == current) return
        previous = current
        current = value
        time.snapTo(0f)
        time.animateTo(duration.toFloat(), tween(duration, easing = LinearEasing))
        previous = value
    }
}

internal class SoftPopBoardMotion(
    val page: SoftPopTransition<String>,
    val language: SoftPopTransition<Boolean>,
    val capitals: SoftPopTransition<Boolean>,
)

internal val LocalSoftPopBoardMotion = staticCompositionLocalOf<SoftPopBoardMotion?> { null }
internal val LocalSoftPopRow = staticCompositionLocalOf { 0 }

@Composable
internal fun rememberSoftPopBoardMotion(page: String, ascii: Boolean, upper: Boolean, animate: Boolean): SoftPopBoardMotion? {
    if (!animate) return null
    val motion = remember { SoftPopBoardMotion(SoftPopTransition(page, 340), SoftPopTransition(ascii, 418), SoftPopTransition(upper, 440)) }
    LaunchedEffect(page) { motion.page.update(page) }
    LaunchedEffect(ascii) { motion.language.update(ascii) }
    LaunchedEffect(upper) { motion.capitals.update(upper) }
    return motion
}

@Composable
internal fun KeyboardRow(row: Int, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalSoftPopRow provides row) { Row(modifier, content = content) }
}

internal fun Modifier.softPopCapMotion(scale: () -> Float, page: SoftPopTransition<String>?, row: Int): Modifier =
    graphicsLayer {
        val entry = page?.let { SoftOut.transform(phase(it.elapsed, 40 + row * 30, 210)) } ?: 1f
        val cap = scale() * (.97f + .03f * entry)
        scaleX = cap
        scaleY = cap
        translationY = 5.dp.toPx() * (1f - entry)
        alpha = entry
    }

@Stable
internal class SoftPopPressMotion(private val scope: CoroutineScope, key: KeySpec) {
    private val cap = Animatable(1f)
    private val space = if (key.id == "space") Animatable(0f) else null
    private val mark = if (key.letter != null) Animatable(0f) else null
    private var animation: Job? = null
    private var pressed = false

    val scale get() = cap.value
    val stretch get() = space?.value ?: 0f
    val hold get() = mark?.value ?: 0f

    fun setPressed(value: Boolean, longFired: Boolean = false) {
        if (pressed == value) return
        pressed = value
        animation?.cancel()
        animation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) { animateCap(value) }
            space?.let { launch(start = CoroutineStart.UNDISPATCHED) { animateSpace(it, value) } }
            mark?.let {
                launch(start = CoroutineStart.UNDISPATCHED) {
                    if (value) it.animateTo(1f, tween(KeyLongPressMillis.toInt() - SoftHoldDelay,
                        delayMillis = SoftHoldDelay, easing = SoftStandard))
                    else if (it.value > 0f) it.animateTo(0f, tween(if (longFired) 240 else 120, easing = SoftOut))
                }
            }
        }
    }

    private suspend fun animateCap(pressed: Boolean) {
        if (pressed) cap.animateTo(.935f, tween(70, easing = SoftOut))
        else cap.animateTo(1f, keyframes {
            durationMillis = 230
            cap.value at 0 using SoftOut
            1.03f at 115 using SoftStandard
        })
    }

    private suspend fun animateSpace(line: Animatable<Float, AnimationVector1D>, pressed: Boolean) {
        if (pressed) line.animateTo(1f, tween(90, easing = SoftOut))
        else line.animateTo(0f, keyframes {
            durationMillis = 320
            line.value at 0 using SoftStandard
            -.28f at 144 using SoftStandard
            .08f at 240 using SoftStandard
        })
    }
}

@Composable
internal fun rememberSoftPopPressMotion(key: KeySpec, animate: Boolean): SoftPopPressMotion? {
    if (!animate) return null
    val scope = rememberCoroutineScope()
    return remember(key.id) { SoftPopPressMotion(scope, key) }
}

@Stable
internal class SoftPopActionMotion(private val scope: CoroutineScope, private val duration: Int) {
    private val time = Animatable(1f)
    private var animation: Job? = null
    val progress get() = time.value

    fun play(repeat: Boolean = false) {
        if (repeat && animation?.isActive == true) return
        animation?.cancel()
        animation = scope.launch {
            time.snapTo(0f)
            time.animateTo(1f, tween(if (repeat) 90 else duration, easing = LinearEasing))
        }
    }
}

@Composable
internal fun rememberSoftPopActionMotion(key: KeySpec, animate: Boolean): SoftPopActionMotion? {
    if (!animate) return null
    val duration = when (key.id) {
        "delete" -> 170
        "enter" -> 460
        "details" -> 420
        else -> if (key.letter != null) 220 else return null
    }
    val scope = rememberCoroutineScope()
    return remember(key.id) { SoftPopActionMotion(scope, duration) }
}
