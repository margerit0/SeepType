// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.launch
import org.studyime.android.settings.KeyboardPreferences

private class SoftPopPalette(private val dark: Boolean) {
    private fun tone(day: Long, night: Long) = Color(if (dark) night else day)
    val mint = tone(0xFF22C6A1, 0xFF238F79)
    val mintLetter = tone(0xFF90E5C9, 0xFFC5F6E6)
    val mintDetail = tone(0xFF0DAF8F, 0xFF087761)
    val mintLine = tone(0xFFEAFFF4, 0xFFBEEDDC)
    val lemon = listOf(tone(0xFFFFD462, 0xFFB49A51), tone(0xFFFFE781, 0xFFCCB46B), tone(0xFFFAFFA6, 0xFFE0D589))
    val lemonInk = tone(0xFF917014, 0xFF3C3116)
    val lemonMark = tone(0xFFCFB20F, 0xFF655515)
    val lemonGlint = tone(0xFFFFF5AF, 0xFFFFECAB)
    val violet = listOf(tone(0xFF7D7CF4, 0xFF9894DD), tone(0xFF605FC9, 0xFF716DAF), tone(0xFF393982, 0xFF4A467F))
    val violetLetter = tone(0xFFE0DEFF, 0xFFF3F0FF)
    val violetMark = tone(0xFF424194, 0xFF373168)
    val violetGlint = tone(0xFF9391EA, 0xFFC1B8ED)
    val disc = tone(0xFFF6F6F8, 0xFF343744)
    val jade = tone(0xFF35B796, 0xFF8AE1C5)
    val bar = tone(0xFFF8DE80, 0xFFEDCF75)
    val modeInk = tone(0xFF545780, 0xFFBCBDE8)
    private val coral = tone(0xFFED686F, 0xFFF4A2AC)
    private val green = tone(0xFF36BE99, 0xFF86DCC4)
    private val lilac = tone(0xFFA28BC2, 0xFFCBB4E8)
    private val gold = tone(0xFFF6E285, 0xFFF0DB8A)
    private val iris = tone(0xFF7976DF, 0xFFB8AAF5)
    private val pencil = tone(0xFFABABAC, 0xFFBFC1CD)
    fun ink(symbol: String) = when (symbol) {
        "1", "8" -> coral; "2", "6" -> green; "3", "7", "0" -> lilac
        "4", "9" -> gold; "5" -> iris; else -> pencil
    }

    fun digitInk(digit: String) = if (!dark && (digit == "4" || digit == "9")) Color(0xFFE3A92B) else ink(digit)
}

private val LightArt = SoftPopPalette(false)
private val DarkArt = SoftPopPalette(true)

private object Trim {
    val sweep = softPath("M6 154C58 139 125 72 151 -7")
    val rim = softPath("M44 154C88 128 150 67 165 7Q166 -1 154 1")
    val starBig = softPath("M88 13L97 24L122 28L97 32L88 44L79 32L53 28L79 24Z")
    val starSmall = softPath("M129 107Q131 120 144 122Q131 125 129 138Q126 125 113 122Q126 120 129 107Z")
    val railStar = softPath("M0 -11Q2 -2 11 0Q2 2 0 11Q-2 2 -11 0Q-2 -2 0 -11Z")
    val sweepPen = roundStroke(6f)
    val rimPen = roundStroke(3.1f)
    // A two-ink, open-ended family. The send arch is specific to Send; a
    // search, return or commit action must not masquerade as a send button.
    val actions = mapOf(
        "Del" to "M51 10H23Q18 10 15 15L10 23Q7 28 10 33L14 40Q17 45 24 45H51",
        "Send" to "M6 43L20 18Q24 10 32 10Q40 10 44 18L58 43",
        "Done" to "M10 27L25 41Q27 43 29 40L53 13",
        "Search" to "M42 24A15 15 0 1 1 12 24A15 15 0 1 1 42 24ZM38 36L53 49",
        "Next" to "M9 28H50M36 12L52 28L36 44",
        "Prev" to "M55 28H14M28 12L12 28L28 44",
        "Go" to "M9 28H50M36 12L52 28L36 44",
        "Enter" to "M53 10V22Q53 30 44 30H11M23 17L10 30L23 43",
    ).mapValues { softPath(it.value) }
    val actionPen = roundStroke(5.6f)
    val linkTop = softPath("M29 5Q24 1 20 5L7 18Q3 22 6.5 26L14 34")
    val linkBottom = softPath("M19 48Q24 52 28 48L41 35Q45 31 41.5 27L34 19")
    val linkPen = roundStroke(4.7f)
}

