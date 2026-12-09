// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.engine.DataDeployer
import org.studyime.android.engine.EngineSnapshot
import org.studyime.android.engine.NativeCore
import org.studyime.android.engine.event
import org.studyime.android.settings.KeyboardPreferences

@RunWith(AndroidJUnit4::class)
class RustEngineComparisonTest {
    @Test fun replay() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("rustEngineComparison") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val root = File(context.noBackupFilesDir, "rust-compare-${UUID.randomUUID()}")
        val report = JSONObject().put("apkSha256", File(context.applicationInfo.sourceDir).sha256())
            .put("testApkSha256", File(instrumentation.context.applicationInfo.sourceDir).sha256())
            .put("fingerprint", Build.FINGERPRINT).put("abi", Build.SUPPORTED_ABIS.first())
        val archive = File(root, "input.zip").also { check(root.mkdirs()) }
        try {
            instrumentation.context.assets.open("generated/rust-m4-input.zip").use { input ->
                archive.outputStream().use { input.copyTo(it) }
            }
            report.put("inputSha256", archive.sha256())
            ZipInputStream(archive.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    check(entry.name == "tasks.json" || entry.name.matches(Regex("(empty|learned)/[A-Z0-9.a-z-]+")))
                    val destination = File(root, entry.name)
                    destination.parentFile!!.mkdirs()
                    destination.outputStream().use { input.copyTo(it) }
                }
            }
            val specification = JSONObject(File(root, "tasks.json").readText())
            val tasks = specification.getJSONArray("tasks")
            val pageSize = specification.getInt("pageSize")
            val pageLimit = specification.getInt("pageLimit")
            // The common test APK loads the real target APK's NativeCore in both runs.
            val create = NativeCore::class.java.methods.single { it.name == "create" }
            val legacy = create.parameterCount == 3
            check(legacy || create.parameterCount == 2)
            val deployer = DataDeployer(context, File(root, "runtime"))
            val beginDeploy = SystemClock.elapsedRealtimeNanos()
            val resources = deployer.prepare()
            report.put("resourceDeployNanos", SystemClock.elapsedRealtimeNanos() - beginDeploy)
                .put("manifestSha256", File(resources.directory, "manifest.json").sha256())
            val build = File(resources.directory, "build")
            if (legacy) {
                check(build.mkdirs())
                // The old inspection API otherwise withholds readings for entries without an English gloss.
                val details = File(resources.shared, "lua/study_details.lua")
                val original = details.readText()
                val guard = " and ctx:get_property(\"study_target_english\") ~= \"\""
                check(guard in original && original.indexOf(guard) == original.lastIndexOf(guard))
                details.writeText(original.replace(guard, ""))
                report.put("readingObserverSha256", details.sha256())
            }
            val states = JSONObject()
            val opens = JSONObject()
            report.put("states", states).put("engineOpenNanos", opens)
            for (state in listOf("empty", "learned")) {
                val rows = JSONArray()
                val openTimes = JSONArray()
                states.put(state, rows)
                opens.put(state, openTimes)
                repeat(6) { run ->
                    val user = File(root, "$state-$run").apply { check(mkdirs()) }
                    if (run != 0 || state == "learned") {
                        val source = File(root, state)
                        check(File(source, "CURRENT").isFile)
                        check(source.copyRecursively(File(user, "cedict_study.userdb")))
                    }
                    val arguments = if (legacy) arrayOf(resources.shared.path, user.path, build.path)
                        else arrayOf(resources.shared.path, user.path)
                    val beginOpen = SystemClock.elapsedRealtimeNanos()
                    val handle = create.invoke(NativeCore, *arguments) as Long
                    openTimes.put(SystemClock.elapsedRealtimeNanos() - beginOpen)
                    check(handle > 0) { "Could not open $state fixture $run" }
                    try {
                        report.put("engine", NativeCore.version(handle))
                        if (run == 1 || run == 2) {
                            val replay = Replay(handle, pageSize, pageLimit)
                            rows.put(JSONArray(List(tasks.length()) { replay.measure(tasks.getJSONObject(it)) }))
                        }
                    } finally {
                        NativeCore.destroy(handle)
                    }
                }
            }
        } finally {
            File(context.filesDir, "rust-m4-replay.json").writeText(report.toString())
            check(root.deleteRecursively())
        }
    }

    private fun File.sha256(): String {
        val sha = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                sha.update(buffer, 0, count)
            }
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    private class Replay(private val handle: Long, private val pageSize: Int, private val pageLimit: Int) {
        private var generation = 0L
        private var schema = ""
        private var operations = 0

        private fun send(command: JSONObject, timings: JSONArray? = null): EngineSnapshot {
            val request = command.put("generation", generation).toString()
            val begin = SystemClock.elapsedRealtimeNanos()
            val response = NativeCore.dispatch(handle, request)
            timings?.put(SystemClock.elapsedRealtimeNanos() - begin)
            return EngineSnapshot.parse(response)
        }

        private data class Match(val value: EngineSnapshot, val index: Int?, val rank: Int?, val reason: String)

        private fun find(initial: EngineSnapshot, word: String, reading: String, full: Boolean): Match {
            var value = initial
            var reason = "text-missing"
            for (page in 0 until pageLimit) {
                check(value.page == page && value.candidates.size <= pageSize)
                for ((index, candidate) in value.candidates.withIndex()) {
                    if (candidate.chinese != word) continue
                    value = send(event("inspect", "revision" to value.revision, "index" to index))
                    val target = value.target
                    if (target?.reading != reading) {
                        reason = if (target?.reading.isNullOrEmpty()) "reading-unavailable" else "different-reading"
                        continue
                    }
                    if (full && target.reason !in listOf("ready", "no-definition")) {
                        reason = target.reason
                        continue
                    }
                    return Match(value, index, page * pageSize + index + 1, "matched")
                }
                if (value.lastPage) break
                if (page == pageLimit - 1) return Match(value, null, null, "page-limit:$reason")
                operations++
                value = send(event("page", "backwards" to false, "revision" to value.revision))
            }
            return Match(value, null, null, reason)
        }

        fun measure(task: JSONObject): JSONObject {
            val next = task.getString("schema")
            if (next != schema) {
                schema = next
                generation++
                val options = KeyboardPreferences(schema = next, userLearning = false)
                check(send(event("start", "config" to options.engineConfig(false, false, false))).schema == next)
            }
            val keys = task.getString("input")
            var value = send(event("clear"))
            operations = 0
            val timings = JSONArray()
            val text = StringBuilder()
            var reason = "matched"
            for (key in keys) {
                value = send(event("key", "code" to key.code), timings)
                operations++
                if (value.commands.isNotEmpty()) {
                    reason = "editor-command-during-keys"
                    break
                }
            }
            val row = JSONObject().put("id", task.getString("id"))
                .put("firstPage", JSONArray(value.candidates.map { it.chinese })).put("keyNanos", timings)
            if (reason == "matched" && value.input != keys) reason = "different-input"
            val path = task.optJSONArray("segments")
            var rank: Int? = null
            val steps = path?.length() ?: 1
            for (step in 0 until steps) {
                if (reason != "matched") break
                val target = path?.getJSONObject(step) ?: task
                val match = find(value, target.getString("chinese"), target.getString("reading"), full = path == null)
                if (path == null) rank = match.rank
                reason = match.reason
                val index = match.index ?: break
                operations++
                value = send(event("select", "revision" to match.value.revision, "index" to index))
                if (step < steps - 1 && (value.commands.isNotEmpty() || value.input.isEmpty())) reason = "premature-commit"
                value.commands.filter { it.kind == "commit" }.forEach { text.append(it.text) }
            }
            if (reason == "matched" && (value.input.isNotEmpty() || text.toString() != task.getString("chinese"))) reason = "wrong-commit"
            return row.put("rank", rank ?: JSONObject.NULL).put("operations", operations)
                .put("success", reason == "matched").put("reason", reason)
        }
    }
}
