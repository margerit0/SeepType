# 拾词输入法：获取与发布

Android 与 Windows 共用项目主页，分别编号、验证和发布。这里按平台提供入口，不把一个平台的新版当作另一个平台的下载。

## Android

**公开预览 [0.1.0-preview.17](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.17)。** 最低系统版本为 Android 10，支持 `arm64-v8a` 和 `x86_64`。从 GitHub 发行版 `preview.16` 可覆盖升级。

1. 从发布页下载已签名的 APK。若已安装同包名但签名不同的开发版本，不能直接覆盖安装；不要为了试用就卸载有本地词频数据的版本。
2. 在测试设备上安装 APK，打开「SeepType」，依次点「启用拾词」和「切换键盘」，在系统选择框里选 SeepType。
3. 回到拾词点「试打几句」。用全拼输入 `jiejue`，点「解决」应输入中文；长按同一候选应打开英文详情，不会直接提交英文。

Android 公开预览沿用 AI 语义审校，并核对固定快照、来源署名及自动引擎回归，不要求逐条人工复审。词义仍可能有误，欢迎反馈。本版签名 APK 的验证范围见发布说明，不以其他分支或旧 APK 的结果代替。

也可以在 Windows x64 电脑上按 [Android 构建说明](../android/README.md#构建环境)自行构建；默认生成的是本地开发签名 APK，不是发布页提供的发行签名 APK。

### Android Preview 17

**0.1.0-preview.17，2026-12-17。** 本版重写 App 页面，沿用原发行证书签名，包含 `arm64-v8a` 和 `x86_64` 两个 ABI。

- **App 页面重写**：首页、随手记、键盘设置、关于与开源许可采用统一的原生界面。默认清浅绿与轻彩皮肤各支持浅色、深色及跟随系统，App 使用键盘的外观和减少动态效果设置。
- **首页与随手记**：首页用两步状态卡显示启用和切换输入法的进度，双行候选示例可点选查看英文释义。「试打几句」进入便签式随手记，提供拼音例词、字数统计、清空按钮及多行、单行输入位置；练习内容不保存。
- **设置与许可**：用预览卡比较和选择皮肤，按功能分组调整拼音、释义、学习、剪贴板、键盘高度、字号和触感，并保留词频 TSV 导入、导出。关于页从 APK 资源读取本机词库统计与许可正文。
- **交互修正**：App 已打开时再次收到设置请求，可以正确进入键盘设置；关于与许可页面返回原入口。提示条随键盘抬高，触摸可到达下方控件。高度和字号滑块提供无障碍调节动作，剪贴板连接输入框保留朗读标签。
- **小屏与大字号**：首页示例候选可横向滚动，随手记示例和词库统计改为纵向排列，避免文字与数字裁切。

| 首页 | 随手记 | 键盘设置 | 关于与许可 |
| --- | --- | --- | --- |
| <img src="images/android-app-redesign-home.png" width="180" alt="新版 App 首页：双行候选示例、两步启用状态卡和试打几句按钮。"> | <img src="images/android-app-redesign-practice.png" width="180" alt="新版随手记：拼音例词、字数统计、便签输入框和单行输入位置。"> | <img src="images/android-app-redesign-settings.png" width="180" alt="新版键盘设置：轻彩与默认皮肤预览卡、外观模式和拼音方案选择。"> | <img src="images/android-app-redesign-about.png" width="180" alt="新版关于与许可：本机词库统计、隐私说明和开源许可入口。"> |

<sub>preview.17 最终发行签名 APK，Android 15 / API35 原生实拍，轻彩浅色皮肤。[默认深色实拍](images/android-app-redesign-default-dark-home.png) · [图像来源](images/android-app-redesign-captures.json)。</sub>

本版验证仅使用 Android 15 / API35 x86_64 独占模拟器，最终发行 APK 与 Debug 测试包分别核对安装摘要：

| 验证范围 | 结果 |
| --- | --- |
| Debug / Release 构建与 lint | 构建通过，lint 0 错误 |
| 单元测试 | 14/14 通过 |
| Debug App UI 回归 | 7 项新 App UI 测试及首页输入法状态回归，共 8/8 通过 |
| 最终签名 APK 普通触摸输入 | 新独占 API35 环境，30/30 轮、210 个业务阶段通过；IME PID 一致，无运行时异常，未连接 UiAutomation |
| 从 preview.16 覆盖升级 | UID、首次安装时间与旧词频保留；打开 SeepType 后继续学习、重开键盘持久化通过 |
| 最终签名 APK 原生实拍 | 38 张，覆盖两套皮肤、浅深色、320 dp 小屏及系统字号 2.0 |
| 发行包静态检查 | 发行签名、双 ABI、资源摘要和 16 KiB 静态对齐通过 |

发行 APK 为 `StudyIME-0.1.0-preview.17-arm64-x86_64.apk`，16,527,110 字节（约 15.76 MiB），SHA-256 `0fcb8fb2d810d897eed91fd362562c7e6cca3fbd89e40e9400fdf31763ad1d5a`。发行证书 SHA-256 为 `7faacedb00eb0391122749c82ef7f340ccf9f11deefcac9a32b00d1f95a8ca91`，与 `preview.16` 一致。

**覆盖安装后先打开一次「SeepType」，再回到输入框继续打字。** 本轮按此步骤验证升级；`preview.16` 曾记录的直接返回编辑器首次重绑失败仍保留，没有宣称已修复。

原始报告、APK 与 R8 映射保存在本机 `.cache/preview17-release/20261217-01`，汇总为 `evidence/RESULTS.json`。两台任务 AVD、专用 ADB 5131 / 5132 及任务后台进程均已退出。App UI 改版此前的开发包和报告继续保存在 `.cache/app-ui-review/20261216-01`。

英文配对与整体无障碍自动化仍未完成，普通输入和 App UI 回归通过不代替该范围；ARM64 真机及实际 16 KiB 页面设备运行仍待验证。后续测试使用 Android 15 / API35，Android 11 / API30 的旧记录保留为历史证据。

发行 APK、项目源码、原生依赖源码及校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.17)。