// Reference coordinates describe the visible faces, not the touch boxes:
// 106 × 150 letter, 164 × 150 action, 124 × 150 toggle, 306 × 150 space.
private fun DrawScope.unit(faceWidth: Float) = minOf(size.width / faceWidth, size.height / 150f)

internal fun Modifier.softPopOperatorRailFace(cap: KeyCapFrame, dark: Boolean, highlighted: () -> PadOperator?): Modifier {
    val art = if (dark) DarkArt else LightArt
    return cap.inset(this).clip(RoundedCornerShape(cap.radius)).drawWithCache {
        val (w, h) = size
        val sweep = Path().apply {
            moveTo(w * .5f, h + 6.dp.toPx())
            cubicTo(w * .74f, h * .93f, w * .96f, h * .8f, w + 5.dp.toPx(), h * .62f)
        }
        val rim = Path().apply {
            moveTo(w * .8f, h + 6.dp.toPx())
            quadraticTo(w * .97f, h * .93f, w + 5.dp.toPx(), h * .84f)
        }
        val sweepPen = roundStroke(4.2.dp.toPx())
        val rimPen = roundStroke(1.5.dp.toPx())
        val starScale = .4.dp.toPx()
        val inset = cap.vertical.roundToPx()
        val cellHeight = (h + 2 * inset) / PadOperator.entries.size
        val gap = 2.dp.toPx()
        val side = 3.dp.toPx()
        val corner = CornerRadius(cap.radius.toPx() * .85f)
        onDrawBehind {
            drawRect(art.mint)
            drawPath(sweep, art.mintDetail, alpha = .6f, style = sweepPen)
            drawPath(rim, art.mintLine, alpha = .8f, style = rimPen)
            translate(w * .17f, h * .052f) {
                scale(starScale, starScale, pivot = Offset.Zero) { drawPath(Trim.railStar, art.mintDetail) }
            }
            highlighted()?.let { op ->
                val top = (cellHeight * op.ordinal - inset + gap).coerceAtLeast(gap)
                val bottom = (cellHeight * (op.ordinal + 1) - inset - gap).coerceAtMost(h - gap)
                drawRoundRect(art.mintDetail, topLeft = Offset(side, top),
                    size = Size((w - 2 * side).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)), cornerRadius = corner)
            }
        }
    }
}

