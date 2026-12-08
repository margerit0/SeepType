// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import androidx.emoji2.emojipicker.R as PickerResources
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Until
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.settings.Preferences

@RunWith(AndroidJUnit4::class)
class EmojiPickerTest {
    private fun checkCandidateSuggestions(d: ImeDriver) {
        val ui = d.device
        val prefs = Preferences.get(d.context)
        val original = prefs.state.value
        val emoji = By.res("emoji_candidate_0")
        val schemes = listOf(
            "全拼" to listOf("aixin" to "❤️", "qie" to "🐧", "mifeng" to "🐝", "dianzanzhongdengfuse" to "👍🏽"),
            "自然码" to listOf("aixn" to "❤️", "qiee" to "🐧", "mifg" to "🐝", "dmzjvsdgfuse" to "👍🏽"),
            "小鹤" to listOf("aixb" to "❤️", "qiee" to "🐧", "mifg" to "🐝", "dmzjvsdgfuse" to "👍🏽"),
        )
        try {
            for ((scheme, examples) in schemes) {
                d.launch("multiline")
                d.openQuickSettings()
                d.chooseScheme(scheme)
                d.closeQuickSettings()
                val code = examples.first().first
                d.type(code.dropLast(1))
                assertTrue("$scheme has a Chinese candidate", ui.wait(Until.hasObject(By.res("candidate_0")), 8000))
                assertTrue("$scheme requires complete spelling", !ui.hasObject(emoji))
                d.tapKey(code.last().toString())
                val match = ui.wait(Until.findObject(emoji), 8000)
                    ?: error("Missing emoji candidate in $scheme for preedit ${d.editor().text}")
                val first = ui.findObject(By.res("candidate_0")) ?: error("Missing first Chinese candidate")
                assertTrue("$scheme keeps the first Chinese candidate first", first.visibleBounds.right <= match.visibleBounds.left)
                match.click()
                d.expectText("❤️")
                assertTrue("Choosing emoji clears the candidates", ui.wait(Until.gone(emoji), 8000))

                var committed = "❤️"
                for ((spelling, expected) in examples.drop(1)) {
                    d.type(spelling)
                    val suggestion = ui.wait(Until.findObject(emoji), 8000)
                        ?: error("Missing emoji candidate in $scheme for $spelling")
                    suggestion.click()
                    committed += expected
                    d.expectText(committed)
                }
            }

            d.launch("private")
            d.type("aixin")
            d.candidate("爱心")
            assertTrue("Private editors do not offer emoji candidates", !ui.hasObject(emoji))
        } finally {
            prefs.update { original }
        }
    }

    @Test fun picksUnicodeAndReturnsToKeyboard() {
        val d = ImeDriver()
        val ui = d.device
        val checks = JSONArray()
        val report = JSONObject().put("passed", false).put("checks", checks)
        val entry = By.desc("表情符号").enabled(true)
        val panel = By.res("emoji_panel")
        val header = By.res(d.imePackage, "emoji_picker_header")
        val body = By.res(d.imePackage, "emoji_picker_body")
        fun check(name: String, passed: Boolean) {
            checks.put(JSONObject().put("name", name).put("passed", passed))
            assertTrue(name, passed)
        }
        fun node(selector: BySelector) = ui.wait(Until.findObject(selector), 8000) ?: error("Missing $selector")
        fun category(id: Int) = node(By.desc(d.context.getString(id)).hasAncestor(header)).click()
        fun glyph(emoji: String) = By.desc(d.context.getString(PickerResources.string.emoji_content_desc, emoji))
        fun open(fromCandidates: Boolean = false) {
            if (fromCandidates) node(By.desc("展开候选")).click()
            node(entry).click()
            check("Emoji grid opens in the keyboard", ui.wait(Until.hasObject(body), 8000))
        }
        fun close() {
            node(By.text("返回键盘")).click()
            check("Returning closes the picker", ui.wait(Until.gone(panel), 5000))
        }
        try {
            d.launch("multiline")
            val menu = node(By.desc("键盘设置")).visibleBounds
            val emoji = node(entry).visibleBounds
            val clipboard = node(By.desc("剪贴板历史")).visibleBounds
            check("Emoji icon is the second tool", menu.right <= emoji.left && emoji.right <= clipboard.left)
            d.capture("emoji", "toolbar")

            d.type("gongyuan")
            d.candidate("公园")
            open(fromCandidates = true)
            close()
            check("Closing without a selection preserves pinyin candidates", d.candidate("公园").isEnabled)
            open(fromCandidates = true)
            category(PickerResources.string.emoji_category_emotions)
            d.capture("emoji", "picker")
            node(glyph("😀")).click()
            d.expectText("公园😀")
            node(glyph("😂")).click()
            d.expectText("公园😀😂")

            category(PickerResources.string.emoji_category_people)
            node(By.descContains("🛀").hasAncestor(body)).longClick()
            node(glyph("🛀🏽").hasAncestor(By.res(d.imePackage, "variant_popup"))).click()
            d.expectText("公园😀😂🛀🏽")
            checks.put(JSONObject().put("name", "Pinyin and complete Unicode emoji delivered in order").put("passed", true))
            close()

            d.tapKey("page")
            val numberLayer = By.res("key_page").desc("字母键盘")
            check("123 page is active", ui.wait(Until.hasObject(numberLayer), 5000))
            open()
            category(PickerResources.string.emoji_category_recent)
            check("Recently used includes the selected skin tone", ui.wait(Until.hasObject(glyph("🛀🏽").hasAncestor(body)), 5000))
            close()
            check("Returning restores the 123 page", ui.wait(Until.hasObject(numberLayer), 5000))

            open()
            ui.pressBack()
            check("System Back hides the keyboard", ui.wait(Until.gone(By.res("study_keyboard")), 5000))
            d.editor().click()
            check("Reopening the keyboard does not restore the old picker", ui.wait(Until.hasObject(numberLayer), 5000))

            open()
            d.editor("probe_other").click()
            check("Switching editors dismisses the old picker", ui.wait(Until.gone(panel), 5000))
            for (kind in listOf("password", "number", "email", "private")) {
                d.launch(kind)
                check("$kind does not offer emoji entry", !ui.hasObject(entry))
            }
            checkCandidateSuggestions(d)
            check("Emoji candidates commit in all three schemes and stay hidden in private editors", true)
            report.put("passed", true)
        } finally {
            File(d.context.filesDir, "emoji-picker-report.json").writeText(report.toString(2))
        }
    }
}
