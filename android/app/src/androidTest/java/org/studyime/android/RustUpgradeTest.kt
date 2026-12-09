// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.engine.DataDeployer
import org.studyime.android.engine.EngineSnapshot
import org.studyime.android.engine.NativeCore
import org.studyime.android.engine.event
import org.studyime.android.settings.KeyboardPreferences

@RunWith(AndroidJUnit4::class)
class RustUpgradeTest {
    @Test fun migratedSelectionPersistsAcrossNativeReopen() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("rustUpgradeFixture") == "recent")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val user = File(context.noBackupFilesDir, "rime/user")
        val legacy = File(user, "cedict_study.userdb")
        val active = File(user, "rust-userdb/active.db")
        assertTrue(File(legacy, "CURRENT").isFile)
        assertFalse(active.exists())
        fun source() = legacy.listFiles()!!.associate { file ->
            file.name to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
        }
        val original = source()
        val deployer = DataDeployer(context)
        fun open() = deployer.open(initialize = { NativeCore.create(it.shared.path, it.user.path) },
            close = NativeCore::destroy)
        val output = File.createTempFile("rust-upgrade-", ".tsv", context.cacheDir)
        fun rows(handle: Long): Set<String> {
            assertEquals(2, NativeCore.exportWordFrequency(handle, output.path))
            return output.readLines().filterNot { it.startsWith("#") }.toSet()
        }
        try {
            var handle = open()
            try {
                assertTrue(active.isFile)
                assertEquals(setOf("你好\tni hao\t24", "公园\tgong yuan\t2"), rows(handle))
                fun send(action: String, vararg fields: Pair<String, Any>): EngineSnapshot {
                    val json = event(action, *fields, "generation" to 1)
                    return EngineSnapshot.parse(NativeCore.dispatch(handle, json.toString()))
                }
                val config = KeyboardPreferences(schema = "study_flypy", userLearning = true)
                var state = send("start", "config" to config.engineConfig(false, false, false))
                for (key in "gsyr") state = send("key", "code" to key.code)
                val index = state.candidates.indexOfFirst { it.chinese == "公园" }
                assertTrue(index >= 0)
                val selected = send("select", "index" to index, "revision" to state.revision)
                assertEquals("公园", selected.commands.single().text)
                assertEquals(setOf("你好\tni hao\t24", "公园\tgong yuan\t3"), rows(handle))
            } finally { NativeCore.destroy(handle) }
            handle = open()
            try {
                assertEquals(setOf("你好\tni hao\t24", "公园\tgong yuan\t3"), rows(handle))
                assertEquals(original, source())
            } finally { NativeCore.destroy(handle) }
        } finally { output.delete() }
    }
}
