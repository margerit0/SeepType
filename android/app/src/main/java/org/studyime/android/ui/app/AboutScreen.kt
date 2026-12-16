// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.studyime.android.BuildConfig

internal data class LicenseItemSpec(
    val title: String,
    val tag: String,
    val path: String,
)

internal val AppLicenses = listOf(
    LicenseItemSpec("软件源码", "GPL-3.0-or-later", "notices/LICENSE"),
    LicenseItemSpec("词库数据", "CC BY-SA 4.0", "notices/chinese/CC-BY-SA-4.0.txt"),
    LicenseItemSpec("英文词库来源与审核状态", "NOTICE", "notices/english/NOTICE.txt"),
    LicenseItemSpec("词频语料与作者署名", "WORDFREQ", "notices/chinese/WORDFREQ-README.md"),
    LicenseItemSpec("Unicode 数据", "Unicode", "notices/chinese/UNICODE-LICENSE.txt"),
    LicenseItemSpec("全拼方案", "Rime Luna", "notices/third-party/rime-luna-pinyin/LICENSE"),
    LicenseItemSpec("自然码与小鹤双拼", "Rime Double", "notices/third-party/rime-double-pinyin/LICENSE"),
    LicenseItemSpec("组件与数据说明", "README", "notices/README.txt"),
    LicenseItemSpec("第三方组件完整许可", "THIRD-PARTY", "notices/THIRD-PARTY.txt"),
    LicenseItemSpec("Quicksand 字体", "SIL OFL 1.1", "fonts/quicksand-OFL.txt"),
    LicenseItemSpec("Fredoka 切换键字体", "SIL OFL 1.1", "fonts/fredoka-OFL.txt"),
)

