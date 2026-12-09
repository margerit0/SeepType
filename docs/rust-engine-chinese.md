# Rust 输入引擎 M2 中文输入核心

`study-chinese` 实现 `study_core::Engine`。桌面宿主用 `ChineseIndex::open` 读取静态资源，以 `ChineseEngine::new` 建立会话，再通过现有的 `Session<E>` 处理输入。多个会话可共享一份只读索引。

## 构建和回放

在仓库根目录使用 Python 3、PyYAML 6.0.3 和 Rust 1.88.0 运行以下命令。构建脚本复用已校验的朙月拼音资源，缺少本地副本时获取来源锁定的归档。

```powershell
python -X utf8 -m tools.android.prepare_chinese_index
cargo test --locked --release -p study-chinese --test replay -- --ignored
cargo test --locked -p study-core -p study-userdb
```

默认输出目录为 `.cache/android/rust-engine-m2/`。`chinese.index` 是版本 1 的编译索引，`chinese-index.json` 记录每项输入、源表行数、词条数和产物的 SHA-256。构建可用 `--output` 指定工作树内的其他目录，回放可用 `STUDY_CHINESE_INDEX` 指定测试用的索引文件。

## 数据与解码

- 编译输入包括 Android 基础词典、7,000 条补充词组、420 条离线专名、4 条 Android 方案补充词和按标准读音索引的默认义项。多个词表出现相同词形及读音时取最高基础权重。来源及许可沿用现有的 [Android 运行词库](../data/lexicon-expansion/android-runtime/README.md)、[专名表](../data/lexicon-expansion/android-names/README.md)、[补充词表](../android/rime/study_phrases.dict.yaml)和[方案来源锁](../licensing/double-pinyin.lock.json)。
- 构建生成三张拼写表与一棵按标准音节查找的词典树。打开索引时校验版本、负载摘要、表结构及引用范围。
- 解码沿原始按键区间匹配完整拼写、别码、简拼和末尾补全。显式分隔符划定音节边界。候选保留标准读音、消费范围和词条序列。同音词、同形异读和不同覆盖范围可以分别选择。
- 初始排序采用整数化对数词频、拼写匹配代价和分词代价。每页 9 项，最多保留 900 项。候选截断时为各可匹配的前缀保留至少一条选词路径。句子搜索在每个续接位置保留最多 24 条路径，组合长度上限为 128 个原始输入字节。排序质量与设备性能按 M4 验收。

## 验证

2026-12-09 使用 Rust 1.88.0 在 Windows 宿主执行。两次构建的索引和清单逐字节一致。索引包含 131,589 个词形与读音组合、421 个标准音节、10,719 项默认义项，大小为 4,657,404 字节。索引 SHA-256 为 `69a3f22c17fdfc96fa381717e2ec56913bdab8d8974accf96d8f20a9135b2c75`。

- 10 项真实索引测试通过。覆盖 I01–I03、同音和异读、前缀与整句、光标与退格、标点结束组合、翻页和过期选择、长简拼、释义和索引损坏。
- 同一回放包含现有 702 项词库用例。按词形、标准读音和默认义项定位候选，验证对应中文提交。该回放没有固定名次断言。
- `study-core` 与 `study-userdb` 的 40 项既有测试通过。`study-chinese` 通过 Android `aarch64-linux-android` 与 `x86_64-linux-android` 的 `cargo check`。

Android JNI 接入、资源部署、选词学习与遗忘、TSV 入口和真机编辑器回归属于 M3。排序发布阈值及端到端延迟属于 M4。
