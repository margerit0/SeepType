// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.studyime.android.BuildConfig

private data class SampleCandidate(
    val zh: String,
    val en: String,
    val pos: String,
    val def: String,
)

private val HeroSampleCandidates = listOf(
    SampleCandidate("世界", "world", "n.", "世界；领域"),
    SampleCandidate("时节", "season", "n.", "季节；时令"),
    SampleCandidate("视界", "horizon", "n.", "地平线；眼界"),
    SampleCandidate("公园", "park", "n.", "公园；园区"),
)

@Composable
internal fun HomeScreen(
    enabled: Boolean,
    selected: Boolean,
    onEnable: () -> Unit,
    onChoose: () -> Unit,
    onPractice: () -> Unit,
    onAbout: () -> Unit,
) {
    val c = LocalAppColors.current
    val step1Done = enabled
    val step2Done = enabled && selected
    val doneCount = (if (step1Done) 1 else 0) + (if (step2Done) 1 else 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 26.dp),
    ) {
        HomeHeroCard()

        SectionHead(
            title = "两步开启 Seep Type",
            dotColor = c.mint,
            haloColor = c.mintTint,
            trailing = {
                val allDone = doneCount == 2
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (allDone) c.mintTint else c.surface)
                        .border(
                            width = 1.dp,
                            color = if (allDone) c.mint.copy(alpha = 0.30f) else c.line,
                            shape = CircleShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 2.5.dp),
                ) {
                    Text(
                        text = if (allDone) "已就绪 · 2/2" else "$doneCount / 2",
                        fontFamily = c.latinFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (allDone) c.mintDeep else c.subtle,
                        maxLines = 1,
                    )
                }
            },
        )

        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SetupStepCard(
                number = "1",
                badgeBg = c.coralTint,
                badgeInk = c.coral,
                title = "启用 Seep Type",
                donePill = "已完成",
                subtitle = if (step1Done) "已在系统中启用" else "允许 Seep Type 作为你的输入法",
                done = step1Done,
                nextUp = !step1Done,
                cardEnabled = true,
                onClick = onEnable,
            )

            SetupStepCard(
                number = "2",
                badgeBg = c.violetTint,
                badgeInk = c.iris,
                title = "切换键盘",
                donePill = "使用中",
                subtitle = when {
                    !step1Done -> "请先完成第 1 步启用 Seep Type"
                    step2Done -> "Seep Type 正在使用中"
                    else -> "选择 Seep Type，开始自在输入"
                },
                done = step2Done,
                nextUp = step1Done && !step2Done,
                cardEnabled = step1Done,
                onClick = onChoose,
            )
        }

        Spacer(Modifier.height(13.dp))

        LuminousPracticeButton(
            onClick = onPractice,
            modifier = Modifier.testTag("practice_button"),
        )

        Spacer(Modifier.height(13.dp))

        HomeFooterCard(onAbout = onAbout)
    }
}

