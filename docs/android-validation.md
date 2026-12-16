# 拾词 Android 开发预览验证

## 当前基线：Android 15 / API35

2026-12-15，用户决定 Android 11 / API30 退出后续测试矩阵，普通输入、无障碍自动化和受影响的功能回归以 API35 为基线。当前任务和设备入口见 [Android 交接](android-handoff.md)；历史 API30 结果保留，不作为新的验收门槛。

`preview.15` 冻结正式 APK（SHA-256 `b7eac89ffe0675fc0f2f51bf40c708a6e13db450e68d8831a706975f57a3b20c`）在 API35 x86_64 模拟器中通过 **30/30 轮普通触摸流程、210 个业务阶段**：输入 `nihao`、选「你好」、收起、重开、输入 `gongyuan`、选「公园」。没有捕获到运行时异常，输入法 PID 始终相同；编辑器暂停和新 Intent 计数均为 0。

首次运行因新编辑器尚未获得窗口焦点便点击而停止。补上被动窗口就绪等待后，在全新 AVD 中完成上述 30 轮；原有业务断言保留。见 [完整报告](../.cache/p15-api35/20261215-144543Z/REPORT.md)、同目录 `SUMMARY.json`、`final-checks.json` 和 `controller-provenance.json`。普通触摸通过没有覆盖此前 API35 英文配对无障碍自动化的框架异常，该项仍待单独验证。

## 2026-12-16 横屏悬浮与空格居中

当前修改后工作区的开发 APK（SHA-256 `5ec731f5d9aaf11b6bdfd179c337677f4cfa40f3fae36ed507da49ac21f3b7e1`）在 Android 15 / API35 通过 158 项横屏真实窗口检查、7 项候选栏回归、14 项单元测试、两种 lint 和 21 项设计预览检查；新独占 API35 环境通过 30/30 轮普通输入、210 个阶段，无运行时异常，IME PID 一致。空格严格居中，中英文键收窄，底排左侧恢复详情，拖动条不显示说明文字，去掉了多余“符”键。

实际安装 APK、源码输入和交付摘要一致；四个任务 AVD、专用 ADB 和已记录后台进程已正常关闭并核验退出。当前安装包、截图、原始报告、首次新增检查失败及各版证据见[横屏验证](android-landscape.md)和 `.cache/landscape-floating/20261216-02/delivery/MANIFEST.json`。这里不改变已发布 preview.15 的摘要，不将原有英文配对／整体无障碍未通过项改为通过。

## 历史开发预览记录

`preview.4` 的历史受测 APK 和验证范围见 [GitHub 发布说明](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.4)。[本地整合验收](android-preview3-integration.md)记录 `preview.3`，本页以下内容记录 `preview.1`，不作为当前测试计划。

更新于 2026-11-11（北京时间）。本页记录原生 Android 实现和实际验证，网页原型只用于视觉参考。

**开发预览的功能、原生布局和构建验证已完成，性能初始目标尚未全部达成。** 采用用户已确认的“先模拟器、真机稍后补验”安排。版本为 `0.1.0-preview.1`，使用本机开发签名；最终源码提交、交付文件和摘要由 `.cache/android/delivery-latest.json` 及交付目录的 `manifest.json` 确定。P4 的性能优化与真机验收继续保留为未完成项。

### 历史构建与被测环境

| 项目 | 实际值 |
| --- | --- |
| 分支／工作目录 | `codex/android-dev`；`.` |
| Release 包 | `org.studyime.android`；R8 优化与资源压缩；16,156,378 字节（约 16.16 MB／15.41 MiB） |
| Release SHA-256 | `4b9c0c0914dafd2cec3a087914c0165c95a703884278391f44bd5fa16a457d8f` |
| Debug SHA-256 | `ba8b638e0ae0b9f7015f4bcb5df29cd3b604910dcf8e610fc444341e14e8d10f` |
| 测试 APK SHA-256 | `11ea8d899396cba6ed9257008ad10020d51b32a5353a15653bacafd7e5acbfe2` |
| 系统 | AOSP Android 11／API 30 x86_64；`Android/sdk_phone_x86_64/generic_x86_64:11/RSR1.210722.013.A2/10067904:userdebug/test-keys` |
| 模拟器 | WSL2／KVM，`StudyIME_API30`，2 vCPU、SwiftShader、名义 60 Hz 虚拟显示、4 KB 页面；客体报告 RAM 2,028,600 kB（约 1.93 GiB）；ADB `127.0.0.1:5555` |
| 布局 | 默认 1080×2340、440 dpi；矩阵使用 320 dpi 和对应宽度覆盖 320／360／390／430 dp |
| 平台配置 | minSdk 29、targetSdk／compileSdk 35；打包 `arm64-v8a` 和 `x86_64` |
| 工具链 | Temurin JDK 21.0.7+6、Gradle 8.11.1、AGP 8.9.2、Kotlin 2.1.20、Compose BOM 2025.04.01、NDK 27.2.12479018、Rust 1.88.0 |
| 词库 | 版本 `edb1ed9f5b709883961a`；121,505 条中文、200 条英文；人工审核通过 0 条 |

