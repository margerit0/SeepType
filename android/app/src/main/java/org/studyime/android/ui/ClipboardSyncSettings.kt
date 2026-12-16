// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.studyime.android.clipboard.ClipboardSync
import org.studyime.android.clipboard.ClipboardSyncState
import org.studyime.android.clipboard.SENSITIVE_CLIP_EXTRA
import org.studyime.android.ui.app.LocalAppColors
import org.studyime.android.ui.app.SpSoftButton
import org.studyime.android.ui.app.SpSoftButtonStyle

@Composable
internal fun ClipboardSyncSettings(
    onToast: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val sync = remember(context) { ClipboardSync.get(context) }
    val state by sync.state.collectAsState()
    var joining by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val c = LocalAppColors.current

    val status = state
    val isConnected = status == ClipboardSyncState.Connected
    val badgeText = when {
        isConnected -> "● 已连接"
        status is ClipboardSyncState.Invitation -> "等待连接 · 5 分钟"
        status == ClipboardSyncState.Connecting -> "正在连接…"
        joining -> "等待填写"
        else -> "未连接"
    }

    val panelShape = RoundedCornerShape(17.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = panelShape,
        color = c.bg,
        border = BorderStroke(1.dp, c.line),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "跨设备同步",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.inkStrong,
                )
                Box(
                    modifier = Modifier
                        .then(if (isConnected) Modifier.testTag("clipboard_sync_connected") else Modifier)
                        .clip(CircleShape)
                        .background(if (isConnected) c.mintTint else c.surface)
                        .border(
                            width = 1.dp,
                            color = if (isConnected) c.mint.copy(alpha = 0.34f) else c.line,
                            shape = CircleShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 2.5.dp),
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isConnected) c.mintDeep else c.subtle,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = "在两台设备上将 Seep Type 设为当前输入法。通过局域网或 Tailscale 连接后，新复制的文本会进入对方的剪贴板历史。",
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = c.subtle,
            )

            when (status) {
                is ClipboardSyncState.Idle -> {
                    if (status.message != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = status.message,
                            color = c.coral,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (joining) {
                        val options = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                        Spacer(Modifier.height(8.dp))
                        SyncInputField(
                            value = address,
                            onValueChange = { address = it },
                            placeholder = "对方的局域网或 Tailscale 地址 (如 100.64.0.8)",
                            label = "对方的局域网或 Tailscale 地址",
                            keyboardOptions = options,
                            modifier = Modifier.testTag("clipboard_sync_address"),
                        )
                        Spacer(Modifier.height(8.dp))
                        SyncInputField(
                            value = code,
                            onValueChange = { code = it },
                            placeholder = "邀请码",
                            keyboardOptions = options,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.testTag("clipboard_sync_code"),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SpSoftButton(
                                text = "连接",
                                style = SpSoftButtonStyle.Primary,
                                enabled = address.isNotBlank() && code.isNotBlank(),
                                onClick = {
                                    sync.join(address, code)
                                    code = ""
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("clipboard_sync_connect"),
                            )
                            SpSoftButton(
                                text = "返回",
                                style = SpSoftButtonStyle.Default,
                                onClick = {
                                    joining = false
                                    code = ""
                                    sync.disconnect()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SpSoftButton(
                                text = "创建邀请",
                                style = SpSoftButtonStyle.Primary,
                                onClick = sync::host,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("clipboard_sync_host"),
                            )
                            SpSoftButton(
                                text = "输入邀请码",
                                style = SpSoftButtonStyle.Default,
                                onClick = {
                                    joining = true
                                    sync.disconnect()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                ClipboardSyncState.Connecting -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "正在建立连接…",
                        color = c.subtle,
                        fontSize = 12.sp,
                    )
                }

                is ClipboardSyncState.Invitation -> {
                    if (status.addresses.isNotEmpty()) {
                        Spacer(Modifier.height(7.dp))
                        SelectionContainer {
                            Text(
                                text = "本机地址：${status.addresses.joinToString(" · ")}",
                                fontFamily = c.latinFont,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.subtle,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val dashColor = c.mint.copy(alpha = 0.55f)
                    val boxShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(boxShape)
                            .background(c.surface)
                            .drawBehind {
                                drawRoundRect(
                                    color = dashColor,
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                                    ),
                                )
                            }
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SelectionContainer(Modifier.weight(1f)) {
                            Text(
                                text = status.code,
                                fontFamily = c.latinFont,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.4.sp,
                                color = c.mintDeep,
                                modifier = Modifier.testTag("clipboard_sync_invitation"),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        SpSoftButton(
                            text = "复制",
                            style = SpSoftButtonStyle.Primary,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            onClick = {
                                val clip = ClipData.newPlainText("Seep Type 同步邀请码", status.code)
                                clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE_CLIP_EXTRA, true) }
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                                onToast("已复制邀请码（不记入剪贴板历史）")
                            },
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = "通过可信渠道发送地址和邀请码。使用 Tailscale 时，请让对方填写本机的 Tailscale IP 或设备名。",
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = c.subtle,
                    )
                }

                ClipboardSyncState.Connected -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "正在实时同步新复制的文本",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.mintDeep,
                    )
                }
            }

            if (status !is ClipboardSyncState.Idle) {
                Spacer(Modifier.height(10.dp))
                SpSoftButton(
                    text = if (isConnected) "断开连接" else "取消连接",
                    style = SpSoftButtonStyle.Danger,
                    onClick = {
                        joining = false
                        code = ""
                        sync.disconnect()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clipboard_sync_disconnect"),
                )
            }
        }
    }
}

@Composable
private fun SyncInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardOptions: KeyboardOptions,
    modifier: Modifier = Modifier,
    label: String = placeholder,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val c = LocalAppColors.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        textStyle = TextStyle(
            color = c.ink,
            fontSize = 13.sp,
            fontFamily = c.latinFont,
        ),
        cursorBrush = SolidColor(c.mint),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.surface)
                    .border(
                        width = 1.dp,
                        color = if (focused) c.mint else c.line,
                        shape = shape,
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 13.sp,
                        color = c.muted,
                        maxLines = 1,
                    )
                }
                innerTextField()
            }
        },
    )
}