@Composable
internal fun SoftPopKeyFace(key: KeySpec, prefs: KeyboardPreferences, rowHeight: Dp, enabled: Boolean, pressed: Boolean,
                           press: SoftPopPressMotion?, action: SoftPopActionMotion?) {
    val colors = LocalStudyColors.current
    val art = if (colors.dark) DarkArt else LightArt
    val board = LocalSoftPopBoardMotion.current
    val row = LocalSoftPopRow.current
    val special = key.id == "delete" || key.id == "enter" || key.id == "shift"
    val wash = animateColorAsState(if (!pressed) Color.Transparent else if (special) Color.Black.copy(alpha = .12f) else colors.tint,
        tween(if (prefs.reduceMotion) 0 else 75), label = "softKeyPress")
    val cap = softPopKeyCap(rowHeight)
    val underlay = if (key.id == "delete" && !colors.dark) Modifier.drawWithCache {
            val reach = size.maxDimension * .67f
            val glow = Brush.radialGradient(.6f to Color(0x42FFE385), 1f to Color(0x00FFE385), center = Offset(size.width / 2, size.height / 2), radius = reach)
            onDrawBehind { drawCircle(glow, reach) }
    } else Modifier
    val motion = if (press == null) Modifier else Modifier.softPopCapMotion({ press.scale },
        board?.page?.takeUnless { key.id == "page" }, row)
    Box(cap.inset(Modifier.fillMaxSize().then(underlay)).then(motion).clip(RoundedCornerShape(cap.radius)).drawWithCache {
            val gradient = when (key.id) {
                "delete" -> Brush.linearGradient(art.lemon, Offset.Zero, Offset(size.width, size.height * .35f))
                "enter" -> Brush.linearGradient(art.violet, Offset.Zero, Offset(size.width, size.height))
                else -> null
            }
            onDrawBehind {
                if (gradient != null) drawRect(gradient) else drawRect(if (key.id == "shift") art.mint else colors.key)
                if (wash.value.alpha > 0f) drawRect(wash.value)
            }
        }.clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val textScale = prefs.textScale * LocalDensity.current.fontScale
        when {
            key.letter != null && key.secondary != null -> SoftPopLetter(key.letter, key.secondary, textScale, colors.ink,
                art, board, row, press, action)
            key.isPadDigit -> Canvas(Modifier.fillMaxSize()) {
                drawPadDigit(key.text, textScale, art.digitInk(key.text).copy(alpha = if (enabled) 1f else .4f))
            }
            key.shift != null -> SoftPopShift(key.shift, textScale, art, board?.capitals, prefs.reduceMotion)
            key.id == "delete" || key.id == "enter" -> SoftPopAction(key, textScale, art, action)
            key.id == "details" -> SoftPopDetails(art, enabled, prefs.reduceMotion, action)
            key.id == "space" -> SoftPopSpace(art, press)
            key.id == "comma" || key.id == "." -> SoftPopPunctuation(key, textScale, colors.ink,
                board?.language?.takeIf { board.page.current != "numbers" })
            key.id == "page" -> SoftPopPage(key.text, textScale, colors.ink, board?.page)
            key.id == "mode" -> SoftPopLanguage(key.text, textScale, colors.ink, art.modeInk, board?.language)
            key.icon != null -> Icon(key.icon, null, Modifier.size(22.dp), tint = colors.ink)
            else -> FaceLabel(key.text, SymbolSlot, textScale, Quicksand, FontWeight.Medium, colors.ink)
        }
    }
}

private val LetterRows = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")

@Composable
private fun SoftPopLetter(letter: String, secondary: String, textScale: Float, ink: Color, art: SoftPopPalette,
                          board: SoftPopBoardMotion?, row: Int, press: SoftPopPressMotion?, action: SoftPopActionMotion?) {
    val markIndex = LanguageMarkKeys.indexOf(letter[0].lowercaseChar())
    val column = LetterRows.getOrNull(row)?.indexOf(letter[0]) ?: -1
    Canvas(Modifier.fillMaxSize()) {
        val capitals = board?.capitals
        val wave = if (capitals != null && capitals.previous != capitals.current && column >= 0) {
            val progress = SoftStandard.transform(phase(capitals.elapsed, column * 16 + row * 22, 260))
            7.dp.toPx() * pulse(progress, .4f) * if (capitals.current) -1f else 1f
        } else 0f
        val language = board?.language?.takeIf { markIndex >= 0 }
        val time = language?.let { it.elapsed - markIndex * 16 } ?: 290f
        val mark = if (language != null && time < 100f) secondaryMark(letter[0].lowercaseChar(), language.previous) else secondary
        val markPop = pulse(action?.progress ?: 1f, .4f)
        drawPair(letter, mark, textScale, ink, art.ink(mark), wave, press?.hold ?: 0f, markPop, foldScale(time))
    }
}

private fun foldScale(elapsed: Float): Float =
    if (elapsed < 100f) 1f - SoftIn.transform(phase(elapsed, 0, 100))
    else SoftBack.transform(phase(elapsed, 100, 190))

