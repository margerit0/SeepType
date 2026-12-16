# 横屏悬浮键盘

更新于 2026-12-16。按本轮横屏参考图先制作设计稿，再修改 Android 输入法。

## Preview 16 发行版

横屏功能已纳入 [Android 0.1.0-preview.16](releases.md#android-preview-16)，最终发行签名 APK 的 SHA-256 为 `40d4fd7adeb1629b1ff32d34fc0abbe601350a9e487af25d55833a0e154d05b2`。新版[浅色实拍](images/android-landscape-preview16-light.png)和[深色实拍](images/android-landscape-preview16-dark.png)来自该签名 APK 的 API35 模拟器，仅裁剪键盘区域，没有重新绘制；摘要与裁剪范围见[图像记录](images/android-landscape-preview16-captures.json)。

本版重新通过 158 项横屏检查、7 项候选栏回归、14 项单元测试、54 项 Rust 测试和两种 lint；新独占 API35 环境通过 30/30 轮普通输入、210 个阶段，没有捕获到运行时异常，IME PID 一致。从 `preview.15` 覆盖安装后，先打开一次 SeepType，再返回编辑器，词频保留和继续学习通过。直接返回编辑器的首次重绑未通过记录仍保留，英文配对／整体无障碍验收仍未完成。

本机发行证据在 `.cache/preview16-release/20261216-01/evidence/RESULTS.json`，两个 AVD、专用 ADB 5117 / 5118 和任务脚本均已退出；共享 WSL 环境保留。以下设计与开发包记录继续保留各自的历史 APK 摘要。

[浅色设计稿](../prototype/android/landscape-floating/design-light.png)、[深色设计稿](../prototype/android/landscape-floating/design-dark.png)和[交互设计源文件](../prototype/android/landscape-floating/design.html)记录本轮设计。

[实现后的浅色实拍](../prototype/android/landscape-floating/implemented-light.png)和[深色实拍](../prototype/android/landscape-floating/implemented-dark.png)来自本轮 Release APK 的 Android 15 / API35 独占模拟器。图片只裁剪实际键盘区域，没有重新绘制；裁剪范围与摘要见[图像记录](../prototype/android/landscape-floating/implemented-captures.json)。

## 布局与交互

- 横屏改为居中靠下的悬浮面板，候选回到顶部横向排列；英文在上、中文在下。空闲时六个工具按钮仍整组居中。
- 字母分为 `QWERT / YUIOP`、`ASDFG / GHJKL`、`Shift ZXCV / BNM Delete` 三行，按最新参考图两侧各一个 G，共 27 个字母键位。两处 G 输入相同字符，右侧使用独立测试标识 `key_g_right`。
- 第一行中间留白占按键行约 27%。第二行左组向右错位约 2/3 个键距，右组相对 Y 向左错位相同比例，末尾留出同样缩进。右侧第三行开头留 0.1 个键距，B/N/M 与第一行字母键等宽，删除键为 1.9 个普通键宽。
- 底行依次为候选词详情、数字、逗号、长空格、句号、中英文和编辑器动作。详情键沿用竖屏的图标及启用条件，只在有可查看的候选词时启用；横屏字母页不再添加独立的“符”键。数字页和长按数字切换键仍可进入符号页。
- 底排分为等宽的左右两组和中间的长空格。两侧分组权重均为 3.35，空格为 4.5，总权重保持 11.2，空格中心与悬浮面板中心对齐。中英文切换键位于右组，保持 0.8 的窄键权重，不超过一个字母键宽。
- 顶部独立位置条只显示居中的横线，保留长按后拖动整个面板及无障碍移动动作，不显示“长按拖动”或“正在移动”文字。短按和短滑动不改变位置；拖动限制在系统栏以内。
- 横屏收起重开及界面重建保留服务内的位置，尺寸变化按可用移动范围重新定位。进程重启后恢复默认位置。
- 数字、符号、设置、剪贴板、展开候选和表情使用同一悬浮容器。竖屏使用原布局。
- 输入法窗口只接收面板区域的触摸，键盘外可点击应用。拖动条另提供无障碍方向移动与居中动作。

## 当前修正与居中验证

2026-12-16，用户要求去掉拖动文字和额外“符”键，恢复竖屏底排左侧详情键；随后收窄中英文键，将释放的宽度给空格，并要求空格居中。最终底排为 `详情 / 123 / 逗号 / 空格 / 句号 / 中英文 / 编辑器动作`。左右分组等宽，空格中心与面板中心相差不超过 1 像素；中英文键不超过一个字母键宽。

当前开发安装包为 [SeepType-landscape-centered-20261216-api35.apk](../.cache/landscape-floating/20261216-02/delivery/SeepType-landscape-centered-20261216-api35.apk)，SHA-256 `5ec731f5d9aaf11b6bdfd179c337677f4cfa40f3fae36ed507da49ac21f3b7e1`。它来自当前修改后的工作区，实际安装摘要与交付文件、当前源码 assembly 收据一致。

| 范围 | 本轮结果 | 证据 |
| --- | --- | --- |
| 更新后的交互设计预览 | 21 项通过，包含空格居中 | `prototype/android/landscape-floating/design-checks.json` |
| Debug / Release / 测试 APK、两种 lint | 通过 | `.cache/android/logs/gradle-landscape-centered.log` |
| 现有单元测试 | 14 项通过 | `android/app/build/test-results/testDebugUnitTest` |
| 实际 Release 横屏窗口与输入 | 158 项通过 | `.cache/landscape-floating/20261216-02/20261216T111956840435Z-landscape-centered-native` |
| 现有候选栏 Compose 回归 | 7 项通过 | `.cache/landscape-floating/20261216-02/20261216T112342255798Z-candidate-centered-regression` |
| 新独占 API35 普通触摸输入 | 30/30 轮、210 个阶段通过 | `.cache/landscape-floating/20261216-02/20261216T111957574705Z-api35-release-plain-off-repeat-passive-ready` |

横屏检查覆盖浅深色、两种皮肤、大字号、旋转、拖动及重开后的空格中心与窄中英文键，保留原分区几何和输入断言。恢复的详情键能打开当前「你好」释义，查看及关闭不改变正文，关闭后继续选词；数字页及长按数字键均可进入符号页。普通输入没有连接 UiAutomation，未捕获到运行时异常，IME PID 一致，被动观察没有引入编辑器暂停或新 Intent。

首次新增详情检查使用系统返回键，结果同时收起输入法，后续找不到候选；该轮失败原样保留。最终检查使用面板自身“关闭释义”按钮，明确验证键盘仍显示和继续输入，没有改写旧失败。收窄前以及收窄但尚未居中的两版 APK、映射、截图与 30 轮报告也保留在本机证据目录；当前交付以本节摘要为准。

四个本任务 AVD、四个专用 ADB 服务及已记录后台进程均已退出。关闭时先使用记录的服务端口和序列号执行定向 `emu kill`；该模拟器的控制命令返回 `KO` 后，再验证 AVD 名称，通过其原生控制台正常关闭。序列号、QEMU 与记录进程的退出核验见 `.cache/landscape-floating/20261216-02/cleanup-verification.json`。共享 Ubuntu-24.04 保留为非独占环境。

原有英文配对及整体无障碍自动化仍按[当前交接](android-handoff.md)标记未完成，本轮横屏与普通输入结果不替代该范围。

## 上一轮对齐验证

上一轮仅在 Android 15 / API35 测试，使用本机已有的 API35 x86_64 镜像。对齐后的 Release APK 摘要为 `183000349b24e7451f853addba304e6a00d1c09aeed58e41097dcbe93763eb9e`。

| 范围 | 结果 | 本机证据 |
| --- | --- | --- |
| 对齐后的交互设计稿 | 20 项浏览器检查通过 | `.cache/landscape-floating/20261216-02/previous-design/design-checks.json` |
| Debug、Release、测试 APK 构建及两种构建的 lint | 通过 | `.cache/android/logs/gradle-landscape-aligned.log` |
| 现有单元测试 | 14 项通过 | `.cache/landscape-floating/20261216-01/delivery/landscape-aligned-MANIFEST.json` |
| 新增横屏实际窗口与无障碍测试 | 113 项检查通过 | `.cache/landscape-floating/20261216-01/20261216T095513364995Z-landscape-aligned-native` |
| 现有候选栏 Compose 回归 | 7 项通过 | `.cache/landscape-floating/20261216-01/20261216T095809288674Z-candidate-aligned-regression` |
| 新独占设备普通触摸输入 | 30/30 轮、210 个阶段通过；无运行时异常、IME PID 一致 | `.cache/landscape-floating/20261216-01/20261216T100131675037Z-api35-release-plain-off-repeat-passive-ready` |

横屏测试覆盖实际长按拖动、短滑动不移动、拖动后选中文、右侧 G 输入并选择「公园」、收起重开的位置保持、键盘外编辑器触摸、两套皮肤及浅深色、数字和符号页、大字号与横竖屏切换。每种字母页状态核验实际按键边界，包括 27% 留白、2/3 错位、字母等宽和 1.9 倍删除键。观察编辑器通过已核验被动 ContentProvider，不发送观察用 Activity Intent；配置变化后等待新编辑器窗口就绪再点击。

对齐后的候选栏回归返回 `OK (7 tests)`，七个方法的状态码均为通过。上一版的最初汇总脚本曾错误期待五项而误报失败，旧原始输出和单独的计数修正记录继续保留。

普通输入使用新的独占 API35 AVD，没有连接 UiAutomation；每轮通过已核验被动编辑器观察正文和生命周期，保留收起、重开、词选、IME PID 和窗口就绪断言。30 轮完成后，三个本任务 API35 AVD、专用 ADB 5109 和 26 个已记录 Windows 临时进程均已退出，核验见 `.cache/landscape-floating/20261216-01/aligned-cleanup-verification.json`。

对齐后的开发安装包为 [SeepType-landscape-aligned-20261216-api35.apk](../.cache/landscape-floating/20261216-01/delivery/SeepType-landscape-aligned-20261216-api35.apk)，构建输入、安装摘要和截图摘要见同目录 `landscape-aligned-MANIFEST.json`。它来自当前修改后的工作区，发行标签和已发布版本保持原状。

这里的新增横屏测试与普通触摸测试分别记录。此前英文配对及整体无障碍自动化仍按[当前交接](android-handoff.md)标记未完成，本轮不将它们改写为已通过。

## 历史设计修正记录

用户指出上一版与最新三行参考图差异过大后，先重新生成设计稿，再修改布局代码。修正了原来的 18% 中间留白、未错位的 ASDFG、缺失右侧 G 以及被拉宽的 B/N/M。阶段顺序与摘要记录在 `.cache/landscape-floating/20261216-01/design-aligned-before-code.json`。上一版 APK 和验证记录保留为历史证据，该轮交付以当时摘要和对齐后的实拍为准。

## 源码

悬浮容器与拖动位于 `android/app/src/main/java/org/studyime/android/ui/FloatingKeyboard.kt`；键盘分区及状态栏位于同目录 `Keyboard.kt`；窗口大小、触摸区域和位置保持位于 `ime/StudyInputMethodService.kt`。新增实际设备测试为 `android/app/src/androidTest/java/org/studyime/android/LandscapeKeyboardTest.kt`。
