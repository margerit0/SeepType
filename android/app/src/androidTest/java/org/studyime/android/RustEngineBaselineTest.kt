// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
class RustEngineBaselineTest {
    @Test fun replayPinnedRime() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("rustEngineBaseline") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val taskBytes = instrumentation.context.assets.open("generated/rust-baseline-tasks.json").use { it.readBytes() }
        val specification = JSONObject(taskBytes.toString(Charsets.UTF_8))
        val tasks = specification.getJSONArray("tasks").objects()
        val root = File(context.noBackupFilesDir, "rust-baseline-${UUID.randomUUID()}")
        val resources = DataDeployer(context, root).prepare()

        // Extend the existing inspect response to include readings with no English gloss.
        // Only this test's deployed copy changes. Type, paging and selection use the old engine.
        val details = File(resources.shared, "lua/study_details.lua")
        val original = details.readText()
        val englishGuard = " and ctx:get_property(\"study_target_english\") ~= \"\""
        check(englishGuard in original && original.indexOf(englishGuard) == original.lastIndexOf(englishGuard))
        details.writeText(original.replace(englishGuard, ""))

        val dbName = "cedict_study.userdb"
        val snapshots = linkedMapOf("empty" to File(root, "empty"), "learned" to File(root, "learned"))
        var engine = ""
        val seedUser = resources.user
        withEngine(resources, seedUser) { handle ->
            engine = NativeCore.version(handle)
            check("Rime 1.13.1" in engine)
            Replay(handle, 9, 100).start("study")
            check(NativeCore.exportWordFrequency(handle, File(root, "empty.tsv").path) == 0)
        }
        File(seedUser, dbName).copySnapshot(snapshots.getValue("empty"))
        withEngine(resources, seedUser) { handle ->
            val replay = Replay(handle, 9, 100)
            replay.start("study_flypy", learning = true)
            replay.seed("nihc", "拟好", listOf("拟" to "ni", "好" to "hao"))
            replay.start("study", learning = true)
            repeat(3) { replay.seed("mingchao", "鸣潮", listOf("鸣潮" to "ming chao")) }
            replay.seed("hai", "还", listOf("还" to "hai"))
            replay.seed("huan", "还", listOf("还" to "huan"))
            replay.seed("gongyuan", "公园", listOf("公园" to "gong yuan"))
            val park = replay.type("gongyuan")
            val (page, index, _, _) = replay.find(park, "公园", "gong yuan", full = true)
            val inspected = replay.inspect(page, checkNotNull(index))
            val forgotten = replay.send(event("forget", "token" to checkNotNull(inspected.target).token))
            check(forgotten.commands.isEmpty())
            val output = File(root, "learned.tsv")
            check(NativeCore.exportWordFrequency(handle, output.path) == 4)
            check(output.readLines().filterNot { it.startsWith("#") }.toSet() ==
                setOf("拟好\tni hao\t1", "鸣潮\tming chao\t3", "还\thai\t1", "还\thuan\t1"))
        }
        File(seedUser, dbName).copySnapshot(snapshots.getValue("learned"))