@Composable
private fun SoftPopSpace(art: SoftPopPalette, press: SoftPopPressMotion?) {
    Canvas(Modifier.fillMaxSize()) {
        val amount = press?.stretch ?: 0f
        val half = size.width * .15f * (1f + .5f * amount)
        val y = center.y + 1.6.dp.toPx() * amount
        drawLine(art.bar, Offset(center.x - half, y), Offset(center.x + half, y),
            5.3f * unit(306f), StrokeCap.Round)
    }
}

@Composable
private fun SoftPopShift(shift: ShiftMode, textScale: Float, art: SoftPopPalette,
                         capitals: SoftPopTransition<Boolean>?, reduced: Boolean) {
    val upper = shift.upper
    val top = remember { Animatable(if (upper) 1f else 0f) }
    val bottom = remember { Animatable(if (upper) 0f else 1f) }
    LaunchedEffect(upper, reduced) {
        launch { moveGroove(top, upper, reduced) }
        launch { moveGroove(bottom, !upper, reduced) }
    }
    val locked = shift == ShiftMode.LOCKED
    val big = animateFloatAsState(if (locked) 1f else 0f, tween(if (locked) 340 else 220), label = "shiftBigStar")
    val small = animateFloatAsState(if (locked) 1f else 0f,
        tween(if (locked) 340 else 220, delayMillis = if (locked) 110 else 0), label = "shiftSmallStar")
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val sweep = PathMeasure().apply { setPath(Trim.sweep, false) }
        val rim = PathMeasure().apply { setPath(Trim.rim, false) }
        val segment = Path()
        onDrawBehind {
            scale(size.width / 164f, size.height / 150f, pivot = Offset.Zero) {
                drawPath(Trim.sweep, art.mintDetail, alpha = .72f, style = Trim.sweepPen)
                drawPath(Trim.rim, art.mintDetail, alpha = .72f, style = Trim.rimPen)
                drawGroove(sweep, segment, if (reduced) (if (upper) 1f else 0f) else top.value, art.mintLine)
                drawGroove(rim, segment, if (reduced) (if (upper) 0f else 1f) else bottom.value, art.mintLine)
                drawStar(Trim.starBig, Offset(88f, 28f), art.mintDetail, if (reduced) if (locked) 1f else 0f else big.value, locked)
                drawStar(Trim.starSmall, Offset(129f, 122f), art.mintDetail, if (reduced) if (locked) 1f else 0f else small.value, locked)
            }
        }
    })
    for (isUpper in listOf(false, true)) {
        FaceLabel(if (isUpper) "AB" else "ab", ShiftSlot, textScale, Quicksand, FontWeight.Normal,
            if (isUpper) Color.White else art.mintLetter) {
            val show = upper == isUpper
            if (capitals == null || capitals.previous == capitals.current) {
                if (show) RestLabel else LabelPose(alpha = 0f)
            } else {
                val direction = if (upper) 1f else -1f
                val progress = if (show) SoftOut.transform(phase(capitals.elapsed, 0, 220))
                    else SoftOut.transform(phase(capitals.elapsed, 0, 130))
                if (show) LabelPose(y = 4.dp.toPx() * direction * (1f - progress), alpha = progress)
                else LabelPose(y = -3.dp.toPx() * direction * progress, alpha = 1f - progress)
            }
        }
    }
}

private suspend fun moveGroove(light: Animatable<Float, AnimationVector1D>, show: Boolean, reduced: Boolean) {
    val target = if (show) 1f else 0f
    if (reduced) light.snapTo(target)
    else if (light.value != target) light.animateTo(target, if (show)
        tween(290, delayMillis = if (light.value == 0f) 150 else 0, easing = SoftOut)
    else tween(200, easing = SoftIn))
}

private fun DrawScope.drawGroove(measure: PathMeasure, segment: Path, amount: Float, color: Color) {
    if (amount <= 0f) return
    segment.rewind()
    measure.getSegment(measure.length * (1f - amount), measure.length, segment, true)
    drawPath(segment, color, style = Trim.rimPen)
}

