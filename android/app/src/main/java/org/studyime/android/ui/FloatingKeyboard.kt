// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui

import android.graphics.Rect
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Fractions of the available travel, so rotation and font changes cannot strand the panel. */
data class FloatingKeyboardPosition(val horizontal: Float = .5f, val vertical: Float = 1f) {
    internal fun offset(travel: IntSize) = IntOffset(
        (horizontal.coerceIn(0f, 1f) * travel.width).roundToInt(),
        (vertical.coerceIn(0f, 1f) * travel.height).roundToInt(),
    )

    internal fun moved(delta: Offset, travel: IntSize): FloatingKeyboardPosition {
        val origin = offset(travel)
        return FloatingKeyboardPosition(
            if (travel.width == 0) .5f else ((origin.x + delta.x) / travel.width).coerceIn(0f, 1f),
            if (travel.height == 0) 1f else ((origin.y + delta.y) / travel.height).coerceIn(0f, 1f),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LandscapeKeyboardFrame(
    generation: Long, position: FloatingKeyboardPosition, haptics: Boolean,
    onPositionChange: (FloatingKeyboardPosition) -> Unit, onBoundsChange: (Rect?) -> Unit,
    content: @Composable (Dp) -> Unit,
) {
    val colors = LocalStudyColors.current
    val density = LocalDensity.current
    val view = LocalView.current
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember(generation) { mutableStateOf(false) }
    val currentPosition by rememberUpdatedState(position)
    val changePosition by rememberUpdatedState(onPositionChange)
    val changeBounds by rememberUpdatedState(onBoundsChange)
    DisposableEffect(Unit) { onDispose { changeBounds(null) } }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).padding(8.dp)
        .semantics { testTagsAsResourceId = true }) {
        val availableHeight = maxHeight
        val travel = IntSize((constraints.maxWidth - panelSize.width).coerceAtLeast(0),
            (constraints.maxHeight - panelSize.height).coerceAtLeast(0))
        val currentTravel by rememberUpdatedState(travel)
        val shape = RoundedCornerShape(14.dp)
        fun move(delta: Offset) { changePosition(currentPosition.moved(delta, currentTravel)) }
        Column(Modifier.offset { position.offset(travel) }.width(minOf(maxWidth * .88f, 1000.dp))
            .heightIn(max = maxHeight).onSizeChanged { panelSize = it }
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                changeBounds(Rect(bounds.left.roundToInt(), bounds.top.roundToInt(),
                    bounds.right.roundToInt(), bounds.bottom.roundToInt()))
            }
            .shadow(6.dp, shape).clip(shape).background(colors.board).testTag("floating_keyboard")) {
            Row(Modifier.fillMaxWidth().height(32.dp).testTag("keyboard_drag_handle")
                .pointerInput(generation, haptics) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragging = true
                            if (haptics) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        },
                        onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                    ) { change, amount -> change.consume(); move(amount) }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "长按拖动键盘"
                    stateDescription = if (dragging) "正在移动" else "长按后可移动位置"
                    val step = with(density) { 24.dp.toPx() }
                    customActions = listOf(
                        CustomAccessibilityAction("向左移动键盘") { move(Offset(-step, 0f)); true },
                        CustomAccessibilityAction("向右移动键盘") { move(Offset(step, 0f)); true },
                        CustomAccessibilityAction("向上移动键盘") { move(Offset(0f, -step)); true },
                        CustomAccessibilityAction("向下移动键盘") { move(Offset(0f, step)); true },
                        CustomAccessibilityAction("键盘居中靠下") { changePosition(FloatingKeyboardPosition()); true },
                    )
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Box(Modifier.width(100.dp).height(4.dp)
                    .background(if (dragging) colors.accent else colors.subtle.copy(alpha = .5f), RoundedCornerShape(4.dp)))
            }
            content((availableHeight - 32.dp).coerceAtLeast(0.dp))
        }
    }
}
