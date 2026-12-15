// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.content.Intent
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

/** Exercises the toolbar action against a real input-method window and editor. */
@RunWith(AndroidJUnit4::class)
class KeyboardHideTest {
    @Test fun toolbarHidesAndReopensTheKeyboardWithoutChangingInput() {
        val d = ImeDriver()
        val ui = d.device
        val checks = JSONArray()
        val captures = JSONArray()
        val report = JSONObject().put("imePackage", d.imePackage).put("checks", checks)
            .put("captures", captures).put("passed", false)
            .put("scope", "Real IME hide/reopen, both skins and themes, number/password editors, panels, narrow and landscape layouts")
        val originalFont = ui.executeShellCommand("settings get system font_scale").trim()
        fun check(name: String, passed: Boolean) {
            checks.put(JSONObject().put("name", name).put("passed", passed))
            assertTrue(name, passed)
        }
        fun capture(name: String) {
            d.capture("keyboard-hide", name)
            captures.put("$name.png")
        }
        fun expectEditorText(text: String) {
            // Accessibility exposes the hint for an empty editor and masks passwords.
            // Read a fresh snapshot of this synthetic editor's actual value instead.
            val token = "keyboard-hide-${SystemClock.elapsedRealtimeNanos()}"
            d.context.startActivity(Intent(d.context, ProbeActivity::class.java)
                .putExtra("snapshotToken", token)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            val file = File(d.context.filesDir, "unassisted-editor.json")
            val deadline = SystemClock.uptimeMillis() + 5000
            var snapshot: JSONObject? = null
            while (SystemClock.uptimeMillis() < deadline) {
                snapshot = runCatching { JSONObject(file.readText()) }.getOrNull()
                if (snapshot?.optString("token") == token) break
                SystemClock.sleep(20)
            }
            assertTrue("Fresh synthetic editor snapshot is available", snapshot?.optString("token") == token)
            assertEquals("The editor's actual input is preserved", text, snapshot?.getString("text"))
        }
        fun rightmost(name: String) {
            val button = ui.wait(Until.findObject(By.desc("收起键盘")), 8000)
                ?: error("Hide button missing: $name")
            val toolbar = ui.findObject(By.res("idle_toolbar")).visibleBounds
            val bounds = button.visibleBounds
            val others = listOf("键盘设置", "表情符号", "剪贴板历史", "切换浅深色", "显示英文释义")
                .mapNotNull { ui.findObject(By.desc(it))?.visibleBounds }
            check("$name: enabled hide action sits at the right of every toolbar button",
                button.isEnabled && toolbar.contains(bounds) && others.all { it.right <= bounds.left })
            val density = d.context.resources.displayMetrics.density
            check("$name: hide target keeps the existing 48dp size",
                bounds.width() >= (48*density).toInt()-1 && bounds.height() >= (48*density).toInt()-1)
            if (others.size == 5) {
                val buttons = (others + bounds).sortedBy { it.left }
                check("$name: the complete six-button group remains centered",
                    kotlin.math.abs(buttons.first().left + buttons.last().right - toolbar.left - toolbar.right) <= 2)
                val gaps = buttons.zipWithNext { left, right -> right.left - left.right }
                check("$name: toolbar gaps are equal and compact",
                    gaps.max() - gaps.min() <= 2 && gaps.min() >= 0 && gaps.max() <= (6*density).toInt()+1)
            }
        }
        fun hideAndReopen(name: String, text: String, reopenKey: String? = "g") {
            expectEditorText(text)
            val pid = ui.executeShellCommand("pidof ${d.imePackage}").trim()
            val action = ui.wait(Until.findObject(By.desc("收起键盘")), 8000)
                ?: error("Hide button missing: $name")
            action.click()
            check("$name: the entire keyboard window disappears", ui.wait(Until.gone(By.res("study_keyboard")), 8000))
            expectEditorText(text)
            check("$name: the editor keeps focus", d.editor().isFocused)
            d.editor().click()
            check("$name: tapping the editor reopens the keyboard", ui.wait(Until.hasObject(By.res("study_keyboard")), 8000))
            if (reopenKey != null) d.key(reopenKey)
            check("$name: hide action is available again", ui.wait(Until.hasObject(By.desc("收起键盘")), 8000))
            expectEditorText(text)
            check("$name: the IME stays in the same process", pid.isNotEmpty() && pid == ui.executeShellCommand("pidof ${d.imePackage}").trim())
        }
        try {
            ui.setOrientationNatural()
            ui.executeShellCommand("settings put system font_scale 1.0")
            for (skin in listOf("default", "soft-pop")) {
                for (theme in listOf("light", "dark")) {
                    d.launch()
                    d.openQuickSettings()
                    ui.findObject(By.res("skin_$skin")).click()
                    ui.findObject(By.res("theme_$theme")).click()
                    d.closeQuickSettings()
                    d.type("nihao")
                    d.candidate("你好").click()
                    d.expectText("你好")
                    val name = "$skin-$theme"
                    rightmost(name)
                    capture(name)
                    hideAndReopen(name, "你好")
                }
            }

            d.launch("number")
            d.tapKey("1")
            rightmost("number editor")
            hideAndReopen("number editor", "1", "1")

            d.launch("password")
            d.type("abc")
            rightmost("password editor")
            hideAndReopen("password editor", "abc")

            d.launch()
            ui.findObject(By.desc("剪贴板历史")).click()
            check("Clipboard panel opens", ui.wait(Until.hasObject(By.res("clipboard_panel")), 8000))
            hideAndReopen("clipboard panel", "", null)
            ui.findObject(By.desc("关闭剪贴板面板")).click()
            d.key("g")

            d.launch()
            d.type("gongyuan")
            d.candidate("公园")
            d.openQuickSettings()
            hideAndReopen("settings with an unfinished word", "gong yuan", null)
            d.closeQuickSettings()
            d.candidate("公园").click()
            d.expectText("公园")
            check("The unfinished word can still be selected after reopening", ui.wait(Until.gone(By.res("candidate_0")), 8000))

            ui.executeShellCommand("wm density 320")
            ui.executeShellCommand("wm size 640x1440")
            d.launch()
            rightmost("320dp narrow keyboard")
            capture("narrow")
            hideAndReopen("320dp narrow keyboard", "")

            ui.executeShellCommand("wm size reset")
            ui.executeShellCommand("wm density reset")
            ui.setOrientationLeft()
            d.launch()
            rightmost("landscape keyboard")
            capture("landscape")
            hideAndReopen("landscape keyboard", "")
            report.put("passed", true)
        } catch (failure: Throwable) {
            report.put("failure", failure.toString())
            runCatching { capture("failure") }.onFailure { failure.addSuppressed(it) }
            throw failure
        } finally {
            ui.setOrientationNatural()
            ui.executeShellCommand("wm size reset")
            ui.executeShellCommand("wm density reset")
            ui.executeShellCommand("settings put system font_scale $originalFont")
            File(d.context.filesDir, "keyboard-hide-report.json").writeText(report.toString(2))
        }
    }
}
