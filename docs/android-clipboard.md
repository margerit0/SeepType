# Android 剪贴板历史

- 点待机工具栏的第三个图标打开剪贴板。输入拼音时，长按候选展开按钮进入快捷设置，仍可从上方工具栏打开剪贴板。
- 历史默认关闭。可在面板或应用的「键盘设置 → 剪贴板」中开启。点条目将完整文本粘贴到当前输入框，可置顶或逐条删除。
- 最多保存 50 条、置顶 10 条，重复内容只保留一条。清空或关闭须确认，包含置顶项；这不会清除 Android 系统剪贴板。

历史保存在应用私有的不备份目录。密码及禁止个性化的输入框禁用入口并暂停记录。标记为敏感的内容、图片、URI 及超过 4096 UTF-8 字节的文本不记录。输入法服务运行且系统允许读取剪贴板时才会记录。

## 两台 Android 设备间同步

1. 在两台设备上将拾词设为当前输入法，并在「键盘设置 → 剪贴板」开启历史。
2. 在第一台设备的「跨设备同步」点「创建邀请」。通过可信渠道把主机地址和邀请码发给另一台设备。邀请码只可用于一次连接，有效期 5 分钟。
3. 在第二台设备点「输入邀请码」，填写第一台设备的地址和完整邀请码。看到「已连接」后，新复制的文本会追加到对方的剪贴板历史。在对方的键盘工具栏打开剪贴板即可粘贴。

两台设备在同一局域网时，填写主机的局域网 IP。两台设备接入同一个可互访的 Tailscale 网络时，填写主机的 Tailscale IP，或使用已启用 MagicDNS 的设备名。主机须允许对端访问 TCP `47681`。邀请中的证书指纹和一次性密钥用于认证 TLS 连接，拾词不运行中转服务器。

旧历史、断线期间的复制、删除和置顶操作均保留在本机。收到的文本只进入历史面板，系统剪贴板保留原内容。重复文本沿用已有条目和置顶状态。点「断开连接」或关闭历史即可结束同步。会话随应用进程结束；重新连接时使用新邀请，并从新连接建立时开始同步。

## 验证

`ClipboardHistoryTest` 使用 Debug 版和合成文本，检查真实输入框粘贴、隐私边界，以及工具栏居中、英译开关与候选显示、浅深色、窄屏大字号和横屏。`ClipboardPersistenceTest` 使用独立的 Release 输入法进程，检查重启后保存的条目与置顶状态。请在专用模拟器上运行，测试会替换模拟器系统剪贴板的内容。

`ClipboardSyncTest` 在 Android 上通过本机回环建立两端 TLS 会话，验证拒绝错误邀请、双向追加、连接前和断线期间的内容过滤，以及关闭历史时断开连接。用真实输入法和合成文本检查敏感内容过滤，确认收到的文本出现在键盘历史中。

```powershell
python -X utf8 tools/android/build.py apk --debug
python -X utf8 tools/android/build.py tests
python -X utf8 tools/android/run_device_checks.py install --serial 127.0.0.1:5561
python -X utf8 tools/android/run_device_checks.py clipboard --serial 127.0.0.1:5561
adb -s 127.0.0.1:5561 shell am instrument -w -e class org.studyime.android.ClipboardSyncTest org.studyime.android.debug.test/androidx.test.runner.AndroidJUnitRunner
python -X utf8 tools/android/collect_device_evidence.py clipboard --serial 127.0.0.1:5561
```

模拟器序列号以 `adb devices -l` 为准，原生截图保存在 `.cache/android/evidence/clipboard/`。
