// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import org.studyime.android.settings.KeyboardSkin

internal enum class AppIconKind {
    Sun,
    Moon,
    Menu,
    Back,
    ChevronRight,
    Lock,
    Trash,
    ShieldCheck,
    Keyboard,
    ArrowRight,
    Sparkle,
    Monitor,
    Upload,
    Download,
    ChatEnglish,
    LearningStar,
    Clipboard,
    Haptics,
    ReduceMotion,
}

private fun parsePath(data: String): Path = PathParser().parsePathString(data).toPath()

private val LogoTopArc by lazy { parsePath("M59.5 27 A14 14 0 1 0 48 49") }
private val LogoBottomArc by lazy { parsePath("M48 49 A14 14 0 1 1 36.5 71") }

private val HeroArc1 by lazy { parsePath("M12 152C66 136 128 72 154 -6") }
private val HeroArc2 by lazy { parsePath("M46 154C92 128 146 72 162 12") }
private val HeroStar1 by lazy { parsePath("M116 18L121 29L136 32L121 35L116 46L111 35L96 32L111 29Z") }
private val HeroStar2 by lazy { parsePath("M138 78Q140 86 148 88Q140 90 138 98Q136 90 128 88Q136 86 138 78Z") }

private val CtaArc1 by lazy { parsePath("M242 58C274 44 310 18 338 -8") }
private val CtaArc2 by lazy { parsePath("M276 58C302 42 328 20 350 -2") }
private val CtaStar1 by lazy { parsePath("M298 11L300.5 16L306 17.5L300.5 19L298 24L295.5 19L290 17.5L295.5 16Z") }
private val CtaStar2 by lazy { parsePath("M32 30Q33.5 34.5 38 36Q33.5 37.5 32 42Q30.5 37.5 26 36Q30.5 34.5 32 30Z") }

private val MoonPath by lazy { parsePath("M14.5 6C12.2 14.3 18.7 22 26.3 20.1C24.3 25 19.2 27.6 14 26.4C8.2 25 4.8 20.1 5.7 14.6C6.4 10.2 9.8 6.7 14.5 6Z") }
private val ShieldPath by lazy { parsePath("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z") }
private val SparklePath by lazy { parsePath("M12 3l1.6 4.4L18 9l-4.4 1.6L12 15l-1.6-4.4L6 9l4.4-1.6Z") }
private val LearningStarPath by lazy { parsePath("M12 3l1.9 4.9L19 9.8l-5.1 1.9L12 16.6l-1.9-4.9L5 9.8l5.1-1.9Z") }
private val ChatBubblePath by lazy { parsePath("M26.27 15.7V10.83C26.27 7.5 24.18 5.65 20.97 5.65H10.57C7.31 5.65 5.1 7.68 5.1 10.98V17.72C5.1 20.88 7.03 22.89 9.72 23.08L9.65 26.06C9.65 26.49 9.93 26.65 10.32 26.39L15.03 23.14H17.2") }
private val ChatLetterAPath by lazy { parsePath("M11.03 18.09L14.55 10.45C14.82 9.27 15.34 9.27 15.61 10.45L19.13 18.09M12.22 15.51H17.94") }
private val ChatCheckPath by lazy { parsePath("M20.42 21.86L23.03 24.3L27.74 18.99") }
private val ClipboardBoxPath by lazy { parsePath("M6 25V11.2C6 8.4 8 6.8 10.6 6.8H21.4C24 6.8 26 8.4 26 11.2V25") }
private val SmallMoonPath by lazy { parsePath("M20 14.5A8.5 8.5 0 0 1 9.5 4a7.5 7.5 0 1 0 10.5 10.5Z") }

