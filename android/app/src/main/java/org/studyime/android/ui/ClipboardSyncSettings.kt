// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.studyime.android.clipboard.ClipboardSync
import org.studyime.android.clipboard.ClipboardSyncState
import org.studyime.android.clipboard.SENSITIVE_CLIP_EXTRA

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClipboardSyncSettings() {
    val context = LocalContext.current
    val sync = remember(context) { ClipboardSync.get(context) }
    val state by sync.state.collectAsState()
    var joining by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val c = LocalStudyColors.current

    Text("跨设备同步", color = c.ink, fontSize = 15.sp)
    Text("在两台设备上将拾词设为当前输入法。通过局域网或 Tailscale 连接后，新复制的文本会进入对方的剪贴板历史。",
        color = c.subtle, fontSize = 12.sp, lineHeight = 20.sp)
    when (val status = state) {
        is ClipboardSyncState.Idle -> {
            if (status.message != null) {
                Text(status.message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
            if (joining) {
                val options = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth().testTag("clipboard_sync_address"),
                    label = { Text("对方的局域网或 Tailscale 地址") }, singleLine = true,
                    keyboardOptions = options)
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth().testTag("clipboard_sync_code"),
                    label = { Text("邀请码") }, singleLine = true, keyboardOptions = options,
                    visualTransformation = PasswordVisualTransformation())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = {
                        sync.join(address, code)
                        code = ""
                    }, enabled = address.isNotBlank() && code.isNotBlank(),
                        modifier = Modifier.testTag("clipboard_sync_connect")) { Text("连接") }
                    TextButton(onClick = { joining = false; code = ""; sync.disconnect() }) { Text("返回") }
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = sync::host, modifier = Modifier.testTag("clipboard_sync_host")) { Text("创建邀请") }
                    TextButton(onClick = { joining = true; sync.disconnect() }) { Text("输入邀请码") }
                }
            }
        }
        ClipboardSyncState.Connecting -> Text("正在建立连接…", color = c.subtle, fontSize = 12.sp)
        is ClipboardSyncState.Invitation -> {
            Text("等待对方连接 · 邀请码 5 分钟内有效", color = c.subtle, fontSize = 12.sp)
            if (status.addresses.isNotEmpty()) {
                SelectionContainer { Text(status.addresses.joinToString("\n"), color = c.ink, fontSize = 14.sp) }
            }
            Text(status.code, Modifier.testTag("clipboard_sync_invitation"), color = c.ink, fontSize = 14.sp)
            TextButton(onClick = {
                val clip = ClipData.newPlainText("拾词同步邀请码", status.code)
                clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE_CLIP_EXTRA, true) }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
            }) { Text("复制邀请码") }
            Text("通过可信渠道发送地址和邀请码。使用 Tailscale 时，请让对方填写本机的 Tailscale IP 或设备名。",
                color = c.subtle, fontSize = 12.sp, lineHeight = 20.sp)
        }
        ClipboardSyncState.Connected -> Text("已连接", Modifier.testTag("clipboard_sync_connected"), color = c.accent, fontSize = 14.sp)
    }
    if (state !is ClipboardSyncState.Idle) {
        TextButton(onClick = { joining = false; code = ""; sync.disconnect() },
            modifier = Modifier.testTag("clipboard_sync_disconnect")) {
            Text(if (state == ClipboardSyncState.Connected) "断开连接" else "取消连接")
        }
    }
}
