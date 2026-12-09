// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.studyime.android.engine.*
import org.studyime.android.settings.KeyboardPreferences

/** Every candidate below comes through Kotlin -> JNI -> Rust -> Rime -> Lua. */
@RunWith(AndroidJUnit4::class)
class NativeEngineTest {
    @Test fun realEngineRegressionAndSessionGuards() {
        PhoneForeground.start()
        val executor = Executors.newSingleThreadExecutor()
        try { executor.submit { runCases() }.get(15, TimeUnit.MINUTES) }
        finally { executor.shutdownNow() }
    }

    private fun runCases() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val root = File(context.noBackupFilesDir, "verification-${SystemClock.elapsedRealtime()}")
        val deployer = DataDeployer(context, root)
        val started = SystemClock.elapsedRealtime()
        val resources = deployer.prepare()
        var handle = NativeCore.create(resources.shared.path, resources.user.path, resources.build.path)
        assertTrue(handle > 0)
        deployer.markReady(resources)
        val startupMs = SystemClock.elapsedRealtime() - started
        var generation = 1L
        var config = KeyboardPreferences(userLearning = false)
        val report = JSONObject().put("scope", "Android native release libraries in a debug instrumentation APK; synthetic, isolated user dictionary")
            .put("fingerprint", Build.FINGERPRINT).put("api", Build.VERSION.SDK_INT)
            .put("abis", JSONArray(Build.SUPPORTED_ABIS.toList())).put("engine", NativeCore.version(handle))
            .put("resourceVersion", resources.version).put("firstDeploymentMs", startupMs)
        val checks = JSONArray()
        val regressions = JSONArray()
        val latency = mutableListOf<Double>()
        report.put("checks", checks).put("wordRegressions", regressions)
        fun check(name: String, passed: Boolean) {
            checks.put(JSONObject().put("name", name).put("passed", passed))
            assertTrue(name, passed)
        }
        fun send(command: JSONObject): EngineSnapshot {
            command.put("generation", generation)
            val start = SystemClock.elapsedRealtimeNanos()
            val result = EngineSnapshot.parse(NativeCore.dispatch(handle, command.toString()))
            latency.add((SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0)
            return result
        }
        fun start() = send(event("start", "config" to config.engineConfig(false, false, false)))
        fun clear() = send(event("clear"))
        fun type(input: String): EngineSnapshot {
            var value = clear()
            for (char in input) value = send(event("key", "code" to char.code))
            return value
        }
        fun find(initial: EngineSnapshot, word: String): Pair<EngineSnapshot, Int> {
            var value = initial
            repeat(100) {
                val index = value.candidates.indexOfFirst { it.chinese == word }
                if (index >= 0) return value to index
                if (value.lastPage) error("Missing candidate: $word")
                value = send(event("page", "backwards" to false, "revision" to value.revision))
            }
            error("Candidate page budget exhausted: $word")
        }
        fun scheme(name: String, learning: Boolean = false) {
            clear()
            config = config.copy(schema = name, userLearning = learning)
            send(event("configure", "config" to config.engineConfig(false, false, false)))
        }
        fun inspect(value: EngineSnapshot, index: Int) = send(event("inspect", "index" to index, "revision" to value.revision))
        fun exportedWords(): List<List<String>> {
            val output = File(root, "frequency.tsv")
            val count = NativeCore.exportWordFrequency(handle, output.path)
            val rows = output.readLines().filterNot { it.startsWith("#") }.map { it.split('\t') }
            assertEquals(count, rows.size)
            return rows
        }
        val details = WordDetails { file -> context.assets.open(file).bufferedReader(Charsets.UTF_8).use { it.readText() } }

        try {
            check("An unused user dictionary exports zero rows before the first editor", exportedWords().isEmpty())
            start()
            check("Kotlin loads Rust and fixed Rime/Lua", NativeCore.version(handle).contains("Rime 1.13.1"))
            check("Invalid opaque handles are rejected at JNI boundary", runCatching {
                NativeCore.dispatch(-1, event("read", "generation" to generation).toString())
            }.isFailure)
            check("A second native owner cannot initialize the process twice", runCatching {
                NativeCore.create(resources.shared.path, resources.user.path, resources.build.path)
            }.isFailure)
            val foreign = Executors.newSingleThreadExecutor()
            try {
                check("JNI rejects use from a foreign worker thread", foreign.submit<Boolean> {
                    runCatching { NativeCore.dispatch(handle, event("read", "generation" to generation).toString()) }.isFailure
                }.get(5, TimeUnit.SECONDS))
            } finally { foreign.shutdownNow() }
            val smoke = type("gongyuan")
            check("P0 returns real park candidate and Lua annotation", smoke.candidates.any { it.chinese == "公园" && it.english == "park" })
            for ((schema, fullCode) in listOf("study_double_pinyin" to "xmzl", "study_flypy" to "xmzd")) {
                scheme(schema)
                val abbreviated = type("xz")
                check("$schema suggests 现在 first for xz", abbreviated.candidates.firstOrNull()?.chinese == "现在")
                val selected = send(event("select", "index" to 0, "revision" to abbreviated.revision))
                check("$schema commits the entire xz candidate", selected.input.isEmpty() && selected.commands.singleOrNull()?.text == "现在")
                check("$schema accepts an explicit separator in x'z", type("x'z").candidates.firstOrNull()?.chinese == "现在")
                check("$schema still resolves the full code $fullCode", type(fullCode).candidates.firstOrNull()?.chinese == "现在")
                check("$schema gives the complete xs syllable precedence", type("xs").candidates.firstOrNull()?.chinese == "胸")
                check("$schema offers 让 for rh", type("rh").candidates.firstOrNull()?.chinese == "让")
                check("$schema offers 我 for w", type("w").candidates.firstOrNull()?.chinese == "我")
                val mixed = type("rhw")
                check("$schema offers 让我 first for rhw",
                    mixed.input == "rhw" && mixed.candidates.firstOrNull()?.chinese == "让我")
                val mixedSelection = send(event("select", "index" to 0, "revision" to mixed.revision))
                check("$schema commits 让我 in one selection", mixedSelection.input.isEmpty() && mixedSelection.commands.singleOrNull()?.text == "让我")
                check("$schema still offers 让我 with fully spelled wo", type("rhwo").candidates.firstOrNull()?.chinese == "让我")
                check("$schema gives 让步 precedence for rhb", type("rhb").candidates.firstOrNull()?.chinese == "让步")
                val threeKeys = type("rhn")
                check("$schema ranks rh + n and then rh first for rhn",
                    threeKeys.candidates.take(2).map { it.chinese } == listOf("让你", "让"))
                val partialRang = send(event("select", "index" to 1, "revision" to threeKeys.revision))
                check("$schema retains n after selecting the first syllable",
                    partialRang.commands.isEmpty() && partialRang.candidates.firstOrNull()?.chinese == "你")
                val completion = send(event("select", "index" to 0, "revision" to partialRang.revision))
                check("$schema commits both separately selected syllables", completion.commands.singleOrNull()?.text == "让你")
                val flypy = schema == "study_flypy"
                val douSuanCode = if (flypy) "dzsr" else "dbsr"
                val douSuan = type(douSuanCode)
                check("$schema displays both complete syllables for $douSuanCode",
                    douSuan.preedit == "dou suan" && douSuan.candidates.firstOrNull()?.chinese == "都算")
                val douSuanSelection = send(event("select", "index" to 0, "revision" to douSuan.revision))
                check("$schema commits 都算 and consumes both syllables",
                    douSuanSelection.input.isEmpty() && douSuanSelection.commands.singleOrNull()?.text == "都算")

                val yinLangCode = if (flypy) "yblh" else "ynlh"
                val yinLang = type(yinLangCode)
                val yinLangWords = yinLang.candidates.map { it.chinese }
                check("$schema displays yin lang and offers 银狼 first",
                    yinLang.preedit == "yin lang" && yinLangWords.firstOrNull() == "银狼")
                val splitPairWords = listOf("银莲花", "亚巴郎", "亚伯拉罕", "已被拉黑", "用不了", "饮料", "引领")
                check("$schema shows complete yin prefixes ahead of matches that split pairs for $yinLangCode",
                    "银" in yinLangWords && splitPairWords.none { it in yinLangWords })

                val niw = type("niw")
                val niwWords = niw.candidates.map { it.chinese }
                check("$schema ranks a leading exact syllable ahead of three initials",
                    "你我" in niwWords && "你" in niwWords && niwWords.indexOf("你我") < niwWords.indexOf("你") &&
                        ("黏稠物" !in niwWords || niwWords.indexOf("你") < niwWords.indexOf("黏稠物")))
                check("$schema retains three-initial candidates on later pages", find(niw, "黏稠物").first.page > 0)
                check("$schema still offers 儿 for er", type("er").candidates.any { it.chinese == "儿" })

                val singleInitial = type("m")
                val completions = singleInitial.candidates.map { it.chinese }
                check("$schema offers common completions for m", completions.containsAll(listOf("吗", "没", "么")))
                check("$schema keeps syllabic m as a later candidate", find(singleInitial, "呣").first.page > 0)
                for ((code, word) in listOf("mhg" to "芒果", "dslem" to "懂了吗", "dslm" to "懂了吗")) {
                    val result = type(code)
                    val (page, index) = find(result, word)
                    check("$schema offers $word on the first page for $code",
                        page.page == 0 && (code == "dslm" || index == 0))
                    val selection = send(event("select", "index" to index, "revision" to page.revision))
                    check("$schema commits $word for $code", selection.input.isEmpty() && selection.commands.singleOrNull()?.text == word)
                }
                check("$schema offers 懂了吗 with its complete code", type("dslema").candidates.firstOrNull()?.chinese == "懂了吗")
            }
            val cases = JSONArray(instrumentation.context.assets.open("generated/engine-cases.json").bufferedReader().use { it.readText() })
            val manifest = context.assets.open("generated/manifest.json").bufferedReader().use { JSONObject(it.readText()) }
            assertEquals(manifest.getInt("englishRegressionCases"), cases.length())
            val coverage = (0 until cases.length()).map(cases::getJSONObject).groupBy { it.getString("schema") }
            assertEquals(setOf("study", "study_double_pinyin", "study_flypy"), coverage.keys)
            coverage.values.forEach { group ->
                assertEquals(setOf("legacy-preview", "expansion", "supplemental", "reading-sensitive"),
                    group.map { it.getString("coverage") }.toSet())
            }
            var failures = 0
            for (number in 0 until cases.length()) {
                val case = cases.getJSONObject(number)
                val record = JSONObject(case.toString())
                try {
                    if (config.schema != case.getString("schema")) scheme(case.getString("schema"))
                    var (value, index) = find(type(case.getString("input")), case.getString("chinese"))
                    assertEquals(case.getString("english"), value.candidates[index].english)
                    value = inspect(value, index)
                    val target = value.target!!
                    assertEquals("ready", target.reason)
                    assertEquals(case.getString("english"), target.english)
                    if (target.chinese == "还") {
                        val (code, pinyin) = if (target.english == "even") "hai" to "hái" else "huan" to "huán"
                        assertEquals(code, target.reading)
                        val rich = details.enrich(target)
                        assertEquals(pinyin, rich.pinyin)
                        val expectedSenses = if (code == "hai") listOf("even", "yet") else listOf("return")
                        assertEquals(expectedSenses, rich.senses.map { it.english })
                        val defaultSense = rich.senses.first()
                        assertEquals(target.english, defaultSense.english)
                        assertTrue(defaultSense.exampleEn.isNotBlank())
                    }
                    val english = send(event("english", "token" to target.token))
                    assertEquals(case.getString("english"), english.commands.single().text)
                    assertTrue(english.input.isEmpty())
                    assertTrue(send(event("english", "token" to target.token)).commands.isEmpty())
                    val chineseTarget = find(type(case.getString("input")), case.getString("chinese"))
                    val chinese = send(event("select", "index" to chineseTarget.second, "revision" to chineseTarget.first.revision))
                    assertEquals(case.getString("chinese"), chinese.commands.single().text)
                    assertTrue(chinese.input.isEmpty())
                    record.put("passed", true)
                } catch (error: AssertionError) {
                    failures++
                    record.put("passed", false).put("error", error.message)
                } catch (error: Exception) {
                    failures++
                    record.put("passed", false).put("error", error.message)
                }
                regressions.put(record)
                if ((number + 1) % 50 == 0) android.util.Log.i("StudyVerification", "Synthetic engine cases: ${number + 1}/${cases.length()}; failures=$failures")
            }
            check("${cases.length()} dictionary annotations and Chinese/English commits", failures == 0)

            scheme("study")
            val (solve, solveIndex) = find(type("jiejue"), "解决")
            val richInspection = inspect(solve, solveIndex)
            val base = richInspection.target!!
            val enriched = details.enrich(base)
            check("Details use the genuine reading and keep the engine default first", base.reading == "jie jue" &&
                enriched.pinyin == "jiějué" && enriched.senses.map { it.english } == listOf("solve", "settle"))
            check("Inspecting and adding display data do not commit or alter the composition", richInspection.commands.isEmpty() &&
                richInspection.input == solve.input && enriched.english == base.english)
            check("Missing detail assets fall back to the native target", WordDetails { throw java.io.IOException() }.enrich(base) == base)
            check("A sidecar with a different default is ignored", details.enrich(base.copy(english = "resolve")).senses.isEmpty())
            for ((input, chinese) in listOf("nv" to "女", "lvse" to "绿色", "ertong" to "儿童", "xi'an" to "西安", "nh" to "你好")) {
                val located = find(type(input), chinese)
                check("Full pinyin special spelling $input resolves $chinese", located.first.candidates[located.second].chinese == chinese)
            }
            for ((code, name) in listOf(' '.code to "Space", 0xff0d to "Enter")) {
                val composing = type("nihao")
                check("$name has Chinese candidates before committing spelling", composing.candidates.isNotEmpty())
                val committed = send(event("key", "code" to code))
                val command = committed.commands.single()
                check("$name commits raw pinyin and clears composition", command.kind == "commit" && command.text == "nihao" &&
                    committed.input.isEmpty() && committed.candidates.isEmpty())
            }
            var deleting = type("gongyuan")
            repeat(8) { deleting = send(event("key", "code" to 0xff08)) }
            check("Repeated deletion removes composition before touching editor text", deleting.input.isEmpty() && deleting.commands.isEmpty())
            check("Deletion on empty composition requests one editor deletion", send(event("key", "code" to 0xff08)).commands.single().kind == "delete")
            var (word, index) = find(type("gongyuan"), "公园")
            var inspected = inspect(word, index)
            val oldToken = inspected.target!!.token
            val originalInput = inspected.input
            config = config.copy(showEnglish = false)
            val hidden = send(event("configure", "config" to config.engineConfig(false, false, false)))
            check("English toggle preserves input and selected Chinese", hidden.input == originalInput &&
                hidden.candidates[hidden.highlighted].chinese == "公园" && hidden.candidates.all { it.english.isEmpty() })
            check("Closed English row invalidates old target", send(event("english", "token" to oldToken)).commands.isEmpty())
            config = config.copy(showEnglish = true)
            send(event("configure", "config" to config.engineConfig(false, false, false)))

            val partial = find(type("nihaoma"), "你好")
            inspected = inspect(partial.first, partial.second)
            check("Partial composition disables English", inspected.target!!.reason == "partial-composition")
            val rejected = send(event("english", "token" to inspected.target!!.token))
            check("Rejected partial action retains the remaining input", rejected.commands.isEmpty() && rejected.input == "nihaoma")

            word = type("gongyuan")
            word = send(event("caret", "position" to 3))
            inspected = inspect(word, word.highlighted)
            check("Caret away from end disables English", inspected.target!!.reason == "partial-composition")
            check("Caret rejection keeps composition", send(event("english", "token" to inspected.target!!.token)).input == "gongyuan")

            word = type("gongyuan")
            val stale = word.revision
            send(event("key", "code" to 'm'.code))
            val staleSelect = send(event("select", "index" to 0, "revision" to stale))
            check("Stale Chinese candidate cannot commit newer input", staleSelect.commands.isEmpty() && staleSelect.input == "gongyuanm")
            generation++
            start()
            val late = EngineSnapshot.parse(NativeCore.dispatch(handle, event("key", "code" to 'a'.code, "generation" to generation - 1).toString()))
            check("Old editor generation cannot type into new editor", late.input.isEmpty() && late.commands.isEmpty())

            generation++
            val secure = send(event("start", "config" to config.engineConfig(false, true, true)))
            val password = send(event("key", "code" to 'n'.code))
            check("Password bypasses engine learning and annotations", secure.asciiMode && !secure.showEnglish && !secure.userLearning &&
                password.commands.single().text == "n" && password.input.isEmpty())
            generation++
            val privateEditor = send(event("start", "config" to config.engineConfig(false, false, true)))
            check("No-personalized-learning flag preserves English feature", !privateEditor.userLearning && privateEditor.showEnglish)
            generation++
            start()

            scheme("study_flypy", learning = true)
            val ni = find(type("nihc"), "拟")
            val segment = send(event("select", "index" to ni.second, "revision" to ni.first.revision))
            val hao = find(segment, "好")
            val phrase = send(event("select", "index" to hao.second, "revision" to hao.first.revision))
            check("Segmented input learns synthetic phrase", phrase.commands.single().text == "拟好")
            check("Export includes an immediately selected phrase with its full reading and count",
                exportedWords().contains(listOf("拟好", "ni hao", "1")))
            val backup = File(root, "frequency-backup.tsv")
            File(root, "frequency.tsv").copyTo(backup)
            listOf("study_flypy" to "nihc", "study" to "nihao", "study_double_pinyin" to "nihk").forEach { (schema, input) ->
                scheme(schema, learning = true)
                check("$schema shares learned Chinese phrase", type(input).candidates.first().chinese == "拟好")
            }
            clear()
            NativeCore.destroy(handle)
            handle = 0
            handle = NativeCore.create(resources.shared.path, resources.user.path, resources.build.path)
            generation++
            start()
            scheme("study", learning = false)
            check("Learned phrase survives native restart", type("nihao").candidates.first().chinese == "拟好")
            val current = type("nihao")
            check("Export still includes earlier learning while learning is paused",
                exportedWords().contains(listOf("拟好", "ni hao", "1")))
            val afterExport = send(event("read"))
            check("Export preserves active composition and candidate revision",
                afterExport.input == current.input && afterExport.revision == current.revision && afterExport.commands.isEmpty())
            val forgetTarget = inspect(current, 0).target!!
            val forgotten = send(event("forget", "token" to forgetTarget.token))
            check("Forget retains composition and emits no editor text", forgotten.input == "nihao" && forgotten.commands.isEmpty())
            check("Export omits forgotten words", exportedWords().none { it.first() == "拟好" })
            scheme("study_flypy")
            check("Forget is shared across schemes", type("nihc").candidates.first().chinese != "拟好")
            val pausedNi = find(type("nihc"), "拟")
            val pausedSegment = send(event("select", "index" to pausedNi.second, "revision" to pausedNi.first.revision))
            val pausedHao = find(pausedSegment, "好")
            send(event("select", "index" to pausedHao.second, "revision" to pausedHao.first.revision))
            check("Paused learning does not add the new phrase again", type("nihc").candidates.first().chinese != "拟好")

            fun commitTallInSegments(): EngineSnapshot {
                val (full, tai) = find(type("tdgcle"), "太")
                val remaining = send(event("select", "index" to tai, "revision" to full.revision))
                val (tail, tall) = find(remaining, "高了")
                return send(event("select", "index" to tall, "revision" to tail.revision))
            }
            check("高了 starts as a generated sentence, absent as a standalone segment in gclema",
                type("gcle").candidates.first().chinese == "高了" && type("gclema").candidates.none { it.chinese == "高了" })
            check("Segment selection with learning paused still commits 太高了", commitTallInSegments().commands.single().text == "太高了")
            check("Paused learning leaves no new 高了 segment", type("gclema").candidates.none { it.chinese == "高了" })
            scheme("study_flypy", learning = true)
            val tall = commitTallInSegments()
            check("Choosing 太 then 高了 commits the complete text", tall.input.isEmpty() && tall.commands.single().text == "太高了")
            check("gcle now offers the explicitly chosen 高了 first", type("gcle").candidates.first().chinese == "高了")
            check("太高了 is still learned as a whole", type("tdgcle").candidates.first().chinese == "太高了")
            for ((schema, code) in listOf("study_flypy" to "gclema", "study_double_pinyin" to "gklema", "study" to "gaolema")) {
                scheme(schema)
                check("$schema offers the separately learned 高了 within longer input", type(code).candidates.any { it.chinese == "高了" })
            }

            clear()
            NativeCore.destroy(handle)
            handle = 0
            check("Synthetic missing double-pinyin index is removed", File(resources.build, "study_flypy.prism.bin").delete())
            handle = NativeCore.create(resources.shared.path, resources.user.path, resources.build.path)
            generation++
            start()
            scheme("study_flypy")
            check("Missing compiled index is rebuilt with unchanged packaged sources", type("gsyr").candidates.any { it.chinese == "公园" })
            check("The separately learned 高了 survives native restart", type("gclema").candidates.any { it.chinese == "高了" })
            clear()
            NativeCore.destroy(handle)
            handle = 0
            File(resources.build, "study.prism.bin").writeText("synthetic damaged compiled index")
            handle = NativeCore.create(resources.shared.path, resources.user.path, resources.build.path)
            generation++
            start()
            scheme("study")
            check("Damaged compiled prism is rebuilt before native input", type("gongyuan").candidates.any { it.chinese == "公园" })
            clear()
            NativeCore.destroy(handle)
            handle = 0
            File(resources.shared, "lua/study_core.lua").writeText("error('synthetic damaged resource')")
            handle = deployer.open(initialize = { fixed ->
                NativeCore.create(fixed.shared.path, fixed.user.path, fixed.build.path)
            }, close = NativeCore::destroy)
            generation++
            start()
            scheme("study")
            check("Damaged real Lua resources are repaired before native initialization", type("gongyuan").candidates.any { it.chinese == "公园" && it.english == "park" })
            check("Resource repair preserves the forgotten-word user dictionary state", type("nihao").candidates.first().chinese != "拟好")

            val beforeImport = send(event("read"))
            check("An exported TSV restores its recorded entries", NativeCore.importWordFrequency(handle, backup.path) == 1 &&
                exportedWords().contains(listOf("拟好", "ni hao", "1")))
            val afterImport = send(event("read"))
            check("Import preserves active composition and revision", afterImport.input == beforeImport.input &&
                afterImport.revision == beforeImport.revision && afterImport.commands.isEmpty())
            check("The imported phrase is used in the next composition", type("nihao").candidates.first().chinese == "拟好")

            val importFile = File(root, "frequency-import.tsv")
            importFile.writeText("\uFEFF拟好\tni hao\t5\r\n拟好\tni hao\t2\r\n")
            check("Repeated and duplicate imports keep the higher count", NativeCore.importWordFrequency(handle, importFile.path) == 1 &&
                NativeCore.importWordFrequency(handle, importFile.path) == 1 && NativeCore.importWordFrequency(handle, backup.path) == 1 &&
                exportedWords().contains(listOf("拟好", "ni hao", "5")))
            val beforeInvalid = exportedWords()
            importFile.writeText("拟好\tni hao\t9\n公园\tgong yuan\t2147483648\n")
            check("An invalid row leaves the entire dictionary untouched", runCatching {
                NativeCore.importWordFrequency(handle, importFile.path)
            }.isFailure && exportedWords() == beforeInvalid)
            importFile.writeText("公园\tgong yuan\t2147483647\n")
            NativeCore.importWordFrequency(handle, importFile.path)
            scheme("study", learning = true)
            val park = find(type("gongyuan"), "公园")
            send(event("select", "index" to park.second, "revision" to park.first.revision))
            check("Learning still works after importing a maximum count", exportedWords().contains(listOf("公园", "gong yuan", "2147483647")))

            report.put("passed", true)
        } finally {
            if (handle != 0L) NativeCore.destroy(handle)
            val sorted = latency.sorted()
            if (sorted.isNotEmpty()) report.put("jniSynchronousLatencyMs", JSONObject().put("samples", sorted.size)
                .put("p50", sorted[(sorted.size * .5).toInt().coerceAtMost(sorted.lastIndex)])
                .put("p95", sorted[(sorted.size * .95).toInt().coerceAtMost(sorted.lastIndex)])
                .put("p99", sorted[(sorted.size * .99).toInt().coerceAtMost(sorted.lastIndex)]))
            report.put("elapsedMs", SystemClock.elapsedRealtime() - started)
            File(context.filesDir, "native-engine-report.json").writeText(report.toString(2))
        }
    }
}