@Composable
private fun HomeHeroCard() {
    val c = LocalAppColors.current
    val reduceMotion = LocalAppReduceMotion.current
    val largeText = LocalDensity.current.fontScale > 1.3f
    val candidateScroll = rememberScrollState()
    var selectedIdx by remember { mutableIntStateOf(0) }
    var interacted by remember { mutableStateOf(false) }
    var pulseToken by remember { mutableIntStateOf(0) }
    var pulsing by remember { mutableStateOf(false) }
    LaunchedEffect(pulseToken) {
        if (pulseToken > 0) {
            pulsing = true
            delay(520)
            pulsing = false
        }
    }

    val shape = RoundedCornerShape(26.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = c.shadowColor,
                spotColor = c.shadowColor,
            ),
        shape = shape,
        color = c.surface,
        border = BorderStroke(1.dp, c.line),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val glow1 = when {
                        !c.softPop -> c.mint.copy(alpha = 0.08f)
                        c.dark -> Color(0x2927B092)
                        else -> Color(0x1C22C6A1)
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glow1, Color.Transparent),
                            center = Offset(size.width * 0.96f, size.height * 0.84f),
                            radius = size.width * 0.62f,
                        ),
                        radius = size.width * 0.62f,
                        center = Offset(size.width * 0.96f, size.height * 0.84f),
                    )
                    if (c.softPop) {
                        val glow2 = if (c.dark) Color(0x1F918DE6) else Color(0x1CFFD462)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glow2, Color.Transparent),
                                center = Offset(size.width * 0.88f, size.height * 0.12f),
                                radius = size.width * 0.46f,
                            ),
                            radius = size.width * 0.46f,
                            center = Offset(size.width * 0.88f, size.height * 0.12f),
                        )
                    }
                },
        ) {
            HeroDecorOverlay(
                arc2Color = c.mintDeep,
                topOffset = 52.dp,
                modifier = Modifier.align(Alignment.TopEnd),
            )

            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 16.dp)) {
                // Interactive Mini Candidate Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(17.dp))
                        .background(c.bg)
                        .border(1.dp, c.lineSoft, RoundedCornerShape(17.dp))
                        .then(if (largeText) Modifier.horizontalScroll(candidateScroll) else Modifier)
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    HeroSampleCandidates.forEachIndexed { idx, item ->
                        val active = idx == selectedIdx
                        val itemShape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .then(if (largeText) Modifier.width(96.dp) else Modifier.weight(1f))
                                .clip(itemShape)
                                .background(if (active) c.mintTint else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (active) c.mint.copy(alpha = 0.28f) else Color.Transparent,
                                    shape = itemShape,
                                )
                                .clickable(role = Role.Tab) {
                                    selectedIdx = idx
                                    interacted = true
                                    pulseToken++
                                }
                                .semantics { selected = active }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = item.en,
                                fontFamily = c.latinFont,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) c.mintDeep else c.subtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.zh,
                                fontSize = 14.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) c.mintDeep else c.ink,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(15.dp))

                // Headline with mint highlight pill behind "拾起"
                HeroHeadline()

                Spacer(Modifier.height(8.dp))

                Text(
                    text = "熟悉的中文键盘，多一行英文释义。\n点按候选输入中文，长按看看完整英文。",
                    fontSize = 13.sp,
                    lineHeight = 21.5.sp,
                    color = c.subtle,
                )

                Spacer(Modifier.height(13.dp))

                // Gloss bar
                val current = HeroSampleCandidates[selectedIdx]
                val barBg by animateColorAsState(
                    targetValue = if (pulsing) c.mintTintSoft else c.surfaceSoft,
                    animationSpec = tween(if (reduceMotion) 0 else 200),
                    label = "glossBg",
                )
                val barBorder by animateColorAsState(
                    targetValue = if (pulsing) c.mint.copy(alpha = 0.40f) else c.line,
                    animationSpec = tween(if (reduceMotion) 0 else 200),
                    label = "glossBorder",
                )
                val glossModifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(barBg)
                    .border(1.dp, barBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                if (largeText) {
                    Column(glossModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HeroGlossDetails(current, Modifier.fillMaxWidth())
                        HeroGlossHint(interacted)
                    }
                } else {
                    Row(
                        modifier = glossModifier,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HeroGlossDetails(current, Modifier.weight(1f))
                        HeroGlossHint(interacted)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroGlossDetails(current: SampleCandidate, modifier: Modifier) {
    val c = LocalAppColors.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = current.en,
            fontFamily = c.latinFont,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = c.mintDeep,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(c.violetTint)
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(
                text = current.pos,
                fontFamily = c.latinFont,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = c.iris,
                maxLines = 1,
            )
        }
        Text(
            text = current.def,
            modifier = Modifier.weight(1f),
            fontSize = 11.5.sp,
            color = c.subtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeroGlossHint(interacted: Boolean) {
    val c = LocalAppColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(c.mintTint)
            .padding(horizontal = 7.5.dp, vertical = 2.dp),
    ) {
        Text(
            text = if (interacted) "长按查看释义" else "点候选试看",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.mintDeep,
            maxLines = 1,
        )
    }
}

@Composable
private fun HeroHeadline() {
    val c = LocalAppColors.current
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val headline = remember(c.mintDeep) {
        buildAnnotatedString {
            append("照常输入，\n顺便")
            withStyle(SpanStyle(color = c.mintDeep)) {
                append("拾起")
            }
            append("一个词。")
        }
    }
    // Highlight indices of "拾起" -> index 8..9 (0..4="照常输入，", 5='\n', 6..7="顺便", 8..9="拾起")
    Text(
        text = headline,
        fontSize = 25.sp,
        lineHeight = 34.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = c.inkStrong,
        onTextLayout = { layoutResult = it },
        modifier = Modifier.drawWithContent {
            layoutResult?.let { layout ->
                if (headline.length >= 10) {
                    val startBox = layout.getBoundingBox(8)
                    val endBox = layout.getBoundingBox(9)
                    val barHeight = 7.dp.toPx()
                    val boxes = if (startBox.top == endBox.top) {
                        listOf(Rect(startBox.left, startBox.top, endBox.right, endBox.bottom))
                    } else {
                        listOf(startBox, endBox)
                    }
                    boxes.forEach { bounds ->
                        drawRoundRect(
                            color = c.mintTint,
                            topLeft = Offset(bounds.left - 1.dp.toPx(), bounds.bottom - barHeight - 2.dp.toPx()),
                            size = Size(bounds.width + 2.dp.toPx(), barHeight),
                            cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
                        )
                    }
                }
            }
            drawContent()
        },
    )
}

@Composable
private fun SetupStepCard(
    number: String,
    badgeBg: Color,
    badgeInk: Color,
    title: String,
    donePill: String,
    subtitle: String,
    done: Boolean,
    nextUp: Boolean,
    cardEnabled: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(20.dp)
    val bgColor = when {
        !cardEnabled -> c.surfaceSoft
        done -> c.mintTintSoft
        else -> c.surface
    }
    val borderColor = when {
        done -> c.mint.copy(alpha = 0.36f)
        nextUp -> c.mint.copy(alpha = 0.34f)
        else -> c.line
    }
    val shadowElev = when {
        !cardEnabled -> 0.dp
        nextUp -> 6.dp
        else -> 3.dp
    }
    val shadowTint = if (nextUp) c.mintGlow else c.shadowColor

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (cardEnabled) 1f else 0.64f }
            .then(
                if (shadowElev > 0.dp) {
                    Modifier.shadow(shadowElev, shape, ambientColor = shadowTint, spotColor = shadowTint)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(enabled = cardEnabled, role = Role.Button, onClick = onClick),
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(
                        if (done) {
                            Modifier.shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = c.mintGlow, spotColor = c.mintGlow)
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (done) c.mint else badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (done) "✓" else number,
                    fontFamily = c.numFont,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (done) Color.White else badgeInk,
                )
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f, fill = false),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.inkStrong,
                    )
                    if (done) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.mintTint)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = donePill,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.mintDeep,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.5.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = c.subtle,
                )
            }
            if (cardEnabled) {
                AppVectorIcon(kind = AppIconKind.ChevronRight, tint = c.subtle, size = 18.dp)
            } else {
                AppVectorIcon(kind = AppIconKind.Lock, tint = c.subtle, size = 16.dp)
            }
        }
    }
}

