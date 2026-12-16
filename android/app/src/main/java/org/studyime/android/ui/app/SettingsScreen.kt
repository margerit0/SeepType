// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.studyime.android.clipboard.ClipboardHistoryRepository
import org.studyime.android.engine.schemaName
import org.studyime.android.settings.KeyboardPreferences
import org.studyime.android.settings.KeyboardSkin
import org.studyime.android.settings.WordFrequencyTransfer.Operation
import org.studyime.android.ui.ClipboardSyncSettings

private val KeyHeightStops = listOf(0.9f, 1.0f, 1.1f, 1.2f)
private val TextScaleStops = listOf(1.0f, 1.1f, 1.2f, 1.3f)

@Composable
internal fun SettingsScreen(
    prefs: KeyboardPreferences,
    update: ((KeyboardPreferences) -> KeyboardPreferences) -> Unit,
    wordFrequencyOperation: Operation?,
    exportWordFrequency: () -> Unit,
    importWordFrequency: () -> Unit,
    onOpenAbout: () -> Unit,
    onToast: (String) -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    val repository = remember(context) { ClipboardHistoryRepository.get(context) }
    val clipboardState by repository.state.collectAsState()
    var confirmDisableClipboard by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 26.dp),
    ) {
        // Group 1: Skin & Appearance
        SectionHead(
            title = "皮肤与外观",
            dotColor = c.iris,
            haloColor = c.violetTint,
        )
        SpCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkinOptionCard(
                    skin = KeyboardSkin.SOFT_POP,
                    meta = "Quicksand · 彩色双标",
                    selected = prefs.skin == KeyboardSkin.SOFT_POP,
                    onClick = {
                        update { it.copy(skin = KeyboardSkin.SOFT_POP) }
                        onToast("已应用轻彩皮肤")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_skin_${KeyboardSkin.SOFT_POP.id}"),
                )
                SkinOptionCard(
                    skin = KeyboardSkin.DEFAULT,
                    meta = "清浅绿 · 系统字体",
                    selected = prefs.skin == KeyboardSkin.DEFAULT,
                    onClick = {
                        update { it.copy(skin = KeyboardSkin.DEFAULT) }
                        onToast("已切换至默认清浅绿")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_skin_${KeyboardSkin.DEFAULT.id}"),
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "外观模式",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.subtle,
                modifier = Modifier.padding(start = 2.dp, bottom = 7.dp),
            )
            SpSegmentedControl(
                options = listOf(
                    SegmentOption("system", "跟随系统") { tint ->
                        AppVectorIcon(AppIconKind.Monitor, tint, size = 13.dp)
                    },
                    SegmentOption("light", "浅色") { tint ->
                        AppVectorIcon(AppIconKind.Sun, tint, size = 13.dp)
                    },
                    SegmentOption("dark", "深色") { tint ->
                        SmallSegmentMoonIcon(tint, size = 13.dp)
                    },
                ),
                selected = prefs.theme,
                onSelect = { mode -> update { it.copy(theme = mode) } },
            )
        }

        Spacer(Modifier.height(2.dp))

        // Group 2: Input & Learning
        SectionHead(
            title = "拼音与选词学习",
            dotColor = c.mint,
            haloColor = c.mintTint,
        )
        SpCard {
            Text(
                text = "拼音方案",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.subtle,
                modifier = Modifier.padding(start = 2.dp, bottom = 7.dp),
            )
            SpSegmentedControl(
                options = listOf("study", "study_double_pinyin", "study_flypy").map { schema ->
                    SegmentOption(schema, schemaName(schema))
                },
                selected = prefs.schema,
                onSelect = { schema ->
                    update { it.copy(schema = schema) }
                    onToast("已切换拼音方案：${schemaName(schema)}")
                },
            )
            Text(
                text = "正在输入时，完成选词后再切换方案。三种方案共用本机选词记录。",
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = c.subtle,
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp, start = 2.dp, end = 2.dp),
            )

            SettingSwitchRow(
                title = "显示英文释义",
                description = "候选上方显示英文。普通点按输入中文；拼音未选词时，空格提交原始拼写。",
                checked = prefs.showEnglish,
                onCheckedChange = { value -> update { it.copy(showEnglish = value) } },
                icon = {
                    SettingIconBadge(
                        background = c.mintTint,
                        border = c.mint.copy(alpha = 0.20f),
                        iconKind = AppIconKind.ChatEnglish,
                        iconTint = c.mintDeep,
                        secondaryTint = c.mint,
                        iconSize = 20.dp,
                    )
                },
            )
            HorizontalDivider(color = c.lineSoft, thickness = 1.dp)
            SettingSwitchRow(
                title = "记住中文选词习惯",
                description = "只保存在本机；暂停后保留已有词频。长按候选可逐词遗忘。",
                checked = prefs.userLearning,
                onCheckedChange = { value -> update { it.copy(userLearning = value) } },
                icon = {
                    SettingIconBadge(
                        background = c.lemonTint,
                        border = Color(0x38EBB932),
                        iconKind = AppIconKind.LearningStar,
                        iconTint = c.lemonInk,
                        secondaryTint = c.mint,
                        iconSize = 19.dp,
                    )
                },
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpSoftButton(
                    text = if (wordFrequencyOperation == Operation.EXPORT) "正在导出…" else "导出词频记忆",
                    style = SpSoftButtonStyle.Primary,
                    enabled = wordFrequencyOperation == null,
                    leadingIcon = AppIconKind.Upload,
                    onClick = exportWordFrequency,
                    modifier = Modifier.weight(1f),
                )
                SpSoftButton(
                    text = if (wordFrequencyOperation == Operation.IMPORT) "正在导入…" else "导入词频记忆",
                    style = SpSoftButtonStyle.Default,
                    enabled = wordFrequencyOperation == null,
                    leadingIcon = AppIconKind.Download,
                    onClick = importWordFrequency,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "TSV 文件包含中文词条、拼音和选词次数。导入时，同一词条和拼音保留较高的次数。",
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = c.subtle,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            )
        }

        Spacer(Modifier.height(2.dp))

        // Group 3: Clipboard & Cross-Device Sync
        SectionHead(
            title = "剪贴板与跨设备同步",
            dotColor = c.coral,
            haloColor = c.coralTint,
        )
        SpCard {
            SettingSwitchRow(
                title = "保存剪贴板历史",
                description = "最多记录 50 条，可置顶 10 条。历史不参与备份，关闭会清空全部历史。",
                checked = clipboardState.history.enabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        repository.setEnabled(true)
                        onToast("已开启剪贴板历史")
                    } else {
                        confirmDisableClipboard = true
                    }
                },
                modifier = Modifier.testTag("settings_clipboard_toggle"),
                icon = {
                    SettingIconBadge(
                        background = c.coralTint,
                        border = c.coral.copy(alpha = 0.22f),
                        iconKind = AppIconKind.Clipboard,
                        iconTint = c.coral,
                        iconSize = 20.dp,
                    )
                },
            )
            Text(
                text = "在键盘工具栏打开剪贴板，点按条目即可粘贴。密码、敏感内容、图片和过长文本不记录。",
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = c.subtle,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
            )
            if (clipboardState.storageError) {
                Text(
                    text = "暂时无法读写历史，请重试。",
                    color = c.coral,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                )
            }
            if (clipboardState.history.enabled) {
                Spacer(Modifier.height(12.dp))
                ClipboardSyncSettings(onToast = onToast)
            }
        }

        Spacer(Modifier.height(2.dp))

        // Group 4: Feel & Size
        SectionHead(
            title = "尺寸与手感",
            dotColor = Color(0xFFE9B93B),
            haloColor = c.lemonTint,
        )
        SpCard {
            SpSliderBlock(
                title = "键盘高度",
                value = prefs.keyHeight,
                steps = KeyHeightStops,
                onValueChange = { v -> update { it.copy(keyHeight = v) } },
            )
            HorizontalDivider(
                color = c.lineSoft,
                thickness = 1.dp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            SpSliderBlock(
                title = "显示字号",
                value = prefs.textScale,
                steps = TextScaleStops,
                onValueChange = { v -> update { it.copy(textScale = v) } },
                helperNote = "同时遵循系统字体大小。",
            )
            HorizontalDivider(
                color = c.lineSoft,
                thickness = 1.dp,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
            SettingSwitchRow(
                title = "轻微触感",
                description = "按键时提供短促反馈。",
                checked = prefs.haptics,
                onCheckedChange = { value -> update { it.copy(haptics = value) } },
                icon = {
                    SettingIconBadge(
                        background = c.violetTint,
                        border = c.iris.copy(alpha = 0.22f),
                        iconKind = AppIconKind.Haptics,
                        iconTint = c.iris,
                        iconSize = 18.dp,
                    )
                },
            )
            HorizontalDivider(color = c.lineSoft, thickness = 1.dp)
            SettingSwitchRow(
                title = "减少动态效果",
                description = "即时切换状态，减少按压和候选动画。",
                checked = prefs.reduceMotion,
                onCheckedChange = { value -> update { it.copy(reduceMotion = value) } },
                icon = {
                    SettingIconBadge(
                        background = c.lilacTint,
                        border = c.lilac.copy(alpha = 0.24f),
                        iconKind = AppIconKind.ReduceMotion,
                        iconTint = c.lilac,
                        iconSize = 18.dp,
                    )
                },
            )
        }

        Spacer(Modifier.height(12.dp))

        // Privacy Notice Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(19.dp),
            color = c.surfaceSoft,
            border = BorderStroke(1.dp, c.line),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                PrivacyShieldBadge(Modifier.padding(top = 1.dp))
                Text(
                    text = "密码输入会自动关闭释义与选词学习。应用禁止个性化学习时，Seep Type 会暂停记录。用户词典不参与系统云备份或设备迁移。",
                    fontSize = 11.5.sp,
                    lineHeight = 19.sp,
                    color = c.subtle,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // About Row Button
        val aboutShape = RoundedCornerShape(17.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(4.dp, aboutShape, ambientColor = c.shadowColor, spotColor = c.shadowColor)
                .clip(aboutShape)
                .clickable(role = Role.Button, onClick = onOpenAbout),
            shape = aboutShape,
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "词库、隐私与开源许可",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.inkStrong,
                )
                AppVectorIcon(kind = AppIconKind.ChevronRight, tint = c.subtle, size = 17.dp)
            }
        }
    }

    if (confirmDisableClipboard) {
        SpConfirmDialog(
            title = "关闭并清空历史？",
            body = "将删除全部剪贴板历史，包括置顶条目。系统剪贴板不受影响。",
            cancelLabel = "取消",
            confirmLabel = "关闭并清空",
            confirmTestTag = "settings_clipboard_confirm",
            onDismiss = { confirmDisableClipboard = false },
            onConfirm = {
                repository.setEnabled(false)
                confirmDisableClipboard = false
                onToast("已关闭并清空剪贴板历史")
            },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.inkStrong,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = c.subtle,
            )
        }
        SpSwitch(checked = checked)
    }
}

