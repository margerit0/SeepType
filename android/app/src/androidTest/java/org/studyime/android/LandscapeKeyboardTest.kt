// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Real window, touch routing and long-press checks with the passive independent API35 editor. */
@RunWith(AndroidJUnit4::class)
class LandscapeKeyboardTest {
    @Test fun splitLayoutDragsAndKeepsTheEditorUsable() {
        assertEquals("The Android test baseline is API35", 35, Build.VERSION.SDK_INT)
        val d = ImeDriver()
        val ui = d.device
        val fixture = "org.seeptype.diag.editor"
        val activity = "$fixture/$fixture.PassivePlainEditor"
        val checks = JSONArray()
        val captures = JSONArray()
        val report = JSONObject().put("passed", false).put("imePackage", d.imePackage)
            .put("api", Build.VERSION.SDK_INT).put("fingerprint", Build.FINGERPRINT)
            .put("checks", checks).put("captures", captures)
            .put("scope", "Focused real-IME landscape accessibility and touch checks; independent of the full existing accessibility suite")
        val originalFont = ui.executeShellCommand("settings get system font_scale").trim()
        fun check(name: String, value: Boolean) {
            checks.put(JSONObject().put("name", name).put("passed", value))
            assertTrue(name, value)
        }
        fun bounds(tag: String): Rect = ui.wait(Until.findObject(By.res(tag)), 8000)
            ?.visibleBounds ?: error("Missing node: $tag")
        fun snapshot(): JSONObject {
            val token = "landscape-${SystemClock.elapsedRealtimeNanos()}"
            ui.executeShellCommand("content call --uri content://$fixture.snapshot --method snapshot --arg $token")
            val result = JSONObject(ui.executeShellCommand("run-as $fixture cat files/unassisted-editor.json"))
            assertEquals("Passive snapshot matches the observation", token, result.getString("token"))
            return result
        }
        fun tapEditor() {
            val deadline = SystemClock.uptimeMillis() + 8000
            var editor: JSONObject
            do {
                editor = snapshot()
                val lifecycle = editor.getJSONObject("lifecycle")
                if (editor.getInt("width") >= ui.displayWidth - 80 && editor.getInt("height") > 0 &&
                    lifecycle.getInt("onResume") == 1 && lifecycle.getInt("onPause") == 0 &&
                    lifecycle.getInt("windowFocusChanges") >= 1) break
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < deadline)
            assertTrue("The current editor window is ready before its physical tap",
                editor.getInt("width") >= ui.displayWidth - 80 && editor.getInt("height") > 0)
            ui.click(editor.getInt("left") + editor.getInt("width") / 2,
                editor.getInt("top") + editor.getInt("height") / 2)
            d.key("g")
        }
        fun capture(name: String) {
            val file = File(d.context.filesDir, "landscape/$name.png").apply { parentFile!!.mkdirs() }
            assertTrue("Native screenshot is saved", ui.takeScreenshot(file))
            captures.put("$name.png")
        }
        fun allLetters(name: String) {
            val panel = bounds("floating_keyboard")
            val letters = "qwertyuiopasdfghjklzxcvbnm".map { d.keyBounds(it.toString()) } + d.keyBounds("g_right")
            check("$name: all 27 letter positions and enter are inside the panel",
                letters.all { it.width() > 0 && it.height() > 0 && panel.contains(it) } && panel.contains(d.keyBounds("enter")))
            check("$name: each side has a separately identified G",
                ui.findObjects(By.res("key_g")).size == 1 && ui.findObjects(By.res("key_g_right")).size == 1 &&
                    d.keyBounds("g").right < d.keyBounds("g_right").left)
            val q = d.keyBounds("q")
            val t = d.keyBounds("t")
            val y = d.keyBounds("y")
            val p = d.keyBounds("p")
            val unit = q.width().toFloat()
            val opening = y.left - t.right
            val rowWidth = p.right - q.left
            fun close(actual: Float, expected: Float) = abs(actual - expected) <= 3f
            check("$name: central opening is 27 percent of the row", close(opening.toFloat(), rowWidth * .27f))
            check("$name: ASDFG starts two thirds of a key right of Q", close((d.keyBounds("a").left - q.left).toFloat(), unit * 2f / 3f))
            check("$name: GHJKL starts two thirds of a key left of Y", close((y.left - d.keyBounds("g_right").left).toFloat(), unit * 2f / 3f))
            check("$name: H sits one third of a key right of Y", close((d.keyBounds("h").left - y.left).toFloat(), unit / 3f))
            check("$name: L ends two thirds of a key before P", close((p.right - d.keyBounds("l").right).toFloat(), unit * 2f / 3f))
            check("$name: home row and BNM letters keep one key width",
                listOf("a", "s", "d", "f", "g", "g_right", "h", "j", "k", "l", "b", "n", "m")
                    .all { close(d.keyBounds(it).width().toFloat(), unit) })
            check("$name: B starts one tenth of a key right of Y", close((d.keyBounds("b").left - y.left).toFloat(), unit * .1f))
            check("$name: delete is 1.9 letter keys wide", close(d.keyBounds("delete").width().toFloat(), unit * 1.9f))
            check("$name: space is wider than three letter keys", d.keyBounds("space").width() > d.keyBounds("q").width() * 3)
            check("$name: the language switch is no wider than a letter key", d.keyBounds("mode").width() <= unit + 3)
            check("$name: the long space bar is centred on the floating panel",
                abs(d.keyBounds("space").centerX() - panel.centerX()) <= 1)
            check("$name: the top handle stays above the status row", bounds("keyboard_drag_handle").bottom <= bounds("keyboard_status").top)
            val bottom = listOf("details", "page", "comma", "space", ".", "mode", "enter")
                .map { d.keyBounds(it, enabledOnly = false) }
            check("$name: candidate details is first and all bottom keys stay inside the panel",
                bottom.all { panel.contains(it) } && bottom.zipWithNext().all { (left, right) -> left.right <= right.left })
            check("$name: the letter page has no extra symbols key", !ui.hasObject(By.res("key_symbols")))
            check("$name: the drag handle has no visible instruction text",
                !ui.hasObject(By.text("长按拖动")) && !ui.hasObject(By.text("正在移动")))
        }
        try {
            ui.executeShellCommand("settings put system font_scale 1.0")
            ui.executeShellCommand("am start -W -f 0x10008000 -n $activity")
            check("Independent editor is present", ui.wait(Until.hasObject(By.pkg(fixture).clazz("android.widget.EditText")), 8000))
            ui.executeShellCommand("wm fixed-to-user-rotation enabled")
            ui.setOrientationLeft()
            val rotationDeadline = SystemClock.uptimeMillis() + 8000
            while (ui.displayWidth <= ui.displayHeight && SystemClock.uptimeMillis() < rotationDeadline) SystemClock.sleep(50)
            check("Test display has rotated to landscape", ui.displayWidth > ui.displayHeight)
            val editorBefore = snapshot()
            tapEditor()
            allLetters("initial landscape")
            check("The details key is disabled without a current candidate", !ui.findObject(By.res("key_details")).isEnabled)
            val editorAfter = snapshot()
            check("Showing a floating keyboard keeps the editor's size and position",
                listOf("left", "top", "width", "height").all { editorBefore.getInt(it) == editorAfter.getInt(it) })
            val panelBefore = bounds("floating_keyboard")
            val handle = bounds("keyboard_drag_handle")
            ui.swipe(handle.centerX(), handle.centerY(), handle.centerX() + 40, handle.centerY() - 40, 12)
            SystemClock.sleep(150)
            check("A short swipe does not move the panel", panelBefore == bounds("floating_keyboard"))
            check("A long-press drag is injected", ui.drag(handle.centerX(), handle.centerY(), handle.centerX() + 70, handle.centerY() - 90, 60))
            SystemClock.sleep(250)
            val moved = bounds("floating_keyboard")
            check("Long press moves the whole panel horizontally and vertically", moved.left > panelBefore.left + 20 && moved.top < panelBefore.top - 20)
            allLetters("after drag")
            capture("dragged")
            d.type("nihao")
            val candidate = d.candidate("你好")
            check("Candidates are above the letter keys", candidate.visibleBounds.bottom <= d.keyBounds("q").top)
            val beforeDetails = snapshot().getString("text")
            d.tapKey("details")
            check("The restored details key opens the current candidate's definition",
                ui.wait(Until.hasObject(By.res("definition_panel")), 8000))
            check("The definition belongs to the current Chinese candidate",
                ui.findObject(By.res("definition_panel")).findObject(By.text("你好")) != null)
            check("Viewing candidate details leaves the editor text unchanged", snapshot().getString("text") == beforeDetails)
            capture("details")
            ui.findObject(By.desc("关闭释义")).click()
            check("Closing details keeps the keyboard open",
                ui.wait(Until.gone(By.res("definition_panel")), 8000) && ui.hasObject(By.res("floating_keyboard")))
            d.candidate("你好").click()
            check("Typing after a drag commits Chinese into the independent editor", snapshot().getString("text") == "你好")
            d.tapKey("g_right")
            d.type("ongyuan")
            d.candidate("公园").click()
            check("The right-side G produces the same Chinese input", snapshot().getString("text") == "你好公园")
            val beforeHide = bounds("floating_keyboard")
            ui.findObject(By.desc("收起键盘")).click()
            check("Hide removes the entire floating panel", ui.wait(Until.gone(By.res("floating_keyboard")), 8000))
            tapEditor()
            check("Reopening preserves the panel position", beforeHide == bounds("floating_keyboard"))
            check("Touches outside the floating panel still reach the editor", snapshot().getBoolean("focused"))
            for (skin in listOf("default", "soft-pop")) {
                for (theme in listOf("light", "dark")) {
                    d.openQuickSettings()
                    ui.findObject(By.res("skin_$skin")).click()
                    ui.findObject(By.res("theme_$theme")).click()
                    d.closeQuickSettings()
                    allLetters("$skin-$theme")
                    capture("$skin-$theme")
                }
            }
            d.tapKey("page")
            check("The number pad stays in the floating panel", bounds("floating_keyboard").contains(d.keyBounds("1")))
            capture("numbers")
            d.tapKey("page")
            d.holdKey("page")
            check("The symbols page stays in the floating panel", bounds("floating_keyboard").contains(d.keyBounds("symbolSet")))
            capture("symbols")
            d.tapKey("page")
            d.key("g")
            ui.executeShellCommand("settings put system font_scale 2.0")
            SystemClock.sleep(250)
            tapEditor()
            allLetters("large font")
            capture("font2")
            ui.executeShellCommand("settings put system font_scale 1.0")
            ui.setOrientationNatural()
            SystemClock.sleep(250)
            tapEditor()
            check("Portrait uses the original full-width keyboard", ui.wait(Until.gone(By.res("keyboard_drag_handle")), 8000) && bounds("study_keyboard").width() >= ui.displayWidth - 1)
            capture("portrait")
            ui.setOrientationLeft()
            SystemClock.sleep(250)
            tapEditor()
            allLetters("rotated back")
            val beforeContinuedInput = snapshot().getString("text")
            d.type("nihao")
            d.candidate("你好").click()
            val finalEditor = snapshot()
            check("Chinese input works after rotating back", finalEditor.getString("text") == beforeContinuedInput + "你好")
            check("Passive observations never launch editor intents", finalEditor.getJSONObject("lifecycle").getInt("onNewIntent") == 0)
            report.put("passed", true)
        } finally {
            if (!report.optBoolean("passed")) runCatching { capture("failure") }
            ui.setOrientationNatural()
            ui.unfreezeRotation()
            ui.executeShellCommand("wm fixed-to-user-rotation default")
            ui.executeShellCommand("settings put system font_scale $originalFont")
            File(d.context.filesDir, "landscape-keyboard-report.json").writeText(report.toString(2))
        }
    }
}
