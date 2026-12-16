# Seep Type Android App · 轻彩风格页面重设计

设计稿 2026-12-16；原生实现与审查 2026-12-17。依据轻彩（Soft Pop）键盘皮肤的视觉语言，使用原版 Seep Type S 形三色 Logo（`ic_launcher_foreground.xml`），重写 App 的首页、随手记、键盘设置、关于与开源许可页面。此目录保存可交互设计稿 `design.html`，Android Compose 实现在 [`ui/app`](../../../android/app/src/main/java/org/studyime/android/ui/app)。

## 如何预览

直接用浏览器打开 [`design.html`](design.html)（完全离线运行，直接引用仓库内 `Quicksand` 与 `Fredoka` 字体）。

支持在顶部评审栏或手机界面内实时交互：
- 切换 4 个页面与开源许可详情页
- 切换 **轻彩皮肤 / 默认清绿** 与 **浅色 / 深色** 双模式
- 体验首页双行候选条试看、两步启用状态流转、随手记便签与拼音练习词、设置页可视化双卡皮肤选择、刻度滑块、剪贴板关闭确认弹窗与跨设备同步全流程状态

## 轻彩设计语言映射

- **底板与键帽层级**：浅色灰紫雾面底 `#EFEFF5`（深色 `#1E202A`）托起纯白（深色 `#2B2E3C`）大圆角键帽卡片，取代旧版平铺白底。
- **三大功能色映射**：
  - **薄荷翡翠（Shift 键）**：启用完成态、选中态、自定义开关、Hero 双弧与星芒装饰。
  - **靛紫渐变（Send / Enter 键）**：首页「试打几句」主行动按钮。
  - **柠黄 / 金色短线（Delete / Space 键）**：便签金线角标、柔和提示区。
  - **珊瑚红 / 丁香紫 / 鸢尾蓝**：双色圆头图标、序号徽章、剪贴板清空确认警示。
- **测试与功能兼容**：保留现有全部设置项、文案语义及自动化测试依赖的 `testTag` / `EditText` ID（如 `practice_button`、`settings_skin_*`、`settings_clipboard_toggle`、`clipboard_sync_*`、`practice_editor`、`secondary_editor`）。

## 原生实现与验证

App 外观沿用键盘的皮肤、浅深色和减少动态效果设置。大字号下，首页示例候选可横向滚动，随手记示例与词库统计改为纵向排列；提示条随键盘抬高并允许触摸下方控件。

[`AppUiTest`](../../../android/app/src/androidTest/java/org/studyime/android/AppUiTest.kt) 覆盖返回路径、已有 Activity 的重复设置请求、输入内容恢复与清空、滑块无障碍调节、剪贴板确认和输入标签，以及快速切换外观后的设置操作。API35 已通过这 7 项与首页输入法状态回归，共 8 项；同时通过 14 项单元测试、Debug / Release 构建及两种 lint。

最终实拍、普通输入回归和设备清理见[当前 Android 交接](../../../docs/android-handoff.md)。网页中的连接、词条与许可正文是演示内容；实际词库计数和许可文件由原生 App 读取 APK 资源。
