# Rust 输入引擎 M0 对照基线

旧引擎固定在 `93fee9d5f73699af2e99035dc61327d0401993cc`。回放使用 Android Debug APK 中的原生引擎，经 Kotlin、JNI 和 `Session<E>` 发送事件。设备为 API 30 x86_64 AOSP 模拟器。

## 回放口径

- 734 条合成任务包含 702 条固定词库用例和 32 条补充用例。补充用例覆盖简拼、别码、显式分隔、同音竞争、造词、双拼混合编码和长句。702 条任务的期望读音来自同一快照中的 `word-details.jsonl`，以词形及默认义项关联。
- 从第一页开始查找，最多搜索 100 页，每页 9 项。单次选词按词形、标准读音和完整输入覆盖计名次；重复出现的同形异读候选按各自读音判断。分段任务用固定选择路径单独算完成率。每步写入编辑器的命令参与验证。
- 操作数累计按键、翻页及点选。详情读取用于核对读音和覆盖，属于测量操作。报告分别记录成功任务操作数分布和失败任务已耗操作。该回放没有引入纠错和退格操作。
- 测试在隔离部署目录中扩展旧 Lua 的详情读取，使无英文义项的候选也返回原有读音。APK、运行资源清单及该测试改动分别记录摘要。

明朝和鸣潮共享 `ming chao`。两条任务独立计分。鸣潮的扩展来源和排序输入记录在 [专名来源表](../data/lexicon-expansion/android-names/names.tsv) 和 [专名对照集](android-offline-names-supplement-comparison.json)。

## 实测结果

2026-12-09 在 API 30 x86_64 AOSP 模拟器上运行。运行时为 Rust 1.88.0、Rime 1.13.1、Lua protocol 1，资源版本为 `d4bc9af6f00bf3e9a0b9`。两种用户初态各回放两次，逐条结果一致。

| 用户初态 | 方案 | 首选命中 | 首页命中 | 单次选择完成 | 成功平均操作数 | 分段完成 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 空库 | 全拼 | 224/241 | 238/241 | 239/241 | 7.69 | 1/1 |
| 空库 | 自然码 | 227/244 | 240/244 | 242/244 | 5.37 | 2/2 |
| 空库 | 小鹤 | 227/244 | 240/244 | 242/244 | 5.37 | 2/2 |
| 学习库 | 全拼 | 225/241 | 239/241 | 240/241 | 7.68 | 1/1 |
| 学习库 | 自然码 | 228/244 | 241/244 | 243/244 | 5.37 | 2/2 |
| 学习库 | 小鹤 | 228/244 | 241/244 | 243/244 | 5.37 | 2/2 |

- 「我今天想去公园」在两个初态和三种方案中均无法一次选全，旧引擎首项为「我今天乡曲公园」。同一键序在三种方案中都能沿指定分段路径提交目标。
- 「拟好」是空库的缺词对照。三种方案在空库中都找不到它，从学习库加载后都能选出它。
- 「鸣潮」经过合成选词，从三种方案的第 3 位升到第 1 位，「明朝」从第 1 位降到第 2 位。

未加详情观察改动的旧版 `NativeEngineTest` 通过 125 项检查，其中固定词库矩阵 702/702 通过。宿主的 `study-core` 测试通过 30 项。

本次 APK、构建回执、原始归档和分组 JSON 保存在 `.cache/android/rust-engine-m0/`。Debug APK 的 SHA-256 为 `d3d5e9a5730eb25730a4b3567d865feae7f89ecfeb09e3847cb66b0eb8f9a2e3`，任务集为 `1465ddc3765d1eb49250b2e6605bd4b54a3f1ebcf097e1e017122a00f3170b35`，原始归档为 `10af1ca1d6e88797e0fb85cd98162016b962101e5a347cb8d3891e1785af133d`。

## 学习库夹具

使用同一份旧引擎创建空库。之后在空库上选词，按下列顺序生成学习库。

1. 在小鹤双拼输入 `nihc`，分段选「拟」和「好」。
2. 在全拼输入 `mingchao`，选择「鸣潮」三次。
3. 在全拼分别输入 `hai` 和 `huan`，各选择一次「还」。
4. 在全拼选择一次「公园」，重新输入后执行遗忘，检查它从 TSV 可见记录中消失。