设计与原生实现说明见 [App 重设计](../prototype/android/app-redesign/README.md)，验证接续见 [Android 交接](android-handoff.md)。

### Android Preview 16

- 横屏使用居中靠下的悬浮面板，字母分为左右两组，候选保持英文在上、中文在下。长按顶部横线拖动，收起重开后保持位置，键盘外的应用区域可直接点击。
- 长空格严格居中，中英文键收窄并移至右侧；左侧恢复候选词详情键。数字页与长按数字键保留符号入口，顶部拖动条只显示横线。
- 两套皮肤、浅深色、数字、符号、表情、剪贴板与设置共用横屏悬浮容器。竖屏布局和六按钮工具栏整组居中行为保留。
- 本版使用原发行证书签名，包含两个 ABI。验证仅使用 Android 15 / API35；英文配对和整体无障碍验收仍未完成，普通触摸通过不替代该范围。Android 11 已退出后续测试，历史失败证据保留。
- 最终签名 APK 在 API35 x86_64 上通过 158 项横屏真实窗口检查、30/30 轮普通触摸输入和 210 个业务阶段；没有捕获到运行时异常，普通输入过程中 IME PID 保持一致。调试包的 7 项候选栏回归、14 项单元测试、54 项 Rust 测试及 Debug / Release lint 通过。
- 从 `preview.15` 覆盖安装后，包 UID 与首次安装时间不变，旧词频完整保留，升级后的继续选词在重开键盘后仍保留。**覆盖安装后先打开一次「SeepType」，再回到输入框。** 直接返回测试编辑器的首次点按曾未重新绑定键盘；该轮保留为未通过，没有宣称直接重绑问题已修复。