        val observations = JSONObject()
        for ((state, source) in snapshots) {
            val runs = JSONArray()
            repeat(2) { number ->
                val user = File(root, "$state-replay-$number")
                source.copySnapshot(File(user, dbName))
                val rows = withEngine(resources, user) { handle ->
                    val replay = Replay(handle, specification.getInt("pageSize"), specification.getInt("pageLimit"))
                    tasks.map(replay::measure)
                }
                runs.put(JSONArray(rows))
                android.util.Log.i("StudyVerification", "Rust M0 $state replay ${number + 1} completed")
            }
            observations.put(state, runs)
        }
        val report = JSONObject()
            .put("engine", engine)
            .put("device", JSONObject().put("fingerprint", Build.FINGERPRINT)
                .put("api", Build.VERSION.SDK_INT).put("abis", JSONArray(Build.SUPPORTED_ABIS.toList())))
            .put("apkSha256", File(context.applicationInfo.sourceDir).sha256())
            .put("manifestSha256", File(resources.directory, "manifest.json").sha256())
            .put("tasksSha256", taskBytes.inputStream().sha256())
            .put("readingObserverSha256", details.sha256())
            .put("replays", observations)
        val archive = File(context.filesDir, "rust-engine-baseline.zip")
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("observations.json"))
            zip.write(report.toString().toByteArray())
            zip.closeEntry()
            for ((state, source) in snapshots) {
                for (file in source.listFiles()!!.sortedBy { it.name }) {
                    zip.putNextEntry(ZipEntry("$state/${file.name}"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        check(root.deleteRecursively())
    }

    private fun <T> withEngine(resources: DataDeployer.Resources, user: File, action: (Long) -> T): T {
        user.mkdirs()
        val handle = NativeCore.create(resources.shared.path, user.path, resources.build.path)
        check(handle > 0)
        try {
            return action(handle)
        } finally {
            NativeCore.destroy(handle)
        }
    }

    private fun File.copySnapshot(output: File) {
        check(File(this, "CURRENT").isFile)
        check(output.mkdirs())
        // Lock and diagnostic logs do not participate in the database view.
        listFiles()!!.filter { it.name !in setOf("LOCK", "LOG", "LOG.old") }.forEach {
            check(it.isFile)
            it.copyTo(File(output, it.name))
        }
    }

    private fun File.sha256() = inputStream().sha256()
    private fun java.io.InputStream.sha256(): String = use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun JSONArray.objects() = List(length(), ::getJSONObject)

    private class Replay(private val handle: Long, private val pageSize: Int, private val pageLimit: Int) {
        private var generation = 0L
        private var schema = ""
        private var operations = 0

        fun send(command: JSONObject): EngineSnapshot =
            EngineSnapshot.parse(NativeCore.dispatch(handle, command.put("generation", generation).toString()))

        fun start(next: String, learning: Boolean = false) {
            schema = next
            generation++
            val config = KeyboardPreferences(schema = next, userLearning = learning)
            check(send(event("start", "config" to config.engineConfig(false, false, false))).schema == next)
        }

        fun type(keys: String): EngineSnapshot {
            var value = send(event("clear"))
            operations = 0
            for (key in keys) {
                operations++
                value = send(event("key", "code" to key.code))
                check(value.commands.isEmpty()) { "Unexpected editor command while typing $keys" }
            }
            return value
        }

        fun inspect(value: EngineSnapshot, index: Int) =
            send(event("inspect", "revision" to value.revision, "index" to index))

        data class Match(val value: EngineSnapshot, val index: Int?, val rank: Int?, val reason: String)

        fun find(initial: EngineSnapshot, word: String, reading: String, full: Boolean): Match {
            var value = initial
            var reason = "text-missing"
            for (page in 0 until pageLimit) {
                check(value.page == page && value.candidates.size <= pageSize)
                for ((index, candidate) in value.candidates.withIndex()) {
                    if (candidate.chinese != word) continue
                    value = inspect(value, index)
                    val target = value.target
                    if (target?.reading != reading) {
                        reason = if (target?.reading.isNullOrEmpty()) "reading-unavailable" else "different-reading"
                        continue
                    }
                    if (full && target.reason !in setOf("ready", "no-definition")) {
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

        private fun select(match: Match): EngineSnapshot {
            operations++
            return send(event("select", "revision" to match.value.revision, "index" to checkNotNull(match.index)))
        }

        fun seed(keys: String, word: String, segments: List<Pair<String, String>>) {
            var value = type(keys)
            for ((index, segment) in segments.withIndex()) {
                val match = find(value, segment.first, segment.second, full = segments.size == 1)
                check(match.index != null) { "Seed $word: ${match.reason}" }
                value = select(match)
                if (index < segments.lastIndex) check(value.commands.isEmpty() && value.input.isNotEmpty())
            }
            check(committed(value, word)) { "Seed did not commit $word" }
        }

        private fun committed(value: EngineSnapshot, word: String) =
            value.input.isEmpty() && value.commands.singleOrNull()?.let { it.kind == "commit" && it.text == word } == true

        fun measure(task: JSONObject): JSONObject {
            val next = task.getString("schema")
            if (next != schema) start(next)
            val keys = task.getString("input")
            var value = type(keys)
            val first = JSONArray(value.candidates.map { it.chinese })
            val observation = JSONObject().put("id", task.getString("id")).put("firstPage", first)
            if (value.input != keys) {
                return observation.put("rank", JSONObject.NULL).put("operations", operations)
                    .put("success", false).put("reason", "different-input")
            }
            val path = task.optJSONArray("segments")
            val word = task.getString("chinese")
            var rank: Int? = null
            var reason = "matched"
            for (step in 0 until (path?.length() ?: 1)) {
                val target = path?.getJSONObject(step) ?: task
                val match = find(value, target.getString("chinese"), target.getString("reading"), full = path == null)
                if (path == null) rank = match.rank
                reason = match.reason
                if (match.index == null) break
                value = select(match)
                if (path != null && step < path.length() - 1 && (value.commands.isNotEmpty() || value.input.isEmpty())) {
                    reason = "premature-commit"
                    break
                }
            }
            val success = reason == "matched" && committed(value, word)
            if (!success && reason == "matched") reason = "wrong-commit"
            return observation.put("rank", rank ?: JSONObject.NULL)
                .put("operations", operations).put("success", success).put("reason", reason)
        }
    }
}
