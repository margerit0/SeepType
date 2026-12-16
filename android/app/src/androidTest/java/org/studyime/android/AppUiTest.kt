// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.content.Intent
import android.widget.EditText
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.clipboard.ClipboardHistoryRepository
import org.studyime.android.settings.KeyboardPreferences
import org.studyime.android.settings.KeyboardSkin
import org.studyime.android.settings.Preferences

@RunWith(AndroidJUnit4::class)
class AppUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var preferences: Preferences
    private lateinit var originalPreferences: KeyboardPreferences
    private lateinit var clipboard: ClipboardHistoryRepository
    private var originalClipboardEnabled = false

    @Before fun prepare() {
        preferences = Preferences.get(rule.activity)
        clipboard = ClipboardHistoryRepository.get(rule.activity)
        rule.waitUntil(5000) { clipboard.state.value.loaded }
        originalClipboardEnabled = clipboard.state.value.history.enabled
        rule.runOnIdle {
            originalPreferences = preferences.state.value
            preferences.update {
                KeyboardPreferences(theme = "light", skin = KeyboardSkin.SOFT_POP, reduceMotion = true)
            }
        }
    }

    @After fun restore() {
        rule.activityRule.scenario.onActivity { preferences.update { originalPreferences } }
        clipboard.setEnabled(originalClipboardEnabled)
        rule.waitUntil(5000) { clipboard.state.value.history.enabled == originalClipboardEnabled }
    }

    @Test fun aboutAndLicenseBackReturnToSettings() {
        openSettings()
        rule.onNodeWithText("词库、隐私与开源许可").performScrollTo().performClick()
        rule.onNodeWithText("关于 Seep Type").assertExists()
        rule.onNodeWithText("软件源码").performScrollTo().performClick()
        rule.onNodeWithText("开源许可").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("关于 Seep Type").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("键盘设置").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithContentDescription("设置").assertExists()
    }

    @Test fun keyboardSettingsIntentNavigatesAnExistingActivityRepeatedly() {
        fun requestSettings() {
            rule.activityRule.scenario.onActivity { activity ->
                activity.startActivity(
                    Intent(activity, MainActivity::class.java)
                        .putExtra("screen", "settings")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            rule.onNodeWithText("键盘设置").assertExists()
        }
        requestSettings()
        rule.onNodeWithText("词库、隐私与开源许可").performScrollTo().performClick()
        rule.onNodeWithText("关于 Seep Type").assertExists()
        requestSettings()
    }

    @Test fun practicePreservesTextAcrossAppearanceAndRecreationThenClearsBothEditors() {
        rule.onNodeWithTag("practice_button").performScrollTo().performClick()
        val note = "公园\ncoffee"
        val singleLine = "hello"
        rule.runOnIdle {
            rule.activity.findViewById<EditText>(R.id.practice_editor).setText(note)
            rule.activity.findViewById<EditText>(R.id.secondary_editor).setText(singleLine)
            preferences.update { it.copy(theme = "dark", skin = KeyboardSkin.DEFAULT) }
        }
        assertEditors(note, singleLine)
        rule.onNodeWithText("${note.length} 字").assertExists()

        rule.activityRule.scenario.recreate()
        rule.onNodeWithText("随手记").assertExists()
        assertEditors(note, singleLine)
        rule.onNodeWithText("${note.length} 字").assertExists()

        rule.onNodeWithContentDescription("清空内容").performClick()
        assertEditors("", "")
        rule.onNodeWithText("0 字").assertExists()
    }

    @Test fun accessibilityCanAdjustBothSlidersAndPersistTheSelectedStops() {
        openSettings()
        var changed = false
        rule.onNodeWithContentDescription("键盘高度").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { changed = it(1.19f) }
        assertTrue(changed)
        rule.runOnIdle { assertEquals(1.2f, preferences.state.value.keyHeight, 0f) }
        rule.onNodeWithContentDescription("键盘高度").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1.2f, 0.9f..1.2f, 2),
            ),
        )
        rule.onNodeWithContentDescription("显示字号").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(1.3f)) }
        rule.runOnIdle { assertEquals(1.3f, preferences.state.value.textScale, 0f) }
        rule.onNodeWithContentDescription("显示字号").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1.3f, 1.0f..1.3f, 2),
            ),
        )
    }

    @Test fun clipboardConnectionFieldsRemainEditableAndLabeledAfterTyping() {
        enableClipboard()
        openSettings()
        rule.onNodeWithText("输入邀请码").performScrollTo().performClick()
        rule.onNodeWithTag("clipboard_sync_connect").assertIsNotEnabled()
        rule.onNodeWithTag("clipboard_sync_address").performScrollTo()
            .assert(hasSetTextAction())
            .performTextInput("127.0.0.1")
        rule.onNodeWithTag("clipboard_sync_code").performScrollTo()
            .assert(hasSetTextAction())
            .performTextInput("synthetic-invitation")
        rule.onNodeWithTag("clipboard_sync_address")
            .assertContentDescriptionEquals("对方的局域网或 Tailscale 地址")
        rule.onNodeWithTag("clipboard_sync_code").assertContentDescriptionEquals("邀请码")
        rule.onNodeWithTag("clipboard_sync_connect").assertIsEnabled()
    }

    @Test fun skinAppearanceAndIndependentLearningSettingsPersist() {
        openSettings()
        rule.onNodeWithTag("settings_skin_soft-pop").assertIsSelected()
        rule.onNodeWithTag("settings_skin_default").performClick().assertIsSelected()
        rule.onNodeWithText("深色").performClick()
        rule.onNodeWithText("显示英文释义").performScrollTo().performClick()
        rule.runOnIdle {
            val current = preferences.state.value
            assertEquals(KeyboardSkin.DEFAULT, current.skin)
            assertEquals("dark", current.theme)
            assertEquals(false, current.showEnglish)
            assertEquals(true, current.userLearning)
        }
        rule.onNodeWithText("记住中文选词习惯").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(false, preferences.state.value.userLearning) }
    }

    @Test fun clipboardDisableRequiresConfirmationAndCancelPreservesHistory() {
        enableClipboard()
        openSettings()
        rule.onNodeWithTag("settings_clipboard_toggle").performScrollTo().performClick()
        rule.onNodeWithText("关闭并清空历史？").assertExists()
        assertTrue(clipboard.state.value.history.enabled)
        rule.onNodeWithText("取消").performClick()
        assertTrue(clipboard.state.value.history.enabled)
        rule.onNodeWithTag("settings_clipboard_toggle").performClick()
        rule.onNodeWithTag("settings_clipboard_confirm").performClick()
        rule.waitUntil(5000) { !clipboard.state.value.history.enabled }
        assertTrue(clipboard.state.value.history.entries.isEmpty())
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription("设置").performClick()
        rule.onNodeWithText("键盘设置").assertExists()
    }

    private fun enableClipboard() {
        clipboard.setEnabled(true)
        rule.waitUntil(5000) { clipboard.state.value.history.enabled }
    }

    private fun assertEditors(note: String, singleLine: String) {
        rule.runOnIdle {
            assertEquals(note, rule.activity.findViewById<EditText>(R.id.practice_editor).text.toString())
            assertEquals(singleLine, rule.activity.findViewById<EditText>(R.id.secondary_editor).text.toString())
        }
    }
}
