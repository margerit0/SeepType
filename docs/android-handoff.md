# 拾词 Android：开发预览接续

更新于 2026-12-17（Asia/Shanghai）。本节是当前交接；后面的 2026-11-11／20 材料保留为历史记录，其旧任务、授权描述和设备命令不作为当前执行计划。

## 2026-12-17 Preview 17 发布接续

App UI 改版已纳入 [`0.1.0-preview.17`](releases.md#android-preview-17)，README 更新下载入口，改版说明与实拍集中在发布说明。最终发行签名 APK 为 `StudyIME-0.1.0-preview.17-arm64-x86_64.apk`，SHA-256 `0fcb8fb2d810d897eed91fd362562c7e6cca3fbd89e40e9400fdf31763ad1d5a`；发行证书与 `preview.16` 相同，版本号为 17。

最终签名 APK 在新独占 API35 环境通过 30/30 轮普通输入、210 个业务阶段，IME PID 一致、无运行时异常，未连接 UiAutomation。从 `preview.16` 覆盖安装后先打开一次 SeepType，UID、首次安装时间与旧词频保留，继续学习和重开键盘持久化通过。另一独占 API35 设备完成 38 张最终 APK 原生实拍，Debug 与当前 runner 的 8 项 App UI 回归通过；14 项单元测试、两种 lint、签名、资源与双 ABI / 16 KiB 静态对齐通过。

原始报告、映射和构建输入在 `.cache/preview17-release/20261217-01`，汇总为 `evidence/RESULTS.json`。AVD `ST17A35_2026121701_A35_ordinary` / `ST17A35_2026121701_A35_ui`、序列号 `emulator-5640` / `emulator-5642`、专用 ADB 5131 / 5132 与任务进程均已退出。共享 Ubuntu-24.04 保留；英文配对、整体无障碍自动化、ARM64 真机与实际 16 KiB 页面运行仍待验证。

## 2026-12-17 App UI 重写接续

首页、随手记、键盘设置、关于与许可页面已改为轻彩／默认两套原生 App 外观，入口为 `android/app/src/main/java/org/studyime/android/ui/app`，设计稿与说明见 [App 重设计](../prototype/android/app-redesign/README.md)。保留设置业务、两个原生编辑器 ID 和现有测试标识。

审查补齐已有 Activity 接收设置请求的导航、提示条的触摸穿透与键盘避让、自绘滑块的无障碍调节、剪贴板连接输入框的稳定标签，并修复小屏大字号的示例与统计数字裁切。API35 已通过 7 项新 App UI 测试和首页输入法状态回归，共 8 项；14 项单元测试、Debug / Release 构建及两种 lint 通过。

最终工作区 Release APK 在新独占 API35 环境通过 30/30 轮普通触摸输入、210 个业务阶段；38 张原生实拍覆盖两种皮肤、浅深色与 320 dp / 系统字号 2.0。两台 AVD、专用 ADB 5121 / 5122 与任务进程均已退出，APK 身份、原始报告和清理汇总见本地 `.cache/app-ui-review/20261216-01/REVIEW.md`。这是工作区 UI 开发改版；已发布发行版的材料见下方 Preview 16 接续。英文配对及整体无障碍自动化继续按原交接单独调查。

## 2026-12-16 Preview 16 发布接续

横屏悬浮键盘、居中长空格、窄中英文键和恢复的详情键已纳入 [`0.1.0-preview.16`](releases.md#android-preview-16)。最终发行签名 APK 为 `StudyIME-0.1.0-preview.16-arm64-x86_64.apk`，SHA-256 `40d4fd7adeb1629b1ff32d34fc0abbe601350a9e487af25d55833a0e154d05b2`，证书与 `preview.15` 相同；已更新 README 下载入口和最终发行 APK 的浅深色实拍。

本版在 API35 重新通过 30/30 轮普通输入、210 个阶段、158 项横屏、7 项候选栏回归、14 项单元测试、54 项 Rust 测试和两种 lint。从 `preview.15` 覆盖安装，先打开一次 SeepType 后的旧词频保留与继续学习通过；直接返回编辑器的首次重绑未通过记录保留。设备与包身份、映射及原始报告在 `.cache/preview16-release/20261216-01`，汇总为 `evidence/RESULTS.json`。两个 AVD、专用 ADB 5117 / 5118 与任务进程均已退出，共享 Ubuntu-24.04 保留。

英文配对和整体无障碍自动化仍是独立的未完成项，普通输入与横屏通过不能替代。以下 `preview.15` 标签、冻结 APK 与历史失败不移动、不重新发布；其调查入口 `.cache/preview15-release/handoff/NEXT.md` 继续保留原范围。

## 2026-12-16 横屏布局接续

当前工作区已实现悬浮分区横屏，并完成最新修正：只保留拖动横线，去掉额外“符”键，恢复左侧详情键，收窄中英文键并移到空格右侧，通过等宽左右分组使长空格严格居中。布局、最新实拍和 [SeepType-landscape-centered-20261216-api35.apk](../.cache/landscape-floating/20261216-02/delivery/SeepType-landscape-centered-20261216-api35.apk) 见[横屏记录](android-landscape.md)；APK SHA-256 `5ec731f5d9aaf11b6bdfd179c337677f4cfa40f3fae36ed507da49ac21f3b7e1`。

最终工作区 APK 在 API35 通过 158 项横屏检查、7 项候选栏回归、14 项单元测试、Debug / Release lint，以及新独占设备的 30/30 轮普通输入、210 个阶段。输入法 PID 一致，无运行时异常。四个 AVD、专用 ADB 5113–5116 与已记录后台进程已退出，详见 `.cache/landscape-floating/20261216-02/REPORT.md`、`cleanup-verification.json` 和 `delivery/MANIFEST.json`。

这是本次源码改动的开发安装包，已发布 preview.15 冻结 APK、标签和历史失败证据仍保留。此前英文配对／整体无障碍自动化继续按下面的原范围单独调查；横屏通过不替代其验收。

## 当前测试范围

用户已决定后续使用 **Android 15 / API35** 测试，Android 11 / API30 退出测试矩阵，不再作为验收门槛或排查下一步。已有 API30 失败报告保留为历史证据，不改写为通过。这项决定调整测试范围，不改变 APK 的 `minSdk`。

当前工作目录为 `D:\SeepType-public`。此前 `preview.15` 调查基线为提交 `4ee2167e4025e42881f8ca5d7921dffbbe8d3206`、标签 `android-v0.1.0-preview.15`；该标签和冻结发行材料不移动、不重新发布。当前新版为上面的 `preview.17`，继续保留六按钮工具栏整组居中行为。

先读取根 [AGENTS.md](../AGENTS.md) 和本地当前 [下一步计划](../.cache/preview15-release/handoff/NEXT.md)。本地交接入口为 `.cache/preview15-release/handoff/START-PROMPT.txt`、`CONTEXT.md` 和 `NEXT.md`；冻结发行材料仍由同目录 `MANIFEST.json` 标识。`.cache` 不随 Git clone 自动复制，换工作目录时需另外取得这些证据。

## 最新验证与待办

| 范围 | 当前结果 | 证据 |
| --- | --- | --- |
| preview.15 冻结正式 APK，API35 普通触摸输入 | 30/30 轮、210 个业务阶段通过；无运行时异常，输入法进程未重启 | [.cache/p15-api35/20261215-144543Z/REPORT.md](../.cache/p15-api35/20261215-144543Z/REPORT.md) |
| 每轮新编辑器的启动时序 | 被动等待新窗口获得焦点后再点击；文字、PID、显隐、无障碍及生命周期断言保留 | 同目录 `controller-provenance.json` 和窗口切换对照 |
| API35 无障碍自动化 | KeyboardHide 单轮 82 项通过；英文配对运行仍有框架读取异常，整体未完成验收 | [.cache/preview15-investigation/20261215-085211Z/REPORT.md](../.cache/preview15-investigation/20261215-085211Z/REPORT.md) |
| API30 调查 | 已退出后续任务，原始失败记录归档保留 | `.cache/p15-nojni/20261215-130856Z` 等历史目录 |

冻结正式 APK 为 `.cache/preview15-release/handoff/baseline/StudyIME-0.1.0-preview.15-arm64-x86_64.apk`，SHA-256 `b7eac89ffe0675fc0f2f51bf40c708a6e13db450e68d8831a706975f57a3b20c`。30 轮结果来自一个 API35 x86_64 模拟器、默认浅色皮肤和独立普通编辑器；其他皮肤、输入场景、真机及无障碍自动化分别记录验证状态。

下一步优先继续 **API35 英文配对无障碍自动化** 的首个异常调查，再补受影响的键盘与输入回归。业务改动后，在新的独占 API35 环境中重跑普通触摸流程，使用已核验的被动编辑器及窗口就绪等待；已有通过记录不需要仅因文档改动重跑。

## 当前设备入口与清理

`tools/android/emulator.py`、`tools/android/acceptance.py` 和根目录 `启动安卓验收.cmd` 仍硬编码 API30，暂不用于新测试。需要恢复这些入口时先迁移默认设备到 API35；当前使用最新 API35 调查目录中的专用脚本派生新运行。

不要原地执行会覆盖既有目录的历史脚本。新运行复制并适配 `.cache/p15-api35/20261215-144543Z` 中的 `launch.py`、`server.py`、`run_control.py` 和清理脚本，在 D 盘创建唯一输出目录；启动时明确传入 `--api 35` 和 API35 `--image-dir`，核对 `ro.build.version.sdk=35`、fingerprint 及已安装 APK 摘要。API35 镜像已有本地副本：`D:\StudyIME-Android-Cache\sdk\system-images\android-35\default\x86_64`。

AVD、Android 临时目录和大体积产物使用 D 盘；启动前重新检查空间。记录独占 AVD、ADB 序列号、服务端口及后台进程标识，结束前定向关闭并核验退出，详见根 AGENTS.md。上一轮两个 AVD、专用 ADB 5098 和日志进程均已退出；其旧 PID／序列号不能用于关闭当前不明归属的实例。共享 Ubuntu-24.04 因其他任务使用而保留。

## 2026-11-11／20 历史交接

更新于 2026-11-11。完整产品范围见 [安卓计划](android-plan.md)，实际构建、报告与限制见 [验证记录](android-validation.md)，构建命令见 [Android README](../android/README.md)。

当前已实现 Kotlin／Compose 界面＋Rust 会话核心＋固定 Rime／Lua，并完成本次 P0–P3 的模拟器范围及开发预览材料。P0／P1 检查点为 `b5fa54f`；后续源码提交与交付目录由 `.cache/android/delivery-latest.json` 标识。P4 的性能目标尚未全部达到，真机等项目也仍待补验；不要重新从空工程开始。用户已允许在合适时提交，所有提交保持在现有 Android 分支。

**新增 Windows 手动验收入口：** 根目录双击 `启动安卓验收.cmd`，会自动准备可操作的真实 APK 手机窗口，并提供输入场景、原生设置、显示预设、截图和录像。入口源码为 `tools/android/acceptance.py` 与 `acceptance_ui.py`，使用现有 Release 输入法和 Debug 原生输入页；使用方法、本轮 14／28／16 项检查及冷启动验证见 [一键交互验收](android-acceptance.md)。产物在专用缓存的 `acceptance` 目录。本轮未重新导出开发预览 ZIP，原交付材料和真机待办仍保留各自范围。

**2026-11-20 · Android 词库同步：** 已导入 Windows 分支 `1977d31` 的已接入开发快照：13,137 条英文开发记录，包含按读音匹配默认释义的运行逻辑。来源及复建见 [快照说明](../data/lexicon-expansion/android-runtime/README.md)。资源版本 `9efd4fb487a254b47f31` 已组装进 Debug 和 Release APK，并逐字节核对词典及 Lua；Android API 30 x86_64 模拟器实际通过 702 条三方案词库用例和 36 项引擎／会话检查。随后已将带相同词库的 Release APK 重建为 `0.1.0-preview.3`（`versionCode=3`），以实际 APK 清单为准。未在真机安装。下文的 200 条词库和原 APK 摘要属于历史验收构建，不代表当前源码。

### 历史工作目录与授权

| 用途 | 目录 | 分支 |
| --- | --- | --- |
| Android | `.` | `codex/android-dev` |
| 另一聊天的 Windows／词库任务 | `.` | 由另一任务管理，不能在这里修改或切换 |

源码、暂存与提交只在 Android worktree。用户已批准将本任务新增的工具、下载、模拟器和构建产物放在 `.cache/android`，通过目录联接保留工程路径；`.cache/android-cache-location.json` 记录归属。继续复用已有 JDK／Rust／Visual Studio 工具，不重复整理另一工作树。分工历史见 [并行开发说明](parallel-development.md)。

开工先看实时状态，文档中的提交只是检查点，不要求回退：

```powershell
git rev-parse --show-toplevel
git status --short --branch
git log -5 --oneline
```

### 历史能力与验证断点

- 已实现 26 键、全拼／自然码／小鹤双拼、中英文／数字／符号、删除、空格和编辑器动作；设置与启用引导齐全。
- 原生双行候选、展开／翻页、完整释义、浅深色、字号与高度、按压反馈、大字号与横屏已实现。候选第一次出现保持窗口高度，避免快速触摸因重布局丢失。
- 同一输入框的隐藏重开与受校验的连接重启保留组合；输入框代次、候选版本、唯一提交 ID 和旧触摸取消保护迟到操作。
- 资源逐文件校验、损坏重建、失败回退及用户词典独立保存已实现；200 条英文仍未人工审核。
- 本轮最终构建：Release `0.1.0-preview.1`，约 16.16 MB，SHA-256 `4b9c0c0914dafd2cec3a087914c0165c95a703884278391f44bd5fa16a457d8f`。完整 Debug／测试 APK 摘要见验证记录。
- 本轮已通过 600 条三方案中英文用例、33 项引擎检查、16 项 Release 输入、14 项生命周期、11 项资源恢复与 15 项特殊场景；浏览器／短信草稿 4 项通过。38 项布局检查、42 组原生截图与 36.34 秒原生录像已完成，并复核了窄屏、大字号和导航边界。
- 暖态候选绘制 p95 两次为 84.43／58.38 ms，尚未达到 50 ms 初始目标；复测 p99 为 78.29 ms、暖态重开 p95 为 76.21 ms。10 个新进程首次显示回调至可用绘制 p95 为 3085.80 ms，500 ms 目标也未达到。完整样本、内存、计时边界及未达标标记随开发预览保留。
- 修复过无障碍关闭后发送通知的崩溃；无障碍关闭输入回归已加入交付检查。浏览器测试每次加载带唯一标记的新页面，防止上轮合成内容残留。

最终交付必须由当前源码与实际安装 APK 的报告共同支持。`.cache/android/evidence/history` 保留旧报告与失败尝试；不要把它们改成当前通过结果。`.cache/android/assembly-debug.json`、`assembly-release.json` 绑定源码、生成资源、原生库与构建日志；`package_preview.py` 会拒绝不匹配的报告、截图或录像。

### 已确认的产品约定

1. 候选英文在上、中文在下。点任何一行都提交中文；拼音输入中按回车或空格原样提交拼写；长按／释义按钮只打开面板，明确点击“输入英文”才提交英文。
2. 英文值由 Lua／Rime 在提交前重新核验。仅整段组合且光标在末尾可输入英文；缺词、部分组合、过期动作和关闭英文显示时拒绝，并保留正常输入。
3. 英文显示与中文学习是独立开关。暂停学习保留已有词频；三种方案共用安卓本机用户词典；逐词遗忘不改正文。输入方案等本次组合完成后再切换。
4. 首版离线运行，未申请网络权限。密码停用学习和释义，尊重禁止个性化学习标志；用户词典和设置显式排除 Android 备份。
5. 清浅绿、柔和按键与 9 dp 圆角沿用认可方向；原生按 dp／sp 验证。网页示意中的固定例词不能加入运行词库。
6. 九宫格、滑行、语音、手写、英语预测纠错、账号／云同步、AI 翻译和 Windows Rust 接入属于后续范围。

参考：[说明](../prototype/android/README.md)、[可操作示意](../prototype/android/index.html)、[浅色](../prototype/android/light.png)、[深色](../prototype/android/dark.png)。网页参考不能充当 Android 运行结果。

### 历史源码与工具入口

| 内容 | 入口 |
| --- | --- |
| 输入连接、生命周期与交付计时 | `android/app/src/main/java/org/studyime/android/ime` |
| Compose 键盘、候选及释义 | `android/app/src/main/java/org/studyime/android/ui/Keyboard.kt` |
| 启用引导、设置和本机数据说明 | `android/app/src/main/java/org/studyime/android/MainActivity.kt` |
| 串行引擎与资源部署 | `android/app/src/main/java/org/studyime/android/engine` |
| Rust 会话策略及 JNI | `crates/study-core`、`study-rime-sys`、`study-rime`、`study-android` |
| Lua 权威释义与动作 | `src/study/lua/study_core.lua`、`packaging/data/rime.lua` |
| 构建／设备验证／打包 | `tools/android`；固定版本见 `android/toolchain.lock.json` 和锁文件 |
| 设备用例 | `android/app/src/androidTest/java/org/studyime/android` |
| 词库及许可 | [词库说明](lexicon.md)、[软件许可](software-licenses.md)、`licensing/product-sources.lock.json` |

Rime 固定为 `1c23358157934bd6e6d6981f0c0164f05393b497`，librime-lua 为 `e3912a4b3ac2c202d89face3fef3d41eb1d7fcd6`。Android 使用 NDK 编译并携带 `Memory::OnCommit` 暂停中文学习补丁，不能替换成 Windows DLL 或另一任务的用户词典。

### 历史交付与下一步

1. 先读取验证记录和 `.cache/android/delivery-latest.json`，核对当前源码及 APK 摘要；已有功能、图像和录像证据不因切换聊天而失效。
2. 下一轮重点是候选 p95 和新进程启动性能：先对资源逐文件校验、引擎初始化及 Compose／模拟器调度做分段分析，使用相同设备与输入序列比较，保留未达标样本。交付脚本 `tools/android/package_preview.py` 会把实际性能状态写入清单。
3. 用户已选择先模拟器。真机 arm64、实际 16 KB 页面、物理触感／60 Hz／高刷新率、真实 TalkBack、锁屏和常用应用仍需补验；不要宣称 P4 全部完成。
4. 旋转后的正文与继续输入已验证，跨 Activity／进程重建的原生分段组合不保证恢复。详细限制保持在验证记录。
5. 词库扩充由另一聊天负责；本轮不启动模型请求，不将未审核扩充草稿自动导入，不把旧文档数字当成其当前进度。Windows W0–W3 也不是本轮前置任务。