@Composable
internal fun AppBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalAppColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .drawBehind {
                val r1 = size.width * 0.62f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.bgAmbient1, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.05f),
                        radius = r1,
                    ),
                    radius = r1,
                    center = Offset(size.width * 0.88f, size.height * 0.05f),
                )
                val r2 = size.width * 0.56f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.bgAmbient2, Color.Transparent),
                        center = Offset(size.width * 0.10f, size.height * 0.11f),
                        radius = r2,
                    ),
                    radius = r2,
                    center = Offset(size.width * 0.10f, size.height * 0.11f),
                )
            },
        content = content,
    )
}

@Composable
internal fun SeepBrandLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val scaleFactor = minOf(this.size.width, this.size.height) / 80f
        scale(scaleFactor, scaleFactor, pivot = Offset.Zero) {
            translate(-10f, -9f) {
                drawPath(
                    path = LogoTopArc,
                    color = Color(0xFF1FC8A0),
                    style = Stroke(width = 11f, cap = StrokeCap.Round),
                )
                drawPath(
                    path = LogoBottomArc,
                    color = Color(0xFF6C63E0),
                    style = Stroke(width = 11f, cap = StrokeCap.Round),
                )
                drawCircle(
                    color = Color(0xFFFFD04F),
                    radius = 6f,
                    center = Offset(66f, 42f),
                )
            }
        }
    }
}

@Composable
internal fun BrandMarkBadge(
    badgeSize: Dp = 38.dp,
    logoSize: Dp = 26.dp,
    cornerRadius: Dp = 13.dp,
    elevation: Dp = 3.dp,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(badgeSize)
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = c.shadowColor,
                spotColor = c.shadowColor,
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(c.logoSurfaceTop, c.logoSurfaceBottom)))
            .border(1.dp, c.line, shape),
        contentAlignment = Alignment.Center,
    ) {
        SeepBrandLogo(logoSize)
    }
}

