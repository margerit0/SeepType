// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.engine.DataDeployer
import org.studyime.android.engine.EngineSnapshot
import org.studyime.android.engine.NativeCore
import org.studyime.android.engine.event
import org.studyime.android.settings.KeyboardPreferences

/** Complement the empty and learned fixtures from RustEngineBaselineTest. */
@RunWith(AndroidJUnit4::class)
class LegacyUserDbFixturesTest {
    @Test fun generateHistories() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("legacyUserDbFixtures") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.noBackupFilesDir, "migration-fixtures-${UUID.randomUUID()}")
        val resources = DataDeployer(context, root).prepare()
        val output = File(context.filesDir, "legacy-userdb-fixtures.zip")
        ZipOutputStream(output.outputStream().buffered()).use { archive ->
            fun snapshot(name: String, user: File) {
                val database = File(user, "cedict_study.userdb")
                check(File(database, "CURRENT").isFile)
                for (file in database.listFiles()!!.sortedBy { it.name }) {
                    if (file.name in setOf("LOCK", "LOG", "LOG.old")) continue
                    archive.putNextEntry(ZipEntry("$name/${file.name}"))
                    file.inputStream().use { it.copyTo(archive) }
                    archive.closeEntry()
                }
            }
            val older = File(root, "older")
            runEngine(resources, older, true) {
                repeat(2) { select("gongyuan", "公园") }
                repeat(24) { select("nihao", "你好") }
            }
            snapshot("older", older)
            runEngine(resources, older, false) {
                select("gongyuan", "公园")
                select("nihao", "你好")
            }
            snapshot("paused", older)
            val recent = File(root, "recent")
            runEngine(resources, recent, true) {
                select("gongyuan", "公园")
                repeat(24) { select("nihao", "你好") }
                select("gongyuan", "公园")
            }
            snapshot("recent", recent)
        }
        check(root.deleteRecursively())
    }

    private fun runEngine(resources: DataDeployer.Resources, user: File, learning: Boolean, run: Replay.() -> Unit) {
        user.mkdirs()
        val handle = NativeCore.create(resources.shared.path, user.path, resources.build.path)
        check(handle > 0)
        try {
            check("Rime 1.13.1" in NativeCore.version(handle))
            Replay(handle, learning).run()
        } finally {
            NativeCore.destroy(handle)
        }
    }

    private class Replay(private val handle: Long, learning: Boolean) {
        private fun send(name: String, vararg fields: Pair<String, Any>): EngineSnapshot {
            val request = event(name, *fields, "generation" to 1)
            return EngineSnapshot.parse(NativeCore.dispatch(handle, request.toString()))
        }

        init {
            val config = KeyboardPreferences(userLearning = learning)
            check(send("start", "config" to config.engineConfig(false, false, false)).userLearning == learning)
        }

        fun select(keys: String, word: String) {
            var value = send("clear")
            for (key in keys) value = send("key", "code" to key.code)
            val index = value.candidates.indexOfFirst { it.chinese == word }
            check(index >= 0)
            val selected = send("select", "revision" to value.revision, "index" to index)
            check(selected.input.isEmpty() && selected.commands.singleOrNull()?.text == word)
        }
    }
}