private fun DrawScope.drawStar(path: Path, pivot: Offset, groove: Color, light: Float, locked: Boolean) {
    drawPath(path, groove)
    if (light <= 0f) return
    val zoom = if (locked) .15f + .85f * light + .64f * pulse(light, .6f) else .7f + .3f * light
    scale(zoom, zoom, pivot) { drawPath(path, Color.White, alpha = light) }
}

private data class Glint(val start: Offset, val end: Offset, val flight: Offset)
private val SideGlint = Glint(Offset(30f, 28f), Offset(40f, 28f), Offset(40f, 0f))
private val EnterGlints = mapOf(
    "Send" to Glint(Offset(32f, 29f), Offset(32f, 41f), Offset(0f, -46f)),
    "Search" to Glint(Offset(20f, 23f), Offset(23f, 19f), Offset(28f, -36f)),
    "Done" to Glint(Offset(33f, 34f), Offset(41f, 24f), Offset(30f, -38f)),
    "Enter" to Glint(Offset(32f, 30f), Offset(40f, 30f), Offset(-42f, 0f)),
    "Next" to SideGlint, "Go" to SideGlint,
    "Prev" to Glint(Offset(26f, 28f), Offset(36f, 28f), Offset(-40f, 0f))
)

@Composable
private fun SoftPopAction(key: KeySpec, textScale: Float, art: SoftPopPalette, action: SoftPopActionMotion?) {
    val del = key.id == "delete"
    val path = Trim.actions[key.caption] ?: Trim.actions.getValue("Enter")
    Canvas(Modifier.fillMaxSize()) {
        val u = unit(164f)
        val progress = action?.progress ?: 1f
        translate(size.width * .34f - 32f * u, size.height * .62f - 28f * u) {
            scale(u, u, pivot = Offset.Zero) {
                if (del) {
                    val bite = pulse(SoftOut.transform(progress), .45f)
                    translate(-7f * bite) { drawPath(path, art.lemonMark, style = Trim.actionPen) }
                    val gone = SoftOut.transform((progress * 2f).coerceAtMost(1f))
                    val restore = SoftOut.transform(phase(progress * 100f, 55, 45))
                    val opacity = if (progress < .5f) 1f - gone else restore
                    val x = if (progress < .5f) -17f * gone else 9f * (1f - restore)
                    drawLine(art.lemonGlint, Offset(51f + x, 27.5f), Offset(59f + x, 27.5f),
                        5.3f, StrokeCap.Round, alpha = opacity)
                } else {
                    val time = progress * 460f
                    val shape = SoftStandard.transform(phase(time, 0, 380))
                    val recoil = pulse(shape, .2f) - .6f * pulse(phase(shape * 100f, 20, 80), .375f)
                    translate(top = 3f * recoil) {
                        scale(1f + .07f * recoil, 1f - .10f * recoil, Offset(32f, 28f)) {
                            drawPath(path, art.violetMark, style = Trim.actionPen)
                        }
                    }
                    val glint = EnterGlints[key.caption] ?: EnterGlints.getValue("Enter")
                    val launch = SoftStandard.transform(phase(time, 0, 190))
                    val restore = SoftOut.transform(phase(time, 230, 230))
                    val offset = glint.flight * if (time < 190f) launch else -.35f * (1f - restore)
                    drawLine(art.violetGlint, glint.start + offset, glint.end + offset, 5f, StrokeCap.Round,
                        alpha = if (time < 190f) 1f - launch else restore)
                }
            }
        }
    }
    FaceLabel(key.caption, CaptionSlot, textScale, Quicksand, FontWeight.SemiBold, if (del) art.lemonInk else art.violetLetter) {
        if (del) RestLabel else LabelPose(y = -1.5.dp.toPx() * pulse(phase((action?.progress ?: 1f) * 460f, 0, 300), .4f))
    }
}