@Composable
private fun SkinOptionCard(
    skin: KeyboardSkin,
    meta: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(19.dp)
    val borderColor = if (selected) c.mint else c.line
    Surface(
        modifier = modifier
            .then(
                if (selected) {
                    Modifier.shadow(6.dp, shape, ambientColor = c.mintGlow, spotColor = c.mintGlow)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
        shape = shape,
        color = if (selected) c.surface else c.surfaceSoft,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Column(Modifier.padding(10.dp)) {
            if (skin == KeyboardSkin.SOFT_POP) {
                SoftPopSkinThumbnail(dark = c.dark)
            } else {
                DefaultSkinThumbnail(dark = c.dark)
            }
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = skin.title,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.inkStrong,
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (selected) c.mint else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (selected) c.mint else c.subtle.copy(alpha = 0.35f),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Text(
                            text = "✓",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                fontSize = 11.sp,
                color = c.subtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SoftPopSkinThumbnail(dark: Boolean) {
    val boardBg = if (dark) Color(0xFF21232E) else Color(0xFFECECF3)
    val keyBg = if (dark) Color(0xFF383B4B) else Color.White
    val keyInk = if (dark) Color(0xFFEEF0F4) else Color(0xFF4E505E)
    val candHiBg = if (dark) Color(0xFF27443B) else Color(0xFFD7F0E7)
    val candHiInk = if (dark) Color(0xFF8FE5CA) else Color(0xFF167961)
    val candSub = if (dark) Color(0xFFAEB2C4) else Color(0xFF6D7080)
    val borderCol = if (dark) Color(0x12FFFFFF) else Color(0x147C7EA0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(boardBg)
            .border(1.dp, borderCol, RoundedCornerShape(13.dp))
            .padding(5.5.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Candidate strip
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(candHiBg)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text("世界", fontSize = 7.sp, fontWeight = FontWeight.SemiBold, color = candHiInk, lineHeight = 9.sp)
            }
            Text("时节", fontSize = 7.sp, fontWeight = FontWeight.Medium, color = candSub, lineHeight = 9.sp)
            Text("视界", fontSize = 7.sp, fontWeight = FontWeight.Medium, color = candSub, lineHeight = 9.sp)
        }
        // Row 1: colored digits
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(
                "1" to Color(0xFFED686F),
                "2" to Color(0xFF22C6A1),
                "3" to Color(0xFFA28BC2),
                "4" to Color(0xFFE3A92B),
                "5" to Color(0xFF7976DF),
            ).forEach { (num, col) ->
                ThumbKey(Modifier.weight(1f), bg = keyBg) {
                    Text(num, fontFamily = AppQuicksandFont, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = col)
                }
            }
        }
        // Row 2: mint ab + 3 keys + lemon
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ThumbKey(Modifier.weight(1.35f), bg = Color(0xFF22C6A1)) {
                Text("ab", fontFamily = AppQuicksandFont, fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            repeat(3) { ThumbKey(Modifier.weight(1f), bg = keyBg) }
            ThumbKey(
                Modifier.weight(1.35f),
                brush = Brush.linearGradient(listOf(Color(0xFFFFD462), Color(0xFFFAFFA6))),
            )
        }
        // Row 3: 123 + gold space + violet enter
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ThumbKey(Modifier.weight(1f), bg = keyBg) {
                Text("123", fontFamily = AppQuicksandFont, fontSize = 6.5.sp, fontWeight = FontWeight.Bold, color = keyInk)
            }
            ThumbKey(Modifier.weight(2.6f), bg = keyBg) {
                Box(
                    Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF5D66B)),
                )
            }
            ThumbKey(
                Modifier.weight(1.55f),
                brush = Brush.linearGradient(listOf(Color(0xFF7D7CF4), Color(0xFF47469C))),
            )
        }
    }
}

@Composable
private fun DefaultSkinThumbnail(dark: Boolean) {
    val boardBg = if (dark) Color(0xFF1C2721) else Color(0xFFE4ECE7)
    val keyBg = if (dark) Color(0xFF314037) else Color.White
    val softKeyBg = if (dark) Color(0xFF2B3D31) else Color(0xFFD8E3DC)
    val keyInk = if (dark) Color(0xFFE4EEE8) else Color(0xFF24352E)
    val candHiBg = if (dark) Color(0xFF2D4437) else Color(0xFFD5E7DC)
    val candHiInk = if (dark) Color(0xFFAED8BE) else Color(0xFF245B45)
    val candSub = if (dark) Color(0xFFACBCB1) else Color(0xFF51665A)
    val borderCol = if (dark) Color(0x14BAE0C8) else Color(0x142D6B53)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(boardBg)
            .border(1.dp, borderCol, RoundedCornerShape(13.dp))
            .padding(5.5.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(candHiBg)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text("世界", fontSize = 7.sp, fontWeight = FontWeight.SemiBold, color = candHiInk, lineHeight = 9.sp)
            }
            Text("时节", fontSize = 7.sp, fontWeight = FontWeight.Medium, color = candSub, lineHeight = 9.sp)
            Text("视界", fontSize = 7.sp, fontWeight = FontWeight.Medium, color = candSub, lineHeight = 9.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf("Q", "W", "E", "R", "T").forEach { ch ->
                ThumbKey(Modifier.weight(1f), bg = keyBg) {
                    Text(ch, fontSize = 7.sp, fontWeight = FontWeight.Bold, color = keyInk)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ThumbKey(Modifier.weight(1.35f), bg = softKeyBg)
            repeat(3) { ThumbKey(Modifier.weight(1f), bg = keyBg) }
            ThumbKey(Modifier.weight(1.35f), bg = softKeyBg)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ThumbKey(Modifier.weight(1.2f), bg = softKeyBg)
            ThumbKey(Modifier.weight(2.6f), bg = keyBg)
            ThumbKey(Modifier.weight(1.55f), bg = Color(0xFF2D6B53))
        }
    }
}

@Composable
private fun ThumbKey(
    modifier: Modifier,
    bg: Color = Color.Transparent,
    brush: Brush? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(4.5.dp)
    Box(
        modifier = modifier
            .height(13.5.dp)
            .clip(shape)
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(bg)),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
