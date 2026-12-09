// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Observable editor commits against a separately installed Release IME. */
@RunWith(AndroidJUnit4::class)
class RustReleaseHistoryTest {
    @Test fun replay() {
        val phase = InstrumentationRegistry.getArguments().getString("releaseHistory")
        assumeTrue(phase in listOf("seed", "read", "learn"))
        val driver = ImeDriver()
        check(driver.imePackage != driver.context.packageName)
        val report = JSONObject().put("phase", phase).put("imePackage", driver.imePackage)
        var commits = 0
        try {
            driver.launch()
            val words = when (phase) {
                "seed" -> listOf("gongyuan" to "公园", "nihao" to "你好", "gongyuan" to "公园")
                "learn" -> listOf("gongyuan" to "公园")
                else -> emptyList()
            }
            if (words.isEmpty()) {
                driver.type("gongyuan")
                driver.candidate("公园")
                driver.tapKey("space")
                driver.expectText("gongyuan")
                commits++
            }
            for ((keys, word) in words) {
                driver.editor().text = ""
                driver.type(keys)
                driver.candidate(word).click()
                driver.expectText(word)
                commits++
            }
            report.put("passed", true)
        } finally {
            report.put("editorCommits", commits)
            File(driver.context.filesDir, "rust-release-history.json").writeText(report.toString())
        }
    }
}