@Composable
private fun SoftPopDetails(art: SoftPopPalette, enabled: Boolean, reduced: Boolean, action: SoftPopActionMotion?) {
    val target = if (enabled) 1f else 0f
    val joined = animateFloatAsState(target, tween(if (reduced) 0 else if (enabled) 300 else 180,
        easing = if (enabled) SoftBack else SoftOut), label = "detailsClasp")
    Canvas(Modifier.fillMaxSize()) {
        val u = unit(164f)
        val join = if (reduced) target else joined.value
        val progress = action?.progress ?: 1f
        val swell = if (enabled) .12f * pulse(join.coerceIn(0f, 1f), .65f) else 0f
        drawCircle(art.disc, 53f * u * (1f + swell - .1f * pulse(progress, .3f)))
        val ink = art.jade.copy(alpha = .55f + .45f * join.coerceIn(0f, 1f))
        val gap = 5f * (1f - join)
        translate(center.x - 24f * u, center.y - 26.5f * u) {
            scale(u, u, pivot = Offset.Zero) {
                rotate(180f * SoftBack.transform(progress), Offset(24f, 26.5f)) {
                    translate(-gap, -gap) { drawPath(Trim.linkTop, ink, style = Trim.linkPen) }
                    translate(gap, gap) { drawPath(Trim.linkBottom, ink, style = Trim.linkPen) }
                }
            }
        }
    }
}

@Composable
private fun SoftPopPunctuation(key: KeySpec, textScale: Float, ink: Color, language: SoftPopTransition<Boolean>?) {
    Canvas(Modifier.fillMaxSize()) {
        val u = unit(106f) * textScale.coerceAtMost(1.5f)
        val elapsed = if (key.id == ".") (language?.elapsed ?: 418f) - LanguageMarkKeys.size * 16 else 290f
        val text = if (elapsed < 100f && language != null) (if (language.previous) "." else "。") else key.text
        scale(1f, foldScale(elapsed), center) {
            when (text) {
                ",", "，" -> drawLine(ink, center + Offset(1.2f, -4.5f) * u, center + Offset(-1.8f, 5.4f) * u, 7f * u, StrokeCap.Round)
                "。" -> drawCircle(ink, 6.1f * u, style = Stroke(3.8f * u))
                else -> drawCircle(ink, 4.6f * u)
            }
        }
    }
}

@Composable
private fun SoftPopPage(text: String, textScale: Float, ink: Color, page: SoftPopTransition<String>?) {
    val oldText = if (page == null) text else if (page.previous == "letters") "123" else "ABC"
    RollingLabel(text, oldText, ToggleSlot, textScale, NumberToggleFont, FontWeight.Medium, ink) { page?.elapsed ?: 340f }
}

@Composable
private fun RollingLabel(text: String, previous: String, slot: LabelSlot, textScale: Float, font: FontFamily, weight: FontWeight,
                         ink: Color, elapsed: () -> Float) {
    if (previous != text) {
        FaceLabel(previous, slot, textScale, font, weight, ink) {
            val exit = SoftIn.transform(phase(elapsed(), 0, 110))
            LabelPose(y = -11.dp.toPx() * exit, alpha = 1f - exit)
        }
    }
    FaceLabel(text, slot, textScale, font, weight, ink) {
        if (previous == text) RestLabel else {
            val enter = phase(elapsed(), 110, 200)
            LabelPose(y = 11.dp.toPx() * (1f - SoftBack.transform(enter)), alpha = enter)
        }
    }
}

