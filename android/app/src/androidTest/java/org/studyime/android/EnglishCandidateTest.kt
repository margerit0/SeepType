// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.view.inputmethod.EditorInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnglishCandidateTest {
    private fun ImeDriver.spelling(index: Int, expected: String): UiObject2 {
        return device.wait(Until.findObject(By.res("spelling_candidate_$index").text(expected)), 8000)
            ?: error("Missing spelling $expected. Editor: ${editor().text}. Candidates: " +
                device.findObjects(By.res(Pattern.compile(".*candidate_[0-9]+")))
                    .map { Triple(it.resourceName, it.text, it.contentDescription) })
    }

    @Test fun selectRawSpellingAcrossChineseSchemes() {
        val driver = ImeDriver()
        for (scheme in listOf("全拼", "自然码", "小鹤")) {
            driver.launch()
            driver.openQuickSettings()
            driver.chooseScheme(scheme)
            driver.closeQuickSettings()
            driver.type("home")
            driver.spelling(0, "home").click()
            driver.expectText("home")
            assertTrue(driver.device.wait(Until.gone(By.res("spelling_candidate_0")), 8000))
        }
    }

    @Test fun selectAiHotwordsInMixedAndEnglishInput() {
        val driver = ImeDriver()
        for (scheme in listOf("全拼", "自然码", "小鹤")) {
            driver.launch()
            driver.openQuickSettings()
            driver.chooseScheme(scheme)
            driver.closeQuickSettings()
            driver.type("chatgpt")
            driver.spelling(0, "ChatGPT").click()
            driver.expectText("ChatGPT")
        }

        driver.launch()
        driver.tapKey("mode")
        driver.type("stabled")
        driver.spelling(0, "stabled")
        driver.spelling(1, "Stable Diffusion").click()
        driver.expectText("Stable Diffusion")
    }

    @Test fun selectEnglishCandidatesInWebSearchWithNoSuggestionsFlag() {
        val driver = ImeDriver()
        driver.launch("searchNoSuggestions")
        driver.type("home")
        driver.spelling(0, "home").click()
        driver.expectText("home")
        driver.tapKey("enter")
        assertTrue(driver.device.wait(Until.hasObject(By.res(driver.context.packageName, "probe_action")
            .text("action:${EditorInfo.IME_ACTION_SEARCH}")), 8000))

        driver.launch("searchNoSuggestions")
        driver.type("chatgpt")
        driver.spelling(0, "ChatGPT").click()
        driver.expectText("ChatGPT")

        driver.launch("searchNoSuggestions")
        driver.tapKey("mode")
        driver.type("hom")
        driver.spelling(1, "home").click()
        driver.expectText("home")
        driver.tapKey("space")
        driver.type("gemini")
        driver.spelling(1, "Gemini").click()
        driver.expectText("home Gemini")

        driver.launch("searchPassword")
        driver.type("home")
        assertTrue(driver.device.wait(Until.hasObject(By.text("密码输入 · 不记录选词")), 8000))
        assertTrue(driver.device.wait(Until.gone(By.res("spelling_candidate_0")), 8000))
    }

    @Test fun selectRawSingleLetterAlongsideDoublePinyinCandidates() {
        val driver = ImeDriver()
        for (scheme in listOf("自然码", "小鹤")) {
            driver.launch()
            driver.openQuickSettings()
            driver.chooseScheme(scheme)
            driver.closeQuickSettings()
            driver.type("m")
            driver.candidate("吗")
            driver.candidate("没")
            driver.candidate("么")
            driver.spelling(0, "m").click()
            driver.expectText("m")
            assertTrue(driver.device.wait(Until.gone(By.res("spelling_candidate_0")), 8000))
        }
    }

    @Test fun completeEnglishWithOriginalCase() {
        val driver = ImeDriver()
        driver.launch()
        driver.tapKey("mode")
        driver.type("hom")
        driver.spelling(0, "hom")
        driver.spelling(1, "home").click()
        driver.expectText("home")
        assertTrue(driver.device.wait(Until.gone(By.res("spelling_candidate_0")), 8000))
        driver.tapKey("space")
        driver.tapKey("shift")
        driver.type("hom")
        driver.spelling(1, "Home")
        driver.tapKey("space")
        driver.type("a")
        driver.expectText("home Hom a")
    }

    @Test fun selectOnlyHotwordsInEmail() {
        val driver = ImeDriver()
        driver.launch("email")
        driver.type("hom")
        driver.expectText("hom")
        assertTrue(driver.device.wait(Until.gone(By.res("spelling_candidate_0")), 8000))

        repeat(3) { driver.tapKey("delete") }
        driver.type("grok")
        driver.spelling(0, "Grok").click()
        driver.expectText("Grok")
    }
}