@Composable
internal fun AppVectorIcon(
    kind: AppIconKind,
    tint: Color,
    size: Dp = 20.dp,
    secondaryTint: Color = tint,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(size)) {
        when (kind) {
            AppIconKind.Sun -> {
                val u = this.size.minDimension / 32f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.3f, cap = StrokeCap.Round)
                    drawCircle(tint, 5.1f, Offset(16f, 16f), style = stroke)
                    drawLine(tint, Offset(16f, 4.5f), Offset(16f, 7f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(16f, 25f), Offset(16f, 27.5f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(4.5f, 16f), Offset(7f, 16f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(25f, 16f), Offset(27.5f, 16f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(7.8f, 7.8f), Offset(9.6f, 9.6f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(22.4f, 22.4f), Offset(24.2f, 24.2f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(7.8f, 24.2f), Offset(9.6f, 22.4f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(22.4f, 9.6f), Offset(24.2f, 7.8f), 2.3f, StrokeCap.Round)
                }
            }
            AppIconKind.Moon -> {
                val u = this.size.minDimension / 32f
                scale(u, u, Offset.Zero) {
                    drawPath(MoonPath, tint, style = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            AppIconKind.Menu -> {
                val u = this.size.minDimension / 32f
                scale(u, u, Offset.Zero) {
                    drawLine(tint, Offset(11.5f, 8f), Offset(23f, 8f), 2.5f, StrokeCap.Round)
                    drawLine(tint, Offset(5.5f, 16f), Offset(26.5f, 16f), 2.5f, StrokeCap.Round)
                    drawLine(tint, Offset(8f, 24f), Offset(19.5f, 24f), 2.5f, StrokeCap.Round)
                }
            }
            AppIconKind.Back -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val p = Path().apply { moveTo(15f, 18f); lineTo(9f, 12f); lineTo(15f, 6f) }
                    drawPath(p, tint, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            AppIconKind.ChevronRight -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val p = Path().apply { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
                    drawPath(p, tint, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            AppIconKind.Lock -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawRoundRect(tint, Offset(5f, 11f), Size(14f, 10f), CornerRadius(2.5f, 2.5f), style = stroke)
                    drawArc(tint, 180f, 180f, false, Offset(8f, 3f), Size(8f, 8f), style = stroke)
                    drawLine(tint, Offset(8f, 7f), Offset(8f, 11f), 2.1f, StrokeCap.Round)
                    drawLine(tint, Offset(16f, 7f), Offset(16f, 11f), 2.1f, StrokeCap.Round)
                }
            }
            AppIconKind.Trash -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawLine(tint, Offset(3f, 6f), Offset(21f, 6f), 2.2f, StrokeCap.Round)
                    val top = Path().apply { moveTo(8f, 6f); lineTo(8f, 4f); lineTo(16f, 4f); lineTo(16f, 6f) }
                    drawPath(top, tint, style = stroke)
                    val body = Path().apply { moveTo(6f, 6f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6f) }
                    drawPath(body, tint, style = stroke)
                }
            }
            AppIconKind.ShieldCheck -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawPath(ShieldPath, tint, style = stroke)
                    val check = Path().apply { moveTo(9.5f, 12.2f); lineTo(11.3f, 14f); lineTo(14.9f, 10.2f) }
                    drawPath(check, tint, style = stroke)
                }
            }
            AppIconKind.Keyboard -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawRoundRect(tint, Offset(2.5f, 5f), Size(19f, 14f), CornerRadius(4f, 4f), style = stroke)
                    listOf(7f, 10.5f, 14f, 17.5f).forEach { x ->
                        drawCircle(tint, 1.05f, Offset(x, 9.5f))
                    }
                    drawLine(tint, Offset(8.5f, 14f), Offset(15.5f, 14f), 2.1f, StrokeCap.Round)
                }
            }
            AppIconKind.ArrowRight -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawLine(tint, Offset(5f, 12f), Offset(18f, 12f), 2.3f, StrokeCap.Round)
                    val head = Path().apply { moveTo(12.5f, 6.5f); lineTo(18f, 12f); lineTo(12.5f, 17.5f) }
                    drawPath(head, tint, style = stroke)
                }
            }
            AppIconKind.Sparkle -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    drawPath(SparklePath, tint, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(secondaryTint, 1.7f, Offset(18.5f, 17.5f))
                }
            }
            AppIconKind.Monitor -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawRoundRect(tint, Offset(3f, 4f), Size(18f, 12f), CornerRadius(2.5f, 2.5f), style = stroke)
                    drawLine(tint, Offset(8f, 20f), Offset(16f, 20f), 2.1f, StrokeCap.Round)
                    drawLine(tint, Offset(12f, 16f), Offset(12f, 20f), 2.1f, StrokeCap.Round)
                }
            }
            AppIconKind.Upload -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawLine(tint, Offset(12f, 15f), Offset(12f, 4f), 2.2f, StrokeCap.Round)
                    val head = Path().apply { moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f) }
                    drawPath(head, tint, style = stroke)
                    val tray = Path().apply {
                        moveTo(4f, 16f); lineTo(4f, 18.5f)
                        arcTo(Rect(4f, 16f, 9f, 21f), 180f, -90f, false)
                        lineTo(17.5f, 21f)
                        arcTo(Rect(15f, 16f, 20f, 21f), 90f, -90f, false)
                        lineTo(20f, 16f)
                    }
                    drawPath(tray, tint, style = stroke)
                }
            }
            AppIconKind.Download -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawLine(tint, Offset(12f, 4f), Offset(12f, 15f), 2.2f, StrokeCap.Round)
                    val head = Path().apply { moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f) }
                    drawPath(head, tint, style = stroke)
                    val tray = Path().apply {
                        moveTo(4f, 16f); lineTo(4f, 18.5f)
                        arcTo(Rect(4f, 16f, 9f, 21f), 180f, -90f, false)
                        lineTo(17.5f, 21f)
                        arcTo(Rect(15f, 16f, 20f, 21f), 90f, -90f, false)
                        lineTo(20f, 16f)
                    }
                    drawPath(tray, tint, style = stroke)
                }
            }
            AppIconKind.ChatEnglish -> {
                val u = this.size.minDimension / 32f
                scale(u, u, Offset.Zero) {
                    drawPath(ChatBubblePath, tint, style = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(ChatLetterAPath, tint, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(ChatCheckPath, secondaryTint, style = Stroke(2.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            AppIconKind.LearningStar -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    drawPath(LearningStarPath, tint, style = Stroke(2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(secondaryTint, 2.2f, Offset(18.5f, 17.5f))
                }
            }
            AppIconKind.Clipboard -> {
                val u = this.size.minDimension / 32f
                scale(u, u, Offset.Zero) {
                    drawPath(ClipboardBoxPath, tint, style = Stroke(2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawLine(tint, Offset(11.8f, 15.2f), Offset(20.2f, 15.2f), 2.3f, StrokeCap.Round)
                    drawLine(tint, Offset(11.8f, 20.2f), Offset(17.2f, 20.2f), 2.3f, StrokeCap.Round)
                }
            }
            AppIconKind.Haptics -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawRoundRect(tint, Offset(7f, 4f), Size(10f, 16f), CornerRadius(2.5f, 2.5f), style = stroke)
                    drawLine(tint, Offset(3.5f, 8.5f), Offset(3.5f, 15.5f), 2.1f, StrokeCap.Round)
                    drawLine(tint, Offset(20.5f, 8.5f), Offset(20.5f, 15.5f), 2.1f, StrokeCap.Round)
                }
            }
            AppIconKind.ReduceMotion -> {
                val u = this.size.minDimension / 24f
                scale(u, u, Offset.Zero) {
                    val stroke = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawCircle(tint, 8f, Offset(12f, 12f), style = stroke)
                    drawLine(tint, Offset(9f, 12f), Offset(15f, 12f), 2.1f, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun SmallSegmentMoonIcon(tint: Color, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        scale(u, u, Offset.Zero) {
            drawPath(SmallMoonPath, tint, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun HeroDecorOverlay(
    arc2Color: Color,
    topOffset: Dp = 52.dp,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    Canvas(
        modifier = modifier
            .offset(x = 12.dp, y = topOffset)
            .size(152.dp),
    ) {
        val u = minOf(size.width, size.height) / 160f
        scale(u, u, Offset.Zero) {
            val a = c.heroDecorAlpha
            drawPath(HeroArc1, c.mint.copy(alpha = 0.22f * a), style = Stroke(5.5f, cap = StrokeCap.Round))
            drawPath(HeroArc2, arc2Color.copy(alpha = 0.16f * a), style = Stroke(2.5f, cap = StrokeCap.Round))
            drawPath(HeroStar1, c.mint.copy(alpha = 0.32f * a))
            drawPath(HeroStar2, c.goldBar.copy(alpha = 0.84f * a))
        }
    }
}

internal fun DrawScope.drawCtaDecor(alphaScale: Float) {
    if (alphaScale <= 0f) return
    val sx = size.width / 342f
    val sy = size.height / 54f
    val u = maxOf(sx, sy)
    translate(left = size.width - 342f * u, top = (size.height - 54f * u) / 2f) {
        scale(u, u, Offset.Zero) {
            drawPath(CtaArc1, Color.White.copy(alpha = 0.24f * alphaScale), style = Stroke(3.8f, cap = StrokeCap.Round))
            drawPath(CtaArc2, Color.White.copy(alpha = 0.14f * alphaScale), style = Stroke(2.0f, cap = StrokeCap.Round))
            drawPath(CtaStar1, Color.White.copy(alpha = 0.52f * alphaScale))
            drawPath(CtaStar2, Color.White.copy(alpha = 0.28f * alphaScale))
        }
    }
}

@Composable
internal fun KeycapIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalAppColors.current
    val reduceMotion = LocalAppReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.92f else 1f,
        animationSpec = tween(120),
        label = "keycapBtnScale",
    )
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .shadow(
                    elevation = 3.dp,
                    shape = shape,
                    ambientColor = c.shadowColor,
                    spotColor = c.shadowColor,
                )
                .clip(shape)
                .background(if (pressed) c.surfaceSoft else c.surface)
                .border(1.dp, c.line, shape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

@Composable
internal fun AppTopBar(
    screen: String,
    skin: KeyboardSkin,
    licenseOpen: Boolean,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onClearPractice: (() -> Unit)? = null,
) {
    val c = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (screen == "home") {
            BrandMarkBadge()
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Seep Type",
                    modifier = Modifier.weight(1f, fill = false),
                    fontFamily = c.latinFont,
                    fontSize = 19.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    color = c.inkStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.mintTint)
                        .border(1.dp, c.mint.copy(alpha = 0.22f), CircleShape)
                        .padding(horizontal = 8.5.dp, vertical = 2.5.dp),
                ) {
                    Text(
                        text = skin.title,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.mintDeep,
                        maxLines = 1,
                    )
                }
            }
            KeycapIconButton(
                contentDescription = "切换浅深色",
                onClick = onToggleTheme,
            ) {
                AppVectorIcon(
                    kind = if (c.dark) AppIconKind.Sun else AppIconKind.Moon,
                    tint = c.ink,
                    size = 20.dp,
                )
            }
            KeycapIconButton(
                contentDescription = "设置",
                onClick = onOpenSettings,
            ) {
                AppVectorIcon(
                    kind = AppIconKind.Menu,
                    tint = c.ink,
                    size = 20.dp,
                )
            }
        } else {
            KeycapIconButton(
                contentDescription = "返回",
                onClick = onBack,
            ) {
                AppVectorIcon(
                    kind = AppIconKind.Back,
                    tint = c.ink,
                    size = 20.dp,
                )
            }
            val title = when {
                screen == "practice" -> "随手记"
                screen == "settings" -> "键盘设置"
                screen == "about" && licenseOpen -> "开源许可"
                screen == "about" -> "关于 Seep Type"
                else -> "Seep Type"
            }
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = c.inkStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (screen == "practice" && onClearPractice != null) {
                KeycapIconButton(
                    contentDescription = "清空内容",
                    onClick = onClearPractice,
                ) {
                    AppVectorIcon(
                        kind = AppIconKind.Trash,
                        tint = c.coral,
                        size = 18.dp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SpCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    containerColor: Color? = null,
    borderColor: Color? = null,
    elevation: Dp = 4.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = c.shadowColor,
                spotColor = c.shadowColor,
            ),
        shape = shape,
        color = containerColor ?: c.surface,
        border = BorderStroke(1.dp, borderColor ?: c.line),
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
internal fun SectionHead(
    title: String,
    dotColor: Color,
    haloColor: Color,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalAppColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(haloColor),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.subtle,
                letterSpacing = 0.2.sp,
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
internal fun SpSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val reduceMotion = LocalAppReduceMotion.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.mint else c.line,
        animationSpec = tween(if (reduceMotion) 0 else 200),
        label = "spSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = if (reduceMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 560f),
        label = "spSwitchThumb",
    )
    Box(
        modifier = modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(
                width = 1.dp,
                color = if (checked) c.mintDetail.copy(alpha = 0.28f) else c.lineSoft,
                shape = CircleShape,
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(20.dp)
                .shadow(2.dp, CircleShape, ambientColor = Color(0x33181E30), spotColor = Color(0x33181E30))
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

internal data class SegmentOption<T>(
    val value: T,
    val label: String,
    val leadingIcon: (@Composable (Color) -> Unit)? = null,
)

@Composable
internal fun <T> SpSegmentedControl(
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAppColors.current
    val largeText = LocalDensity.current.fontScale > 1.3f
    val containerShape = RoundedCornerShape(15.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(c.bg)
            .border(1.dp, c.lineSoft, containerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val isSelected = option.value == selected
            val btnShape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .then(
                        if (isSelected) {
                            Modifier.shadow(2.dp, btnShape, ambientColor = c.shadowColor, spotColor = c.shadowColor)
                        } else {
                            Modifier
                        }
                    )
                    .clip(btnShape)
                    .background(if (isSelected) c.surface else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) c.line else Color.Transparent,
                        shape = btnShape,
                    )
                    .clickable(role = Role.Tab, onClick = { onSelect(option.value) })
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (isSelected) c.mintDeep else c.subtle
                if (largeText) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        option.leadingIcon?.invoke(tint)
                        Text(
                            text = option.label,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = tint,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        option.leadingIcon?.invoke(tint)
                        Text(
                            text = option.label,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

internal enum class SpSoftButtonStyle {
    Default,
    Primary,
    Danger,
}

@Composable
internal fun SpSoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SpSoftButtonStyle = SpSoftButtonStyle.Default,
    enabled: Boolean = true,
    leadingIcon: AppIconKind? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
) {
    val c = LocalAppColors.current
    val largeText = LocalDensity.current.fontScale > 1.3f
    val shape = RoundedCornerShape(14.dp)
    val bgColor = when (style) {
        SpSoftButtonStyle.Default -> c.surfaceSoft
        SpSoftButtonStyle.Primary -> c.mintTint
        SpSoftButtonStyle.Danger -> c.coralTint
    }
    val borderColor = when (style) {
        SpSoftButtonStyle.Default -> c.line
        SpSoftButtonStyle.Primary -> c.mint.copy(alpha = 0.34f)
        SpSoftButtonStyle.Danger -> c.coral.copy(alpha = 0.30f)
    }
    val inkColor = when (style) {
        SpSoftButtonStyle.Default -> c.ink
        SpSoftButtonStyle.Primary -> c.mintDeep
        SpSoftButtonStyle.Danger -> c.coral
    }
    Surface(
        modifier = modifier
            .heightIn(min = 42.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            if (leadingIcon != null) {
                AppVectorIcon(kind = leadingIcon, tint = inkColor, size = 15.dp)
            }
            Text(
                text = text,
                modifier = Modifier.weight(1f, fill = false),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = inkColor,
                maxLines = if (largeText) Int.MAX_VALUE else 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SpSliderBlock(
    title: String,
    value: Float,
    steps: List<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    helperNote: String? = null,
) {
    val c = LocalAppColors.current
    val largeText = LocalDensity.current.fontScale > 1.3f
    val currentIndex = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - value) } ?: 0
    val pctLabel = "${(steps[currentIndex] * 100f).roundToInt()}%"
    val fraction = if (steps.size <= 1) 0f else currentIndex.toFloat() / (steps.size - 1).toFloat()
    var trackWidthPx by remember { mutableIntStateOf(1) }

    fun indexForOffset(x: Float): Int {
        val ratio = (x / trackWidthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (ratio * (steps.size - 1)).roundToInt().coerceIn(0, steps.lastIndex)
    }

    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.inkStrong,
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(c.mintTint)
                    .padding(horizontal = 9.5.dp, vertical = 2.5.dp),
            ) {
                Text(
                    text = pctLabel,
                    fontFamily = c.latinFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.mintDeep,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .onSizeChanged { trackWidthPx = it.width }
                .semantics {
                    contentDescription = title
                    stateDescription = pctLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = steps[currentIndex],
                        range = steps.first()..steps.last(),
                        steps = (steps.size - 2).coerceAtLeast(0),
                    )
                    setProgress { requested ->
                        val nextIndex = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - requested) } ?: 0
                        if (nextIndex == currentIndex) {
                            false
                        } else {
                            onValueChange(steps[nextIndex])
                            true
                        }
                    }
                }
                .pointerInput(steps) {
                    detectTapGestures { offset ->
                        onValueChange(steps[indexForOffset(offset.x)])
                    }
                }
                .pointerInput(steps) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onValueChange(steps[indexForOffset(change.position.x)])
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(26.dp)) {
                val thumbRadius = 11.dp.toPx()
                val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
                val cy = size.height / 2f
                val trackHeight = 7.dp.toPx()
                val trackRadius = trackHeight / 2f
                val startX = thumbRadius
                val thumbX = startX + usableWidth * fraction

                // Unfilled track
                drawRoundRect(
                    color = c.bg,
                    topLeft = Offset(startX, cy - trackRadius),
                    size = Size(usableWidth, trackHeight),
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                )
                drawRoundRect(
                    color = c.lineSoft,
                    topLeft = Offset(startX, cy - trackRadius),
                    size = Size(usableWidth, trackHeight),
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                    style = Stroke(1.dp.toPx()),
                )
                // Filled track
                val filledWidth = (thumbX - startX).coerceAtLeast(trackHeight)
                drawRoundRect(
                    color = c.mint,
                    topLeft = Offset(startX, cy - trackRadius),
                    size = Size(filledWidth, trackHeight),
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                )
                // Thumb glow + white body + mint ring
                drawCircle(
                    color = c.mintGlow,
                    radius = thumbRadius + 2.5.dp.toPx(),
                    center = Offset(thumbX, cy),
                )
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius,
                    center = Offset(thumbX, cy),
                )
                drawCircle(
                    color = c.mint,
                    radius = thumbRadius - 1.5.dp.toPx(),
                    center = Offset(thumbX, cy),
                    style = Stroke(3.dp.toPx()),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val labeledSteps = if (largeText) listOf(steps.first(), steps.last()) else steps
            labeledSteps.forEach { step ->
                val label = "${(step * 100f).roundToInt()}%"
                Text(
                    text = label,
                    fontFamily = c.latinFont,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.muted,
                )
            }
        }
        if (helperNote != null) {
            Text(
                text = helperNote,
                fontSize = 11.5.sp,
                lineHeight = 18.sp,
                color = c.subtle,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            )
        }
    }
}

@Composable
internal fun SettingIconBadge(
    background: Color,
    border: Color,
    iconKind: AppIconKind,
    iconTint: Color,
    secondaryTint: Color = iconTint,
    iconSize: Dp = 19.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        AppVectorIcon(
            kind = iconKind,
            tint = iconTint,
            secondaryTint = secondaryTint,
            size = iconSize,
        )
    }
}

@Composable
internal fun PrivacyShieldBadge(modifier: Modifier = Modifier) {
    val c = LocalAppColors.current
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.mintTint),
        contentAlignment = Alignment.Center,
    ) {
        AppVectorIcon(kind = AppIconKind.ShieldCheck, tint = c.mintDeep, size = 14.dp)
    }
}

@Composable
internal fun SpConfirmDialog(
    title: String,
    body: String,
    cancelLabel: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmTestTag: String? = null,
) {
    val c = LocalAppColors.current
    val shape = RoundedCornerShape(26.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .shadow(20.dp, shape, ambientColor = c.shadowColor, spotColor = c.shadowColor),
            shape = shape,
            color = c.surface,
            border = BorderStroke(1.dp, c.line),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.inkStrong,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = body,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    color = c.subtle,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpSoftButton(
                        text = cancelLabel,
                        onClick = onDismiss,
                        style = SpSoftButtonStyle.Default,
                        modifier = Modifier.weight(1f),
                    )
                    SpSoftButton(
                        text = confirmLabel,
                        onClick = onConfirm,
                        style = SpSoftButtonStyle.Danger,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.SpToastOverlay(message: String?) {
    val c = LocalAppColors.current
    val reduceMotion = LocalAppReduceMotion.current
    AnimatedVisibility(
        visible = message != null,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 26.dp, start = 20.dp, end = 20.dp),
        enter = if (reduceMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
        exit = if (reduceMotion) fadeOut(tween(0)) else fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
    ) {
        if (message != null) {
            Box(
                modifier = Modifier
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(c.inkStrong)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    text = message,
                    color = c.surface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}
