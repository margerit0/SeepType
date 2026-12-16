<div align="center">

<img src="packaging/artwork/StudyIME.svg" width="96" height="96" alt="SeepType 应用图标">

# SeepType

**用中文打字，顺便记一个英文词。**

离线拼音输入法，英文释义就写在中文候选的上方。<br>
An offline pinyin keyboard that shows English glosses above the Chinese candidates.

**Android 原先基于 Rime 的中文输入引擎，现已用 Rust 重写，更快且更小。**<br>
Rust 重写后的首个双架构发行 APK（`preview.13`）缩小 **42.1%**。 [查看引擎改进](#rust-引擎改进)

[下载 Android 预览版 0.1.0-preview.16](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.16) · [**Releases**](https://github.com/margerit0/SeepType/releases) · [跨设备剪贴板同步](#跨设备剪贴板同步) · [安装与启用](#安装) · [从源码构建](#从源码构建)

</div>

https://github.com/user-attachments/assets/2132cab7-4133-41a2-a231-51dcab796751

<sub>合成演示，约 40 秒，有配乐（GitHub 的播放器默认静音）。键盘和详情卡是 0.1.0-preview.4 在 Android 模拟器上的截图，轻彩皮肤；触控圆点、候选描边和镜头推拉是后期加的，开头和结尾是手绘动画，操作过程有压缩。</sub>

## Android Preview 16

- **横屏悬浮键盘**：横屏时键盘居中靠下，字母分为左右两组，候选仍是英文在上、中文在下。长按顶部横线可以拖动，收起再打开保留位置；键盘外的应用区域仍可点击。默认和轻彩皮肤、浅深色、数字与符号页共用悬浮面板，竖屏沿用原布局。
- **长空格居中**：底排左右分组等宽，中英文切换键收窄并放在空格右侧。左侧保留候选词详情键；点数字键进入数字页，长按进入符号页。顶部拖动条只显示横线。

<img src="docs/images/android-landscape-preview16-light.png" width="760" alt="preview.16 横屏键盘实拍：左右分区字母、居中长空格、左侧详情键和右侧窄中英文切换键。">

<sub>preview.16 最终签名 APK，Android 15 模拟器实拍，轻彩浅色皮肤。[深色实拍](docs/images/android-landscape-preview16-dark.png)。</sub>

最终签名 APK 在 Android 15 / API35 通过 30/30 轮普通输入、210 个阶段和 158 项横屏检查。横屏布局与完整验证范围见[横屏说明](docs/android-landscape.md)和[本版发布说明](docs/releases.md#android-preview-16)。

### 沿用 Preview 15 的输入改进

- **随时收起键盘**：点工具栏最右侧的短横线与蓝色向下折线，即可收起整个键盘；再点输入框重新打开，继续打字。默认和轻彩皮肤、浅深色、数字页和密码框均支持。新增按钮后，普通工具栏的六个图标仍整组居中、等距排列，窄屏会自动缩小间距。
- **双拼分段选词**：输入下一音节时，前面完整的词仍保留在候选中。例如自然码输入 `dajwh`、小鹤输入 `dajxh`，仍可选「大家」并继续输入后面的音节；已学习的单字不会把这个完整词挤走。

<img src="docs/images/android-toolbar-preview15.png" width="540" alt="preview.15 工具栏实拍：设置、表情、剪贴板、浅深色、英文释义和收起键盘六个图标整组居中、等距排列。">

## Rust 引擎改进

包含 `arm64-v8a` 和 `x86_64` 的签名 APK 从 `preview.12` 的 **24.12 MiB** 降到 `preview.13` 的 **13.96 MiB**，减量主要来自整合后的原生库。 [历次发行包](docs/releases.md#android)

以下历史性能数据来自同一台 Android 11 x86_64 模拟器。旧 Rime 与新 Rust 两版均为 Debug 构建，使用同一份词库快照；该环境已退出后续测试矩阵。

| 指标 | Rime | Rust |
| --- | ---: | ---: |
| 按键到画面更新 p95 | 78.7 ms | 49.4 ms |
| 按键到画面更新 p99 | 250.7 ms | 57.5 ms |
| 首次部署到键盘就绪 | 1.69 秒 | 0.39 秒 |
| 内存采样峰值（PSS） | 214 MiB | 140 MiB |
| 词库已部署时的冷启动 p95 | 761 ms | 737 ms |

全拼、自然码双拼和小鹤双拼共用离线中文索引。独立验收中，首选命中率保持在 80%，候选首页命中率保持在 100%。两种双拼的分段选词平均操作次数略少，全拼略多。 [性能与排序记录](docs/rust-engine-m4.md)

应用会校验离线索引，并在资源损坏或缺失时从 APK 恢复。覆盖升级验证了旧词频迁移，以及新选词记录在重开键盘后仍然保留。 [资源恢复记录](docs/rust-engine-android.md#本轮验证) · [preview.13 发布说明](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.13)

## 跨设备剪贴板同步

在手机上复制一段文字或一个链接，就能在另一台 Android 设备上打开拾词键盘的剪贴板，点一下粘贴。连接期间，两台设备新复制的文本会双向同步到对方的剪贴板历史。

在两台设备的「键盘设置 → 剪贴板」开启历史，用一次性邀请码手动配对。同一局域网内可以直连，也可以通过 Tailscale 连接。文本经 TLS 加密传输，无需登录账号或经过中转服务器。见[配对步骤](docs/android-clipboard.md#两台-android-设备间同步)。

## 打字时是什么样

单词书翻开，又是 abandon。可字，你每天都在打。拾词让英文长在你打的字上：拼音照打，有释义的候选上方多一行英文；点候选，上屏的还是中文。不用另找时间，打字就好。

用全拼输入 `yishi`，候选栏会同时显示多组中英文。

| 候选 | 候选上方的英文 |
| --- | --- |
| 意识 | consciousness |
| 仪式 | ceremony |
| 医师 | physician |

想多看一眼，就长按「仪式」。

<img src="docs/images/android-word-details.png" width="355" alt="输入 yishi 后，意识、仪式和医师上方分别显示 consciousness、ceremony 和 physician。仪式的详情卡列出 ceremony、ritual 和 rite，下方有「输入 ceremony」按钮。">

- **点候选**：输入中文，和平常打字一样。
- **长按候选**，或点键盘左下角的详情键：打开单词详情。默认译法排在最前，同一读音的其他义项连同词性、中文用法列在后面，有的还带搭配和中英例句。「仪式」可以对照 `ceremony`、`ritual` 和 `rite` 的用法。
- **点「输入 ceremony」**：只有这一下会把英文送进输入框。直接关掉卡片，输入不受影响。
- **空格和回车**：拼音还没选词时，按下去是把字母原样上屏，不会替你选第一个候选。要中文，点候选就好。

释义跟着读音走：打 `hai` 出来的「还」标 even，打 `huan` 出来的「还」标 return。

## 功能

- **离线词库**：约 12.4 万行中文词典，其中 20,718 个「词 + 读音」带默认英文释义；另附 420 条影视、游戏专名和 [7,000 条中文补充词组](android/rime/study_phrases.dict.yaml)，覆盖常见词组、日常表达、网络用语和游戏用语。补充词组提供中文候选。见[词库快照](data/lexicon-expansion/android-runtime/README.md)和[专名来源](data/lexicon-expansion/android-names/README.md)。
- **离线英文补全**：切到「英」后，输入 `hom` 可点选 `home`，最多显示三条补全。内置 500 个 AI 热词。中文混输时输入 `chatgpt` 可选 `ChatGPT`，英语模式下输入 `clau` 可选 `Claude`。关闭系统建议的搜索框也支持英文补全，邮箱框和网址框支持热词。
- **三种拼音方案**：全拼、自然码双拼、小鹤双拼，共用同一份词库和本机选词记录。
- **两个互不影响的开关**：「显示英文释义」和「记住中文选词习惯」。工具栏上的英译图标可以随时收起英文；哪个词不想被记住，在它的详情卡里点「忘记这个词的选词习惯」。
- **剪贴板历史**：默认关闭，开启后最多保留 50 条，可点选粘贴、置顶或逐条删除。见[剪贴板历史说明](docs/android-clipboard.md)。
- **表情符号**：全拼和双拼均可联想 Emoji。例如全拼输入 `qie` 可选 🐧，输入 `zhongguoguoqi` 可选 🇨🇳。也可在工具栏打开离线表情面板。
- **两套皮肤**：默认和轻彩，各有浅色、深色，也能跟随系统；键盘高度和字号可调。见[皮肤说明](docs/android-skins.md)。
- **数字与符号**：九宫格数字页，左侧运算符栏可以按住滑选 `+ − × ÷ %`；轻彩皮肤的字母键长按输入左下角的数字或符号。
- **收起键盘**：工具栏最右侧的按钮收起整个键盘，再点输入框即可重新打开，保留正在编辑的内容。
- **横屏悬浮与拖动**：横屏键盘左右分区，长空格居中；长按顶部横线调整位置，收起重开后保持位置。见[横屏布局](docs/android-landscape.md)。
- **词频备份**：在键盘设置中导出或导入 TSV。导入时合并本机记录，相同词条和拼音保留较高的选词次数。

<img src="docs/images/soft-pop-letters.png" width="390" alt="轻彩浅色皮肤的字母页：白色圆角键帽，右上是字母，左下是彩色数字或灰色符号。">

<img src="docs/images/android-number-pad.png" width="626" alt="轻彩九宫格数字页：左为浅色，右为深色。深色键盘的薄荷色运算符栏正在滑选乘号。">

<sub>preview.7 模拟器实拍。上为轻彩浅色字母页，下为轻彩九宫格的浅色和深色外观。</sub>

## 安装

目前可以安装的是 Android 公开预览版，要求 Android 10（API 29）及以上，APK 同时包含 `arm64-v8a` 和 `x86_64`。见 [preview.16 发布说明](docs/releases.md#android-preview-16)。

1. 打开 [0.1.0-preview.16 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.16)，下载 `StudyIME-0.1.0-preview.16-arm64-x86_64.apk`。发布页附有 `SHA256SUMS.txt`，可以核对文件。
2. 安装后打开「SeepType」，依次点「启用拾词」和「切换键盘」，在系统的选择框里选 SeepType。
3. 回到拾词点「试打几句」，用全拼输入 `yishi`。点「仪式」输入中文，长按它打开英文详情。

升级之前：

- 装过 GitHub 发布的 `preview.15`，可以直接覆盖升级，并保留本机选词记录。也可以在升级前从键盘设置导出一份词频 TSV。
- 覆盖安装后先打开一次「SeepType」，再回到输入框继续打字。本轮按这个步骤验证了旧词频保留和升级后的继续学习。
- 装过自己构建的开发签名版本，签名不同，无法互相覆盖。卸载会删除本机的选词记录，不要为了试用卸掉正在用的版本。

文件名里的 StudyIME 是拾词的工程名，包名（`org.studyime.android`）和源码里也沿用它。

## 隐私与数据

启用任何第三方输入法时，Android 都会提示它可能读到你输入的全部内容。

- 拼音转换、选词学习和查释义全部离线完成。网络用于按需连接另一台设备进行剪贴板同步。
- 选词记录由三种方案共用，不参与系统云备份。卸载应用会删除本机记录。可以手动导出 TSV 迁移，文件中可能含有你选过的词组。
- 在密码输入框里，释义和选词学习自动关闭；应用要求停用个性化时，拾词暂停记录。
- 剪贴板历史默认关闭。手动完成设备配对后才会发送新复制的文本。密码框、标记为敏感的内容、图片和过长的文本不记录。

## 预览版的边界

这是公开预览，不是正式版：

- **词义可能有误。** 23,429 条英文义项经过 AI 语义审校和自动引擎回归，没有逐条人工复审。
- **本版发行 APK 的真机运行仍待验证。** ARM64 测试副本的运行结果见 [Rust 引擎验证记录](docs/rust-engine-m5.md)。16 KiB 页面设备的运行也待验证。
- **无障碍自动化仍未全部通过。** Android 15 的英文配对和整体无障碍验收仍待单独验证；普通触摸通过不替代这些结果。后续测试使用 Android 15 / API35，Android 11 已退出测试矩阵，原始失败记录作为历史证据保留。

本版验证范围见 [preview.16 发布说明](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.16)，历次验证见[验证记录](docs/android-validation.md)。释义不对、装不上或打不了字，欢迎[提 Issue](https://github.com/margerit0/SeepType/issues)，带上机型和 Android 版本会很有帮助。

## Windows 版

Windows 11 x64 版仍在实验阶段，暂不提供面向普通用户的安装包；之后会独立发布，不影响 Android 的版本节奏。想研究可以从这里开始：[Windows 打包](docs/packaging.md) · [已安装环境的验收记录](docs/installed-desktop-acceptance.md) · [扩展词库验证](data/lexicon-expansion/windows-runtime/README.md)。

## 从源码构建

构建脚本目前以 Windows x64 为宿主，需要 Python 3.11+、Rust 1.88.0 的 MSVC 工具链，以及 Visual Studio C++ Build Tools、CMake 和 Ninja。JDK、Android SDK、NDK 和 Gradle 由准备脚本下载并核对摘要，默认装在仓库内的 `.cache/android`，不需要全局 Gradle 或 Android Studio。

```powershell
python -X utf8 tools/android/build.py prepare
python -X utf8 tools/android/build.py apk
```

产物是 `android/app/build/outputs/apk/release/app-release.apk`，使用本机生成的开发签名，不是发布页的发行签名。增量构建、模拟器与设备检查见 [Android 开发说明](android/README.md)；分支与工作树的约定见[双平台开发工作流](docs/development.md)。

## 仓库结构

Android 端使用 Kotlin / Jetpack Compose 构建界面，Rust 负责中文解码、候选释义和选词学习。Windows 端在 Weasel（小狼毫）的基础上开发，使用 Rime 和 Lua。

| 路径 | 内容 |
| --- | --- |
| [`android/`](android) | Android 输入法：Compose 界面、输入法服务、原生桥接与 Gradle 工程 |
| [`crates/`](crates) | Rust 中文解码（`study-chinese`）、词频迁移与存储（`study-userdb`）、候选策略（`study-core`）和 JNI 接口（`study-android`） |
| [`src/study/`](src/study) | Windows 端的 Lua 与 C++ 源码 |
| [`packaging/`](packaging) | 三种输入方案的 Rime 配置，以及 Windows 打包脚本 |
| [`data/`](data) | 词库快照、离线专名和各自的来源记录 |
| [`tools/`](tools) | 构建、词库处理与设备验证脚本 |
| [`docs/`](docs) | 设计、验证与发布文档 |
| [`prototype/`](prototype)、[`experiments/`](experiments) | 界面原型与早期技术验证 |
| [`licensing/`](licensing) | 第三方许可与来源清单 |

更多文档：[获取与发布](docs/releases.md) · [皮肤与键盘布局](docs/android-skins.md) · [剪贴板历史](docs/android-clipboard.md) · [Android 计划](docs/android-plan.md) · [数据来源](docs/data-sources.md)

## 许可

拾词的原创代码与原创美术采用 [GPL-3.0-or-later](LICENSE)。中文基础词库和英文学习数据源自 CC-CEDICT 等来源，按 CC BY-SA 4.0 分发；轻彩皮肤使用的 Quicksand 与 Fredoka 字体采用 SIL OFL 1.1；离线专名的中文名称取自 Wikidata（CC0）。其他第三方组件保留各自的许可与署名，见[版权说明](COPYING.md)、[软件许可清单](docs/software-licenses.md)、[Android 词库声明](data/lexicon-expansion/android-runtime/NOTICE.txt)和[专名数据来源](data/lexicon-expansion/android-names/README.md)。