@Composable
private fun SoftPopLanguage(text: String, textScale: Float, ink: Color, otherInk: Color, language: SoftPopTransition<Boolean>?) {
    if ('/' !in text) {
        val previous = if (language == null) text else if (language.previous) "英" else "中"
        RollingLabel(text, previous, ModeSlot, textScale, FontFamily.SansSerif, FontWeight.SemiBold, ink) { language?.elapsed ?: 418f }
        return
    }
    FaceLabel(text.substringBefore('/'), ActiveModeSlot, textScale, FontFamily.SansSerif, FontWeight.SemiBold, ink) {
        val t = SoftStandard.transform(phase(language?.elapsed ?: 418f, 0, 200))
        LabelPose(x = .42f * size.width * (1f - t), y = .05f * size.height * (1f - t), scale = .73f + .27f * t,
            color = lerp(otherInk, ink, t))
    }
    FaceLabel(text.substringAfter('/'), OtherModeSlot, textScale, FontFamily.SansSerif, FontWeight.SemiBold, otherInk) {
        val t = SoftStandard.transform(phase(language?.elapsed ?: 418f, 0, 200))
        LabelPose(x = -.42f * size.width * (1f - t), y = -.05f * size.height * (1f - t), scale = 1.37f - .37f * t,
            color = lerp(ink, otherInk, t))
    }
    Canvas(Modifier.fillMaxSize()) {
        val u = unit(124f)
        val at = Offset(size.width * .562f, size.height * .397f)
        val turn = SoftStandard.transform(phase(language?.elapsed ?: 418f, 0, 240))
        rotate(180f * turn, at) {
            drawLine(ink, at + Offset(1.1f, -3.8f) * u, at + Offset(-1.1f, 3.8f) * u, 3.9f * u, StrokeCap.Round)
        }
    }
}

// Anchor to the centre of the ink above the baseline, not the font's line box.
// Long actions (Search), narrow screens and large accessibility text are fitted
// against the actual face. Layout is cached; key presses only repaint the fill.
private data class LabelSlot(val faceWidth: Float, val emSize: Float, val x: Float, val y: Float,
                             val align: Float, val room: Float, val maxEmHeight: Float, val opticalMiddle: Float, val tracking: Float = 0f)
private val ShiftSlot = LabelSlot(164f, 45f, .15f, .63f, 0f, .67f, .46f, .32f)
private val CaptionSlot = LabelSlot(164f, 31f, .87f, .235f, 1f, .78f, .35f, .34f)
private val ToggleSlot = LabelSlot(124f, 47.5f, .5f, .5f, .5f, .88f, .56f, .35f, tracking = .085f)
private val ModeSlot = LabelSlot(124f, 44f, .5f, .5f, .5f, .88f, .55f, .36f)
private val ActiveModeSlot = ModeSlot.copy(x = .32f, room = .43f)
private val OtherModeSlot = ModeSlot.copy(emSize = 32f, x = .74f, y = .55f, room = .32f)
private val SymbolSlot = LabelSlot(106f, 46f, .5f, .5f, .5f, .87f, .58f, .34f)

private data class LabelPose(val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f, val alpha: Float = 1f,
                             val color: Color = Color.Unspecified)
private val RestLabel = LabelPose()

@Composable
private fun FaceLabel(text: String, slot: LabelSlot, textScale: Float, family: FontFamily, weight: FontWeight, ink: Color,
                      pose: DrawScope.() -> LabelPose = { RestLabel }) {
    val measurer = rememberTextMeasurer(cacheSize = 2)
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val u = minOf(size.width / slot.faceWidth, size.height / 150f)
        val emPx = minOf(slot.emSize * u * textScale, size.height * slot.maxEmHeight)
        val layout = measurer.measure(text, TextStyle(color = ink, fontFamily = family, fontWeight = weight, fontSize = emPx.toSp(),
            letterSpacing = slot.tracking.em),
            softWrap = false, maxLines = 1)
        val fit = minOf(1f, size.width * slot.room / layout.size.width.coerceAtLeast(1))
        val origin = Offset(-layout.size.width * slot.align, emPx * slot.opticalMiddle - layout.firstBaseline)
        onDrawBehind {
            val (dx, dy, zoom, alpha, color) = pose()
            if (alpha > 0f) translate(size.width * slot.x + dx, size.height * slot.y + dy) {
                scale(fit * zoom, fit * zoom, pivot = Offset.Zero) { drawText(layout, color = color, topLeft = origin, alpha = alpha) }
            }
        }
    })
}
