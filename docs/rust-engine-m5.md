# M5 Android 交付与验证

## 构建

本次 Android 产品源码基线为 `9cc07dd`。交付构建增加可复现 APK 开关、Release 验证工具与测试。开发包使用本地开发证书，包名为 `org.studyime.android`，版本为 `0.1.0-preview.8`，支持 `arm64-v8a` 与 `x86_64`。本次交付未发布到公开渠道。

准备锁定的原生库及资源，沿用同一把本地开发签名，再运行两次独立的 Clean Release 构建。

```powershell
python -X utf8 tools/android/build_rust.py --abi all
python -X utf8 -c "from tools.android.build import gradle; gradle(['clean', ':app:assembleRelease', '-PstudyimeReproducibleApk=true'], log='rust-m5-release')"
python -X utf8 tools/android/verify_artifact.py --apk android/app/build/outputs/apk/release/app-release.apk
```

使用可复现选项的两次签名构建逐字节一致，SHA-256 为 `02b5024ff8fe5aa34432f55fc3055d5e67decb419578d8729ef874e9de984fa8`。默认配置另做了一次关闭 Gradle 任务缓存的干净构建。与首次构建相比，ZIP 内容与签名方案数据一致，差别限于 APK 依赖元数据块。可复现选项省去该块。锁定的依赖清单与许可仍随 APK 和交付材料保存。

两个 ABI 在全新的 Cargo 目标目录独立编译，原生库分别与 APK 构建输入逐字节一致。校验包含目标 Cargo 依赖图、Rust 解码与迁移符号、ELF 依赖、原生条目 16 KiB 对齐及全部生成资源哈希。APK 的四个原生条目来自拾词 Rust JNI 库和 AndroidX Graphics Path。中文索引 SHA-256 为 `69a3f22c17fdfc96fa381717e2ec56913bdab8d8974accf96d8f20a9135b2c75`，资源版本为 `b338124af534ddf40776`。旧 Rime、Lua 和 C++ LevelDB 读取器只用于历史对照与测试夹具。

## 模拟器安装与升级

在两台 Android 11（API 30）x86_64 专用模拟器验证同一 SHA-256 的交付 APK。其中一台安装前没有拾词包，安装后第一次使用生成空 Rust 用户库，并在合成编辑器验证原样提交。另一台使用相同 APK 完成全拼、自然码和小鹤的 22 项提交与释义检查。相同原生库和索引在 Debug 测试宿主通过 131 项 JNI 检查、702 条词库回归及 14 项资源恢复检查。

旧版使用同应用 ID、同开发证书的 Rime Release `0.1.0-preview.3`，SHA-256 为 `ef412bd02e4e075e185b411cf86106806fefb938da00429c6ba98712da79777c`。先用旧版真实点击候选写出两条合成学习记录，再使用 `adb install -r` 覆盖安装交付 APK。Rust 库中的视图与旧库独立读取结果逐字段一致，原 LevelDB 文件摘要保持一致。升级后再次选择「公园」，计数从 2 增至 3，停止进程再打开后保持为 3。

Windows 主机通过 10 项中文核心测试与 30 项策略及 Emoji 测试。10 项用户库测试在隔离临时目录串行复测通过，先前并行运行中的一次 Windows 文件替换权限错误未再出现。Gradle Kotlin 单元测试与 Release lint 通过。

## 模拟器性能

| 交付 APK 指标 | 样本 | p50（ms） | p95（ms） | p99（ms） |
| --- | ---: | ---: | ---: | ---: |
| 按键回调至 Compose 绘制 | 180 | 23.06 | 37.11 | 42.96 |
| 暖态重开就绪 | 20 | 23.70 | 34.83 | 39.03 |
| 已部署冷启动就绪 | 20 | 512.84 | 567.74 | 571.80 |

按键绘制和暖态重开达到性能目标。模拟器冷启动 p95 超过 500 ms。组合启动脚本随后尝试的暖态序列未通过一对一绘制校验，从结果排除。表中的暖态结果来自独立的真实触控和重开测试，20 条冷启动记录均通过进程和绘制配对校验。

## ARM64 真机

测试机为 PJD110，Android 17（API 37），实际页面大小 4 KiB。机上已有发行签名的 `preview.12`。本次使用独立包名 `org.studyime.android.m5probe` 的 Release 配置，APK 中全部 337 个原生条目和资源文件与交付包逐字节一致。测试副本 SHA-256 为 `30f0a767004450e9db3f938db6ac37d27be1c907b5efba1e61a9dcfc497f65a1`。原包名的交付 APK 仍需在兼容签名或无同包名应用的 ARM64 真机复验。

| 真机 Release 测试副本指标 | 样本 | p50（ms） | p95（ms） | p99（ms） |
| --- | ---: | ---: | ---: | ---: |
| 按键回调至 Compose 绘制 | 180 | 20.50 | 28.19 | 30.39 |
| 暖态重开就绪 | 20 | 8.25 | 13.34 | 16.28 |
| 已部署冷启动就绪 | 20 | 68.81 | 101.13 | 104.99 |

22 项真实输入检查全部通过，按键绘制、暖态重开和已部署冷启动均达目标。所有输入测试使用合成编辑器。测试后移除了三个独立测试包，核对原默认键盘已恢复、现有 APK 摘要一致。现有应用未参与迁移测试，也未读取其词频数据。

本次完成开发包交付。原包名的 ARM64 真机复验、M4 的全拼分段操作数及本次模拟器冷启动仍未满足完整发布验收。

## 交付文件

交付目录为 `.cache/android/rust-engine-m5/delivery/`。其中包含可复现签名 APK、签名摘要、依赖清单、锁定的原生依赖源码、安装升级报告和构建与测试摘要。完整合成回放和构建日志保留在其上层工作区缓存。