新增工具、下载、模拟器与构建输出实际存放在 `.cache/android`，通过目录联接保留工程内路径。Windows／词库开发目录 `.` 未被用作本任务输出目录。

### 历史实现与修复

- 候选采用英文在上、中文在下；任意一行的普通点击和空格提交中文，长按后明确点击“输入英文”才提交完整词表值。英文开关、中文学习、三种拼音方案和逐词遗忘保持独立的会话保护。
- 浅深色、按键层次、9 dp 圆角、窄屏候选数量、大字号功能图标、横屏、设置页与固定的释义操作区按原型方向实现。复核截图后修正 320 dp／1.3 倍字号下的“中/英”标签裁切，提前使用单字和图标。输入动画与引擎工作线程分离。
- 输入框重新连接时，只有输入框身份、可见预编辑、选区与引擎版本一致才恢复组合；旧候选动作失效。隐藏重开保留同一输入框的组合，旧触摸不能落到新输入框。
- 资源逐文件核对摘要，部署中断或损坏时重建资源；新引擎初始化失败可回退到已验证的旧版本。用户词典始终独立保存。
- 无障碍通知在界面遍历后发送，并在发送时检查服务仍已启用，修复关闭 UiAutomation 后的实际崩溃。首个候选出现时保持候选区高度，修复快速触摸被窗口重布局取消的问题。
- 浏览器回归使用本轮唯一标记的新页面，避免把上一轮合成文本误认为本轮输入。此测试连续两次运行通过；短信只写虚构号码的草稿并清空，没有发送消息。
- 打包核对实际安装 APK、测试运行器、当前源码／资源、原生符号剥离结果、截图、录像和报告摘要，拒绝混用旧验证材料。

### 历史功能与布局结果

报告保存在 `.cache/android/evidence`，日志保存在 `.cache/android/logs`。设备报告记录本次实际安装的 APK 和测试运行器摘要；Release 交互由独立 Debug 编辑器／运行器驱动，输入法本身运行 Release APK。

| 范围 | 最终结果 | 报告 |
| --- | --- | --- |
| 真实 JNI／Rime／Lua | 600 条三方案中英文用例＋33 项引擎、学习、隐私及句柄检查通过 | `native-engine-report.json` |
| 资源恢复 | 11 项通过：中断、损坏、失败回退、重建索引、释放与用户数据保留 | `resource-recovery-report.json` |
| 真实输入连接 | 16 项通过：中英文、长按、重复动作、表情删除、焦点与特殊编辑器动作 | `release-ime-interaction-report.json` |
| 生命周期 | 14 项通过：重启、选区、旧触摸、延后方案、旋转后重新聚焦、快速输入、重开及进程重建 | `release-lifecycle-report.json` |
| 独立应用 | 4 项通过：浏览器中文、完整英文、多行及短信草稿中文 | `release-app-editor-report.json` |
| 特殊场景 | 15 项通过：长／缺／部分释义、取消、长按、删除、数字密码、网址、拼音分隔、导航和大字号浮层 | `scenario-report.json` |
| 视觉矩阵 | 38 项结构检查、42 组原生截图通过；字体与宽度组合逐图复核 | `visual-matrix-report.json`、`visual-review.json` |
| 对比度／触区 | 测量的普通文字颜色组合最低 4.89:1；4 个工具按钮均达到 48 dp 触区 | `design-measurements.json` |
| 原生交互录像 | 9 个操作步骤通过；780×1688、36.34 秒未剪辑视频完整解码，抽帧复核 9 张 | `release-preview-recording-report.json` |
| 关闭无障碍后的输入 | 4 项通过：进程启动、中文提交、隐藏后新输入框及进程持续运行 | `release-unassisted-input-report.json` |
| 新进程启动与内存 | 10 个新进程测量完成；首次可用绘制 p95 3.09 秒，未达到 500 ms 初始目标 | `release-startup-report.json` |
| Rust／Kotlin | 16 项 Rust 策略与 3 项 Kotlin 提交保护检查通过 | `rust-policy-tests.log`、JUnit XML |
| Android lint | Debug／Release 均无 Error 或 Fatal；保留依赖更新、屏幕尺寸 API、KTX 及 Debug 合成文案提示 | `lint-results-debug.xml`、`lint-results-release.xml` |
| 原生打包 | 6 个准备好的原生输入＋2 个 AndroidX 原生库的 ABI、依赖闭包、ELF 与 ZIP 16 KB 对齐通过 | `apk-native-layout.json` |

浏览器为 AOSP WebView Shell 1.0，WebView 83.0.4103.120；短信为 AOSP Messaging 1.0.001。这里没有微信或用户日常应用的通过记录。

浏览器测试曾因复用旧页面残留合成文本而失败，加入新页面标记后连续两次通过。后续整套运行中，测试浏览器在加载前被 SIGKILL 终止，系统没有提供终止原因；启动独立的新浏览器进程后，最终 APK 的 4 项检查通过。两类失败与最终通过报告分开保留，没有把页面未启动算成输入成功。

