// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.studyime.android.settings.KeyboardPreferences
import org.studyime.android.settings.KeyboardSkin
import org.studyime.android.ui.KeyCell
import org.studyime.android.ui.KeySpec
import org.studyime.android.ui.StudyTheme
import kotlin.math.abs

class SoftPopMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longPressUsesTouchTimestampsWhenEventsAreDeliveredTogether() {
        val input = mutableListOf<String>()
        compose.setContent {
            Row(Modifier.width(120.dp)) {
                KeyCell(KeySpec("m", "m", letter = "M", secondary = "?"), 52.dp,
                    KeyboardPreferences(skin = KeyboardSkin.SOFT_POP), true,
                    onKey = { _, text -> input += text }, onLongKey = { input += it })
            }
        }
        val key = compose.onNodeWithTag("key_m")
        key.performTouchInput { down(center); advanceEventTime(650); up() }
        key.performTouchInput { down(center); advanceEventTime(80); up() }
        compose.runOnIdle { assertEquals(listOf("?", "m"), input) }
    }

    @Test fun spaceContinuesFromCurrentWidthAcrossReleaseAndRepress() {
        val reduced = mutableStateOf(false)
        var spaces = 0
        compose.setContent {
            StudyTheme("light", KeyboardSkin.SOFT_POP) {
                Row(Modifier.width(120.dp)) {
                    KeyCell(KeySpec("space", "空格"), 52.dp,
                        KeyboardPreferences(skin = KeyboardSkin.SOFT_POP, reduceMotion = reduced.value), true,
                        onKey = { _, _ -> spaces++ }, onLongKey = {})
                }
            }
        }
        val space = compose.onNodeWithTag("key_space")
        fun goldWidth(): Int {
            val pixels = space.captureToImage().toPixelMap()
            var left = pixels.width
            var right = -1
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                if (pixel.red > .94f && pixel.green in 0.84f..0.91f && pixel.blue in 0.46f..0.55f) {
                    left = minOf(left, x)
                    right = maxOf(right, x)
                }
            }
            assertTrue("The gold line is visible", right >= left)
            return right - left + 1
        }

        compose.mainClock.autoAdvance = false
        val rest = goldWidth()
        space.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(32)
        val beforeRelease = goldWidth()
        space.performTouchInput { up() }
        compose.mainClock.advanceTimeByFrame()
        val released = goldWidth()
        assertTrue("Quick release should not jump from $beforeRelease to $released", released <= beforeRelease + 3)

        compose.mainClock.advanceTimeBy(128)
        val contracted = goldWidth()
        assertTrue("The line contracts below its resting length $rest: $contracted", contracted < rest - 3)
        space.performTouchInput { down(center) }
        compose.mainClock.advanceTimeByFrame()
        val repressed = goldWidth()
        assertTrue("Re-press should start at $contracted instead of $repressed", abs(repressed - contracted) <= 3)

        compose.mainClock.advanceTimeBy(144)
        val held = goldWidth()
        assertTrue("Holding the key stretches the gold line", held > rest * 1.3f)
        assertTrue("The quick tap was released before the full extension", beforeRelease < held - 3)
        compose.runOnIdle { reduced.value = true }
        compose.mainClock.advanceTimeBy(32)
        assertEquals("Reduced motion restores the resting line immediately", rest, goldWidth())
        space.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(rest, goldWidth())
        compose.runOnIdle { assertEquals(2, spaces) }
    }
}