发行 APK 为 `StudyIME-0.1.0-preview.16-arm64-x86_64.apk`，约 15.66 MiB，SHA-256 `40d4fd7adeb1629b1ff32d34fc0abbe601350a9e487af25d55833a0e154d05b2`。发行证书与 `preview.15` 一致，已核对双 ABI、资源摘要与 16 KiB 静态对齐；ARM64 真机及 16 KiB 页面设备的运行仍待验证。

发行 APK、源码与校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.16)。布局实拍和验证记录见[横屏说明](android-landscape.md)与[Android 验证记录](android-validation.md)。

### Android Preview 15

- 工具栏最右侧新增收起键盘按钮，图标为短横线与蓝色向下折线。默认和轻彩皮肤、浅深色、数字页和密码框均支持；再点输入框即可重新打开，保留正在编辑的内容。
- 普通工具栏的六个图标整组居中、等距排列，两侧保留对称留白；窄屏仅缩小间距，保持每个按钮 48dp 的点击区域。
- 自然码和小鹤双拼在输入下一音节时保留前面完整词的候选，避免已学习的单字挤走完整词。例如自然码 `dajwh`、小鹤 `dajxh` 仍可选「大家」，再继续输入后面的音节。
- 候选内容未变时，后台快照刷新不再打断正在进行的点按；候选换词或翻页时仍取消旧手势。
- 发行构建保留压缩和混淆，暂时关闭代码优化。最终签名 APK 在 Android 15 上通过两套皮肤、浅深色的实际触摸输入、收起／重开和继续输入检查。
- Android 11 的实际输入检查，以及 Android 11 和 Android 15 的无障碍自动化仍有未通过项，期间系统自带键盘及系统服务也记录了异常；旧版 `preview.14` 基线也遇到系统界面异常。未将这些运行计为通过，详情见发布页的验证限制。

发行 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.15)，对应改动见 [PR #3](https://github.com/margerit0/SeepType/pull/3)。

### Android Preview 14

- 关闭系统建议的搜索框也可使用离线英文补全。例如在「英」模式输入 `hom` 后点选 `home`。密码框保持逐字输入。
- 自然码和小鹤双拼优先显示与「完整音节＋声母」匹配的词，完整双拼输入会降低生僻词和未学习的拼接句子的排序。

发行 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.14)。

### Android Preview 13

- Android 原先基于 Rime 的中文输入引擎已用 Rust 重写。全拼、自然码双拼和小鹤双拼使用同一份离线中文索引，候选继续按实际读音关联英文释义。
- 首次打开键盘时会迁移旧版选词记录。三种拼音方案继续共享选词记录，键盘设置仍支持 TSV 导入和导出。见[用户词库迁移说明](rust-engine-migration.md)。

发行 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.13)。

### Android Preview 12

- 优化自然码和小鹤双拼的候选排序。完整音节组成的词和词首音节优先显示，例如自然码 `dbsr` 或小鹤 `dzsr` 首选「都算」。
- 搜索框、邮箱框、网址框和关闭普通建议的文本框也可以选用离线 AI 热词。密码框保持逐字输入。

发行 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.12)。

### Android Preview 11

- 两台 Android 设备可经局域网或 Tailscale 手动配对。连接后新复制的文本通过 TLS 追加到对方的剪贴板历史。剪贴板历史默认关闭。见[配对步骤](android-clipboard.md#两台-android-设备间同步)。
- 内置 500 个离线 AI 热词。在中文混输中输入 `chatgpt` 可选 `ChatGPT`，在英语模式下输入 `stabled` 可选 `Stable Diffusion`。
- 全拼、自然码双拼和小鹤双拼的拼音联想覆盖 Unicode Emoji 18.0 的 3,972 个条目，包括国旗、肤色变体和组合表情。
- 双拼优先显示完整音节组成的候选。只输入一个字母时，也可从候选栏点选该字母。

发行 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.11)。

### Android Preview 10

- 接入两批各 5,000 个中文候选的英文释义，开发词库累计 23,429 条英文记录，20,718 个「词 + 读音」入口带默认英文释义。三种拼音方案共用同一份离线快照。
- 本批新增 5,000 个候选，已完成全拼、自然码双拼和小鹤双拼共 15,000 项真实 x64 Rime/Lua 检查，全部通过。