@Composable
internal fun AboutScreen(
    selectedLicensePath: String,
    onSelectLicense: (String) -> Unit,
) {
    val c = LocalAppColors.current
    val context = LocalContext.current
    var licenseBody by remember(selectedLicensePath) { mutableStateOf("") }
    var dictionary by remember { mutableStateOf<JSONObject?>(null) }

    LaunchedEffect(Unit) {
        dictionary = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("generated/manifest.json").bufferedReader().use { JSONObject(it.readText()) }
            }.getOrNull()
        }
    }

    LaunchedEffect(selectedLicensePath) {
        if (selectedLicensePath.isNotEmpty()) {
            licenseBody = withContext(Dispatchers.IO) {
                val asset = if (selectedLicensePath.startsWith("fonts/")) selectedLicensePath else "generated/$selectedLicensePath"
                runCatching {
                    context.assets.open(asset).bufferedReader().use { it.readText() }
                }.getOrDefault("许可文件暂时无法读取。")
            }
        }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(selectedLicensePath) {
        scrollState.scrollTo(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 26.dp),
    ) {
        if (selectedLicensePath.isNotEmpty()) {
            val spec = AppLicenses.firstOrNull { it.path == selectedLicensePath }
            Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                if (spec != null) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.mintTint)
                            .border(1.dp, c.mint.copy(alpha = 0.22f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 2.5.dp),
                    ) {
                        Text(
                            text = spec.tag,
                            fontFamily = c.latinFont,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.mintDeep,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = spec.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.inkStrong,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SpCard(cornerRadius = 20.dp, padding = PaddingValues(16.dp)) {
                SelectionContainer {
                    Text(
                        text = licenseBody.ifEmpty { "正在读取许可正文…" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 20.5.sp,
                        color = c.ink,
                    )
                }
            }
        } else {
            // About Hero Card
            AboutHeroCard()

            // Local Dictionary Stats
            SectionHead(
                title = "本机词库",
                dotColor = c.lilac,
                haloColor = c.lilacTint,
            )
            val entries = dictionary
            val zhCount = entries?.optInt("chineseEntries", -1)?.takeIf { it >= 0 }?.let { "%,d".format(it) } ?: "…"
            val enCount = entries?.optInt("englishEntries", -1)?.takeIf { it >= 0 }?.let { "%,d".format(it) } ?: "…"

            DictionaryStats(zhCount, enCount)

            Spacer(Modifier.height(12.dp))

            SpCard {
                val versionLine = entries?.let {
                    "词库版本 ${it.optString("version")} · 中文快照 ${it.optString("chineseSnapshot")}"
                } ?: "正在读取本机词库信息…"
                Text(
                    text = versionLine,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.inkStrong,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "中文候选来自固定的 CC-CEDICT 快照及扩充词库的补充读音。英文释义沿用 Windows 开发词库，仅用于预览，未获人工发布审批。",
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    color = c.subtle,
                )
            }

            // Local-Only Privacy Section
            SectionHead(
                title = "只在本机",
                dotColor = c.mint,
                haloColor = c.mintTint,
            )
            SpCard {
                Text(
                    text = "输入、查词与中文选词学习均离线运行。网络用于手动发起的跨设备剪贴板同步。选词记录位于应用私有目录，不上传，也不参与 Android 备份。关闭选词学习可暂停新记录；逐词遗忘不修改应用正文。",
                    fontSize = 12.5.sp,
                    lineHeight = 21.sp,
                    color = c.subtle,
                )
            }

            // Licenses Section
            SectionHead(
                title = "开源与数据许可",
                dotColor = c.iris,
                haloColor = c.violetTint,
            )
            SpCard(padding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                AppLicenses.forEachIndexed { index, spec ->
                    LicenseRow(
                        spec = spec,
                        onClick = { onSelectLicense(spec.path) },
                    )
                    if (index < AppLicenses.lastIndex) {
                        HorizontalDivider(color = c.lineSoft, thickness = 1.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DictionaryStats(zhCount: String, enCount: String) {
    val largeText = LocalDensity.current.fontScale > 1.2f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (largeText || maxWidth < 320.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("中", zhCount, "中文候选记录\n（含读音）", true, Modifier.fillMaxWidth())
                StatTile("En", enCount, "英文开发记录\n（预览词库）", false, Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("中", zhCount, "中文候选记录\n（含读音）", true, Modifier.weight(1f))
                StatTile("En", enCount, "英文开发记录\n（预览词库）", false, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AboutHeroCard() {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, shape, ambientColor = c.shadowColor, spotColor = c.shadowColor),
        shape = shape,
        color = c.surface,
        border = BorderStroke(1.dp, c.line),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val glow1 = if (c.softPop) Color(0x1F22C6A1) else c.mint.copy(alpha = 0.08f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glow1, Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.12f),
                            radius = size.width * 0.56f,
                        ),
                        radius = size.width * 0.56f,
                        center = Offset(size.width * 0.88f, size.height * 0.12f),
                    )
                    if (c.softPop) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0x1C7C7AF2), Color.Transparent),
                                center = Offset(size.width * 0.14f, size.height * 0.88f),
                                radius = size.width * 0.50f,
                            ),
                            radius = size.width * 0.50f,
                            center = Offset(size.width * 0.14f, size.height * 0.88f),
                        )
                    }
                },
        ) {
            HeroDecorOverlay(
                arc2Color = c.iris,
                topOffset = 16.dp,
                modifier = Modifier.align(Alignment.TopEnd),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BrandMarkBadge(
                    badgeSize = 72.dp,
                    logoSize = 50.dp,
                    cornerRadius = 23.dp,
                    elevation = 10.dp,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Seep Type",
                    fontFamily = c.latinFont,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = c.inkStrong,
                )
                Spacer(Modifier.height(7.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.violetTint)
                        .border(1.dp, c.iris.copy(alpha = 0.22f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 3.5.dp),
                ) {
                    Text(
                        text = "开发预览 ${BuildConfig.VERSION_NAME}",
                        fontFamily = c.latinFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.iris,
                    )
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = "轻盈离线，照常输入顺便拾起一个词",
                    fontSize = 12.sp,
                    color = c.subtle,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun StatTile(
    badge: String,
    value: String,
    label: String,
    isMint: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(21.dp)
    val bgBrush = if (isMint) {
        Brush.linearGradient(listOf(c.mintTint, c.mintTintSoft))
    } else {
        Brush.linearGradient(
            listOf(
                c.violetTint,
                if (c.dark) Color(0xFF2B2A42) else c.surface,
            ),
        )
    }
    val borderColor = if (isMint) c.mint.copy(alpha = 0.26f) else c.iris.copy(alpha = 0.24f)
    val accent = if (isMint) c.mintDeep else c.iris
    val badgeBg = if (c.dark) Color(0x33000000) else Color(0xA6FFFFFF)

    Box(
        modifier = modifier
            .shadow(4.dp, shape, ambientColor = c.shadowColor, spotColor = c.shadowColor)
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, borderColor, shape)
            .padding(start = 14.dp, end = 14.dp, top = 15.dp, bottom = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .sizeIn(minWidth = 24.dp, minHeight = 24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(badgeBg)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge,
                fontFamily = c.latinFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
        Column(Modifier.padding(end = 28.dp)) {
            Text(
                text = value,
                fontFamily = c.latinFont,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = c.subtle,
            )
        }
    }
}

@Composable
private fun LicenseRow(
    spec: LicenseItemSpec,
    onClick: () -> Unit,
) {
    val c = LocalAppColors.current
    val isGpl = spec.tag.contains("GPL") || spec.tag.contains("CC BY")
    val isOfl = spec.tag.contains("OFL")
    val tagBg = when {
        isGpl -> c.mintTintSoft
        isOfl -> c.violetTint
        else -> c.surfaceSoft
    }
    val tagInk = when {
        isGpl -> c.mintDeep
        isOfl -> c.iris
        else -> c.subtle
    }
    val tagBorder = when {
        isGpl -> c.mint.copy(alpha = 0.22f)
        isOfl -> c.iris.copy(alpha = 0.20f)
        else -> c.lineSoft
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = spec.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(tagBg)
                .border(1.dp, tagBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 2.5.dp),
        ) {
            Text(
                text = spec.tag,
                fontFamily = c.latinFont,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = tagInk,
                maxLines = 1,
            )
        }
        AppVectorIcon(kind = AppIconKind.ChevronRight, tint = c.subtle, size = 15.dp)
    }
}