图像审阅由本次开发助手对原生截图和录像抽帧执行，和布局结构断言分别记录；没有冒充用户验收或真实 TalkBack 使用。视觉参考仍是 `prototype/android/light.png`、`dark.png` 和 `concept.html`。

### 历史性能与内存

同一 Release APK 完成两组暖态测量，每组 180 次按键、30 次连续选词及 20 次键盘重开，正文校验通过、未记录候选绘制前的按键合并。首组在应用测试后执行；复测在新进程测量后、停止专用测试浏览器后执行。设备、词库与输入序列相同；两组数据都保留，不能把较快的一组外推成稳定真机结果。

| 指标（ms） | 首组 | 复测 | 初始目标与结果 |
| --- | ---: | ---: | --- |
| 按键到 InputConnection 交付 p95 | 35.30 | 19.33 | 记录基线 |
| 按键到 Compose 绘制 p95 | 84.43 | 58.38 | ≤50；均未达标 |
| 按键到 Compose 绘制 p99 | 324.20 | 78.29 | ≤100；复测达到，存在波动 |
| 暖态显示到可用绘制 p95 | 90.99 | 76.21 | ≤100；两组达到 |

已部署资源下的 10 个新进程：首次 `onStartInputView` 回调到可用绘制 p50 1016.23 ms、p95 3085.80 ms，500 ms 初始目标未达到。未清理操作系统文件缓存，此计时也不包含回调前的进程创建时间。首轮隔离资源部署加引擎初始化为 1151 ms，仅一次样本。

计时边界为按键回调入队至 InputConnection 交付／Compose 绘制记录，包含对应排队时间，不含触摸识别、GPU 呈现及物理屏幕延迟。按键序列使用合成文本，计时计数器本身只保存有界耗时数据，不记录原始输入、候选或应用名称。下一步需分析候选绘制的尾部延迟和新进程资源校验／引擎初始化成本，再在真机确认预算。

稳定运行内存和反复开关后内存从 Release 进程的 `dumpsys meminfo` 取得。生命周期报告里的 `sameProcessPssKb*` 来自 Debug 测试进程，不能当成独立 Release 输入法的内存。

首组 PSS 为 51,355→51,514 KiB（增加 159 KiB）；复测为 52,341→51,039 KiB。10 个新进程就绪后 PSS 为 42,471–57,418 KiB，内核记录的进程 RSS 高水位为 178,300–183,680 KiB（约 174–179 MiB）。PSS 和 RSS 的统计口径不同，这些短序列不构成长时间内存稳定性结论。安装后的 `base.apk` 分配块为 15,784 KiB；未把它当成包含编译缓存、资源和用户词典的全部安装占用。

原始材料为 `release-performance-report.json`、`performance/run-after-apps.json`、两组 meminfo／gfxinfo、`performance/device-environment.json`、`release-startup-report.json` 及 `startup` 目录。交付 `manifest.json` 和 `README.txt` 明确携带性能目标未全部达成的状态。

### 历史未完成的设备验收与已知边界

- 真机 arm64、Android 10 下限和更新的 Android 版本尚未实测；实际 16 KB 页面设备、60 Hz／高刷新率物理呈现、触感、邻键误触体验和真实 TalkBack 仍待补验。
- 已测同一输入框的框架重启和隐藏重开。旋转导致 Activity 重建时保留正文；应用可能失去编辑器焦点，继续输入用例会重新点选输入框并确认焦点，尚不能保证恢复原 Rime 分段组合。进程重建后保留应用正文，不恢复上一次进程的原生候选会话。
- 隔离目录中实际首次资源部署与引擎初始化为 1.151 秒（一次样本）。新进程测量与已部署资源下的暖态输入分别报告，仍不覆盖回调前的进程创建、物理屏幕呈现、完整冷启动 PSS 峰值或安装后全部私有数据占用。
- 锁屏／解锁、OEM 编辑器及微信等常用应用仍需在目标设备检查。模拟器的浏览器／短信结果不外推到这些应用。
- 200 条英文释义均待人工审核；当前是离线开发预览，不自动接入另一聊天的扩充草稿，不宣称正式词库审核完成。

### 历史构建与交付复现

使用 [Android README](../android/README.md) 的准备、构建、安装与验证命令。每次功能修改后运行受影响检查；最终交付核对完整报告集合。原生源码修改必须先用 NDK／Rust 脚本重建，再组装 APK，不能只运行 Gradle。

本次属于锁定输入下的增量原生／Gradle 构建，未把最终源码 ZIP 在另一台机器上做全新空缓存复建。源码包包含构建脚本、锁文件及许可；第三方原生源码归档包含实际构建使用的来源与补丁，依赖收据记录其余 Maven／Cargo／工具链来源。

提交后运行 `python -X utf8 tools/android/package_preview.py`，生成 APK、项目源码、第三方原生源码、验证证据、公开签名与权限清单及 SHA-256 清单。打包脚本要求当前工作区干净，核对报告所用 Debug／Release／测试 APK、源码输入、图像和录像；开发签名私钥不进入归档。历史失败尝试保留在本机 evidence/history 与日志目录，不能作为成功证据。