最终签名 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.10)。

### Android Preview 9

开启英文释义时，拼音候选里的 Emoji 现在与旁边的汉字垂直对齐。用全拼输入 `xiao` 即可查看效果；收起或展开候选面板，表情都与汉字排在同一行。

最终签名 APK、验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.9)。

### Android Preview 8

- 新增 6,000 个中文短语，补充词组总数达到 7,000 条。其中新增常见词组 4,656 条、日常生活表达 231 条、网络用语 518 条、游戏用语 595 条。全拼、自然码双拼和小鹤双拼共用这份离线词库。
- 输入完整的表情拼音时，Emoji 会出现在中文候选旁，可直接点选。例如全拼 `xiaoku` 会显示 😂 和 🤣。三种拼音方案均支持。

最终签名 APK 的验证范围和校验文件见 [GitHub 发布页](https://github.com/margerit0/SeepType/releases/tag/android-v0.1.0-preview.8)。

### Android Preview 7

- 轻彩键帽按压回弹，空格金线随按压伸缩，长按字母时副标逐渐突出。切换中英文时，副标和标点翻转。切换大小写时，字母依次起伏。字母与数字页切换时，键帽逐行出现。
- 删除、回车和单词详情键增加了各自的按键反馈。可以在键盘设置中开启「减少动态效果」，系统停用动画时也会直接切换状态。
- 轻彩九宫格放大并加粗了彩色数字键标，浅色主题下的 `4` 和 `9` 使用更深的金色。
- 左侧运算符栏采用薄荷色底和白色键标，滑选 `+ − × ÷ %` 时高亮手指所在的符号。松手输入，取消手势时保留输入框内容。

在 Android 15 x86_64 模拟器上验证了从 `preview.6` 覆盖升级，并通过输入、键盘重开、剪贴板隐私和数字页检查。

## Windows

**Windows 11 x64 实验版，暂不提供公开安装包。** 如需研究 Windows 端，请从[打包记录](packaging.md)和[已安装环境的验收记录](installed-desktop-acceptance.md)开始。Windows 端后续独立发布，不要求 Android 等待。

## 维护者：首次公开发布

1. **完成 Android 预览检查。** 先在 `codex/android-preview3-integration` 验证模拟器安装和启动、中英文提交、键盘重开及密码框剪贴板保护；区分产品问题和自动化失败，确认的核心崩溃或隐私问题先修。维护者日常自用和自动化结果分别记录；正式真机回归安排在预览发布后，不作为首发前置条件。
2. **收口本地开发线。** 上述检查通过后，将 `codex/android-dev` 快进到已验证的提交；本次不单独推送开发分支，也不合入 Windows 开发分支。
3. **整理独立的公开 `main`。** 皮肤设计参考原图和从图中直接提取的素材只留在本地，不随源码、APK 或发布附件公开。原图已进入旧提交，仅从最新文件树删除还不够；只在独立公开副本中排除这些素材，不改写本地开发历史。已获准公开的 61 张 Windows 验收截图不因这项限制移除。继续核对其他第三方材料的分发条件、署名、密钥和本机信息。词库不等人工复审，但仍须核对来源和再分发条件。
4. **构建并发布同一版本。** 从公开候选提交构建，使用[独立发行签名并复验最终 APK](android-public-preview.md)。对齐签名、SHA-256、源码与原生依赖源码；私钥不上传，未批准公开的原始验收报告不作为发布附件。推送前核对 `main` 和发布标签可达的所有提交，确认参考素材没有残留。只推送 `main` 和指向对应提交的 `android-v<versionName>` 标签，GitHub 先建草稿再发 **Pre-release**；注明兼容范围、已知限制和真机待补验。发布后将首页指向对应标签的 Release，不指向整个仓库的 `latest`。Windows 不创建 Release，之后独立使用 `windows-v<产品版本>`。
