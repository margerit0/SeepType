# Rust 输入引擎 M3 Android 接入

Android 的 JNI 会话由 `study-chinese` 解码，`study-userdb` 负责迁移和学习。现有工作线程串行处理初始化、候选事件和词频读写。Kotlin 编辑器仍使用事件代次、修订号和一次性命令保护上屏。

- 静态资源在构建时生成。应用从版本目录打开经过校验的中文索引和英文补全表，成功后记录活动版本。损坏或缺失时从 APK 恢复，仍可使用先前通过校验的同格式版本。
- 用户目录继续使用 `noBackupFilesDir/rime/user`。首次打开时把旧 LevelDB 学习库迁入 `rust-userdb/active.db`。静态资源部署与用户数据分别提交。旧库的原始文件保留，迁移后的新学习记录写入 Rust 用户库。[旧库迁移与故障验证](rust-engine-migration.md)
- 三种方案共享词形与标准读音键。暂停学习保留已有偏好，遗忘移除该读音的加权或自造词条。分段选词在最后一次上屏时批量写入组合词和被明确选中的多音节子词。TSV 沿用 UTF-8 的词形、拼音、次数三列和 32 MiB 导入上限。
- 词典定义按候选实际读音关联。普通选词上屏中文，覆盖完整输入且光标在末尾的候选可显式提交默认英语义项。详情资源仍按需加载。
- 旧引擎的固定排位在回放报告中保留为比较项。JNI 回归按目标词形、覆盖和提交结果验收，候选排序发布阈值与设备延迟属于 M4。

## 复现

按 [Android 构建说明](../android/README.md#构建环境) 生成两个 ABI 的 JNI 库、Debug APK 和测试 APK。切到系统键盘后，运行 `NativeEngineTest`、`ResourceRecoveryTest` 及离线专名和词组回归。切回拾词后，运行真实编辑器、双拼、生命周期、详情、英文候选和 Emoji 检查。

在独立测试实例上，先安装 M0 的 Debug APK，用 M1 的参考测试生成 `legacy-userdb-fixtures.zip`。停止旧应用，把归档中 `recent/` 的合成 LevelDB 文件放入测试包的 `no_backup/rime/user/cedict_study.userdb/`，再使用同一开发签名覆盖安装 M3 APK。安装本轮测试包后运行 `RustUpgradeTest`，传入 instrumentation 参数 `-e rustUpgradeFixture recent`。测试核对旧库中「你好」24 次、「公园」2 次，小鹤选词后「公园」变为 3 次，重开后保持新次数并比对所有旧库文件的摘要。

## 本轮验证

2026-12-09 在 API 30 x86_64 AOSP 模拟器上执行。资源版本为 `b338124af534ddf40776`，中文索引 SHA-256 为 `69a3f22c17fdfc96fa381717e2ec56913bdab8d8974accf96d8f20a9135b2c75`。

- JNI 回归通过 131 项检查和全部 702 项词库用例。资源恢复通过 14 项检查。专名与补充词组固定探针通过。
- 11 项真实编辑器回归通过，覆盖双拼选词、密码框、编辑器操作、生命周期、英文补全与热词、Emoji 和释义浮卡。
- 旧 Debug APK SHA-256 为 `d3d5e9a5730eb25730a4b3567d865feae7f89ecfeb09e3847cb66b0eb8f9a2e3`。使用同签名 Debug APK `74e3f16f16cec0576be2eb1c883a1bcf1562fd4bec6fab99ed572d22ab1774d5` 覆盖安装，迁移、继续学习、重开与旧库摘要核对通过。
- Windows 宿主通过 50 项 Rust 测试、14 项 Android JVM 测试及 21 项资源与证据工具测试。Debug 和开发签名 Release APK 的两个 ABI 均通过索引摘要、原生依赖闭包与 16 KB 对齐检查。Release APK SHA-256 为 `37d7ae0710b7d28e4432fc12a20e92b5a32cd89f5fdb76f3227c6c0f63623714`。设备回归使用 Debug APK。

原始测试报告及升级回放日志保存在 `.cache/android/rust-engine-m3/`。
