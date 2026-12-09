# Rust 输入引擎 M1 旧学习库迁移

`study-userdb` 提供桌面可测的迁移器和用户库。`UserStore::open` 接收共享用户目录，在 Android 上对应 `noBackupFilesDir/rime/user`。首次打开时读取 `cedict_study.userdb`，激活后的入口为 `rust-userdb/active.db`。调用方需在旧引擎停止后打开。

## 数据与恢复

- 读取器通过 `CURRENT` 定位清单，遍历有效表和恢复范围内的 WAL。按序列号处理覆盖与物理删除，校验表块和日志 CRC，只应用完整的写批次。读完后再次比对相关文件的摘要，检测视图变化。
- 三种方案共享同一个逻辑库。迁移保留词形及完整读音、有符号选词次数、动态权重、记录时钟和元数据。时钟优先取 `0x01/tick`，兼容旧空键回退。遗忘记录保留负值及其幅度；重新选择推进共享时钟，次数饱和于 `i32::MAX`。个性化分量包含选词次数和按记录年龄衰减的动态权重。
- 进程通过新目录中的文件锁竞争初始化权，持锁期间可使用同一个库写入。迁移将源摘要、格式版本和完整数据写到 `pending.db`，同步并重新打开，逐条比较后原子发布。活动文件的出现同时表示初始化已完成。重启优先读取活动文件；损坏的活动库返回错误，旧库损坏也不会被当成全新安装。阶段和错误类型可用于诊断。
- 本次存储采用带 SHA-256 校验的单文件快照，每次持久写入重新发布快照。Android 整机写入延迟和数据库增长后的开销纳入 M4。

对照锁定的 LevelDB 提交 `99b3c03b3284f5886f9ef9a4ef703d57373e61be` 和 librime 提交 `1c23358157934bd6e6d6981f0c0164f05393b497`。两套 Android 构建均配置 `HAVE_SNAPPY=0`。遇到压缩块时迁移返回明确的格式错误。依赖版本见 [产品源码锁](../licensing/product-sources.lock.json) 和 [Android 构建入口](../tools/android/build_native.py)。

## 对照验证

旧 Android Debug APK 来自基线提交 `93fee9d5f73699af2e99035dc61327d0401993cc`。在 API 30 x86_64 AOSP 模拟器上用旧引擎生成了等次数历史和暂停后重启的学习库，空库与含造词、同形异读和遗忘的库来自 [M0 回放](rust-engine-baseline.md)。另外用锁定的 LevelDB 生成 WAL、压实和尾部截断样本。桌面验证把每份库复制到独立目录交给旧 LevelDB 迭代，按旧 Rime 的数值语义解码参考结果，并与 Rust 的读取、首次激活和再次打开逐字段比较。

| 夹具 | 逻辑词条 | 共享时钟 | 遗忘记录 |
| --- | ---: | ---: | ---: |
| Android 空库 | 0 | 0 | 0 |
| Android 合成学习库 | 5 | 7 | 1 |
| Android 较早历史 | 2 | 26 | 0 |
| Android 较近历史 | 2 | 26 | 0 |
| Android 暂停学习并重启 | 2 | 26 | 0 |
| 仅 WAL | 6 | 410 | 2 |
| 压实表与新 WAL | 506 | 410 | 2 |
| 压实后 WAL 尾部写入中断 | 505 | 400 | 2 |

暂停后重新选择两次，词条及历史与暂停前一致。两份历史对「公园」都记录了两次选择，记录时间和动态权重不同，迁移后的 Rust 个性化分数随之变化。WAL 样本覆盖完整多片段批次、覆盖、物理删除、空键时钟，以及零、最大和最小有符号次数。

宿主测试在发现旧库、写入中、重新打开核对后、切换前、原子重命名后及同步后分别注入进程退出和磁盘空间不足。验证了锁竞争、重试、激活后旧库不可访问、后续学习与遗忘、重启保留新写入。磁盘空间不足通过故障注入覆盖。完整性对照另验证缺表、表损坏、WAL 损坏和无效 `CURRENT` 均拒绝激活。Rust 1.88 的 Android x86_64、aarch64 目标均通过 `cargo check`。

M1 验证在桌面宿主完成。新引擎接入 Android JNI、TSV 入口和同签名 APK 覆盖升级分别进入 M3 和发布验收。

## 复现步骤

1. 在旧基线 APK 上运行 [M0 回放](rust-engine-baseline.md) 获取 `rust-engine-baseline.zip`。把 [LegacyUserDbFixturesTest.kt](../tools/android/reference/LegacyUserDbFixturesTest.kt) 放入旧版 Android instrumentation 源目录后测试同一 APK。其 instrumentation 参数为 `-e legacyUserDbFixtures true`，归档位于 Debug 包的 `files/legacy-userdb-fixtures.zip`。
2. 在桌面编译锁定的 LevelDB，将 [参考工具](../tools/android/legacy_userdb_reference.cpp) 链接到该静态库。构建时关闭 `HAVE_SNAPPY`，使用 C++17 编译参考工具。它只用于合成夹具生成和对照。
3. 构建 Rust 桌面示例并运行验证。WSL 参考程序使用 `--wsl` 并传入 Linux 路径，其他桌面环境传入本地可执行文件路径。

```powershell
cargo test --locked -p study-userdb -p study-core
cargo build --locked -p study-userdb --example userdb_migration
python -X utf8 tools/android/verify_legacy_migration.py `
  --baseline $baselineArchive --histories $historyArchive `
  --reference $reference --migrator $migrator --output $newEvidenceDirectory
```

机器可读结果与原始夹具保存在 `.cache/android/rust-engine-m1/`。报告记录原始归档、Rust 宿主程序、各旧库文件和迁移视图摘要。