@Composable
private fun LuminousPracticeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val reduceMotion = LocalAppReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.982f else 1f,
        animationSpec = tween(120),
        label = "ctaScale",
    )
    val shape = RoundedCornerShape(19.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (pressed) 4.dp else 10.dp,
                shape = shape,
                ambientColor = c.actionShadow,
                spotColor = c.actionShadow,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to c.actionGradStart,
                        0.5f to c.actionGradMid,
                        1f to c.actionGradEnd,
                    ),
                ),
            )
            .drawBehind {
                drawCtaDecor(c.ctaArtAlpha)
                // Glossy top inner rim
                drawLine(
                    color = Color.White.copy(alpha = 0.28f),
                    start = Offset(18.dp.toPx(), 1.dp.toPx()),
                    end = Offset(size.width - 18.dp.toPx(), 1.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            AppVectorIcon(kind = AppIconKind.Keyboard, tint = c.actionInk, size = 18.dp)
            Text(
                text = "试打几句",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                color = c.actionInk,
            )
            AppVectorIcon(kind = AppIconKind.ArrowRight, tint = c.actionInk.copy(alpha = 0.92f), size = 16.dp)
        }
    }
}

@Composable
private fun HomeFooterCard(onAbout: () -> Unit) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(19.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = c.surfaceSoft,
        border = BorderStroke(1.dp, c.line),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                PrivacyShieldBadge()
                Text(
                    text = "离线运行 · 中文选词只记在本机",
                    fontSize = 11.5.sp,
                    color = c.subtle,
                )
            }
            HorizontalDivider(color = c.lineSoft, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .clickable(role = Role.Button, onClick = onAbout)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontFamily = c.latinFont, fontWeight = FontWeight.Bold, color = c.inkStrong)) {
                            append(BuildConfig.VERSION_NAME)
                        }
                        append(" · 词库与开源许可")
                    },
                    modifier = Modifier.weight(1f),
                    fontSize = 12.5.sp,
                    color = c.subtle,
                )
                AppVectorIcon(kind = AppIconKind.ChevronRight, tint = c.subtle, size = 16.dp)
            }
        }
    }
}