关闭引擎后将 `cedict_study.userdb` 的数据文件存为 `empty/` 和 `learned/`。两种状态分别复制两次回放，回放阶段关闭写入学习。归档包含旧库的原始 LevelDB 文件和逐任务观测。TSV 用来核对选词种子中的可见次数。旧库的 `c`、`d`、`t`、`/tick` 和遗忘记录的逐字段对照，以及 WAL 截断、压实和故障夹具留到 M1。

## 复现步骤

在指定旧提交的构建环境中加入 `rust_baseline.py`，并将 [RustEngineBaselineTest.kt](../tools/android/reference/RustEngineBaselineTest.kt) 放入旧版 Android instrumentation 源目录。使用该提交中的 Android 构建脚本准备锁定的原生库及静态资源，运行以下命令。

```powershell
python -X utf8 tools/android/rust_baseline.py prepare
python -X utf8 tools/android/build.py apk --debug
python -X utf8 tools/android/build.py tests
```

使用隔离模拟器，安装产出的 Debug 和 Debug 测试 APK。以下 PowerShell 7.4 命令中的 `$adb`、`$port` 和 `$serial` 分别为测试用 ADB 程序、服务端口和设备序列号。回放成功后再读取证据归档。

```powershell
& $adb -P $port -s $serial install -r android/app/build/outputs/apk/debug/app-debug.apk
& $adb -P $port -s $serial install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& $adb -P $port -s $serial shell am instrument -w -r -e rustEngineBaseline true -e class org.studyime.android.RustEngineBaselineTest org.studyime.android.debug.test/androidx.test.runner.AndroidJUnitRunner
& $adb -P $port -s $serial exec-out run-as org.studyime.android.debug cat files/rust-engine-baseline.zip > .cache/android/rust-engine-baseline.zip
python -X utf8 tools/android/rust_baseline.py report `
  .cache/android/rust-engine-baseline.zip `
  android/app/build/outputs/apk/debug/app-debug.apk `
  android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk `
  .cache/android/rust-engine-baseline.json
```

归档和对应的 APK、构建回执一起保存。使用已归档的回执复核时，为 `report` 加上 `--receipts <回执目录>`。汇总工具核对 APK、词库、任务和原生库身份，要求两次回放的逐任务结果完全相同。

## 旧断言盘点

| 入口 | 基线依赖和后续验收 |
| --- | --- |
| [NativeEngineTest](../android/app/src/androidTest/java/org/studyime/android/NativeEngineTest.kt) | 包含 Rime 版本、Lua 加载及修复检查。含固定名次的双拼、前缀和学习用例，包括 `xz`、`xs`、`rhn`、`niw`、`m`、`dslm` 和 `拟好`。接入新引擎时把固定名次留作质量对照，将分段、单次提交、读音、学习与资源修复单独验证。 |
| [OfflineNamesTest](../android/app/src/androidTest/java/org/studyime/android/OfflineNamesTest.kt) | 包含专名同音排序及折叠候选首项对照。比较排序时继续检查实际读音和是否能完整提交。 |
| [DoublePinyinInteractionTest](../android/app/src/androidTest/java/org/studyime/android/DoublePinyinInteractionTest.kt) | 按词形选择 `xz` 和 `rhw`，验证真实编辑器文本和组合结束。 |
| [会话策略测试](../crates/study-core/tests/policy.rs) | 覆盖过期事件与提交去重、方案延迟切换、英语显示和编辑器隐私。最终产品仍需跑真实输入框和 UI 路径。 |
| [APK 与资源验证](../tools/android/verify_artifact.py) | 现有交付检查依赖旧原生库和 Rime 资源入口。在 M3/M5 更新为 Rust 引擎、索引、迁移器身份及双 ABI 验收。 |

## Q1 待确认

734 条任务用于基线测量。维护者需在调参前确认各任务组权重、首选和首页命中率允许变动、完成率下限及操作数改善要求，再冻结独立验收集。按相同规则比较新旧引擎，单列长句分段、既有学习库和代表性失败案例。模拟器回放结果用于功能和排序基线，设备延迟仍需在 M4 按规格测量。
