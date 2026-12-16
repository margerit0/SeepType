// SPDX-License-Identifier: GPL-3.0-or-later
package org.studyime.android.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.studyime.android.R
import org.studyime.android.settings.KeyboardSkin

@OptIn(ExperimentalTextApi::class)
internal val AppQuicksandFont = FontFamily(
    Font(R.font.quicksand_variable, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.quicksand_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.quicksand_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.quicksand_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

@OptIn(ExperimentalTextApi::class)
internal val AppFredokaFont = FontFamily(
    Font(R.font.fredoka_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.fredoka_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.fredoka_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

@Immutable
internal data class AppColors(
    val dark: Boolean,
    val softPop: Boolean,
    val bg: Color,
    val bgAmbient1: Color,
    val bgAmbient2: Color,
    val surface: Color,
    val surfaceSoft: Color,
    val surfaceTint: Color,
    val ink: Color,
    val inkStrong: Color,
    val subtle: Color,
    val muted: Color,
    val line: Color,
    val lineSoft: Color,
    val mint: Color,
    val mintDeep: Color,
    val mintDetail: Color,
    val mintTint: Color,
    val mintTintSoft: Color,
    val mintGlow: Color,
    val actionGradStart: Color,
    val actionGradMid: Color,
    val actionGradEnd: Color,
    val actionInk: Color,
    val actionShadow: Color,
    val violetSolid: Color,
    val violetTint: Color,
    val lemonTint: Color,
    val lemonInk: Color,
    val goldBar: Color,
    val coral: Color,
    val coralTint: Color,
    val lilac: Color,
    val lilacTint: Color,
    val iris: Color,
    val blueAccent: Color,
    val shadowColor: Color,
    val logoSurfaceTop: Color,
    val logoSurfaceBottom: Color,
    val heroDecorAlpha: Float,
    val ctaArtAlpha: Float,
    val latinFont: FontFamily,
    val numFont: FontFamily,
)

private val SoftPopAppLight = AppColors(
    dark = false,
    softPop = true,
    bg = Color(0xFFEFEFF5),
    bgAmbient1 = Color(0x1622C6A1),
    bgAmbient2 = Color(0x137C7AF2),
    surface = Color(0xFFFFFFFF),
    surfaceSoft = Color(0xFFF7F7FB),
    surfaceTint = Color(0xFFD9F1E9),
    ink = Color(0xFF3B3D4A),
    inkStrong = Color(0xFF272936),
    subtle = Color(0xFF6D7080),
    muted = Color(0xFF9698A6),
    line = Color(0x247C7EA0),
    lineSoft = Color(0x167C7EA0),
    mint = Color(0xFF22C6A1),
    mintDeep = Color(0xFF177B63),
    mintDetail = Color(0xFF0DAF8F),
    mintTint = Color(0xFFDDF4EC),
    mintTintSoft = Color(0xFFEAF8F3),
    mintGlow = Color(0x3822C6A1),
    actionGradStart = Color(0xFF6E6CEB),
    actionGradMid = Color(0xFF5B59C8),
    actionGradEnd = Color(0xFF42409A),
    actionInk = Color(0xFFFFFFFF),
    actionShadow = Color(0x9442409A),
    violetSolid = Color(0xFF605FC9),
    violetTint = Color(0xFFEEEDFD),
    lemonTint = Color(0xFFFFF6D6),
    lemonInk = Color(0xFF8C6A10),
    goldBar = Color(0xFFF6DA72),
    coral = Color(0xFFED686F),
    coralTint = Color(0xFFFDECEF),
    lilac = Color(0xFF9B83BE),
    lilacTint = Color(0xFFF2EEFA),
    iris = Color(0xFF6E6BD6),
    blueAccent = Color(0xFF506598),
    shadowColor = Color(0x18444272),
    logoSurfaceTop = Color(0xFFFFFFFF),
    logoSurfaceBottom = Color(0xFFF4F5FA),
    heroDecorAlpha = 0.95f,
    ctaArtAlpha = 1f,
    latinFont = AppQuicksandFont,
    numFont = AppFredokaFont,
)

private val SoftPopAppDark = AppColors(
    dark = true,
    softPop = true,
    bg = Color(0xFF1E202A),
    bgAmbient1 = Color(0x1F26B292),
    bgAmbient2 = Color(0x1C7E7AE0),
    surface = Color(0xFF2B2E3C),
    surfaceSoft = Color(0xFF242734),
    surfaceTint = Color(0xFF26423A),
    ink = Color(0xFFE9ECF4),
    inkStrong = Color(0xFFF7F8FC),
    subtle = Color(0xFFAEB2C4),
    muted = Color(0xFF7F8499),
    line = Color(0x13FFFFFF),
    lineSoft = Color(0x0DFFFFFF),
    mint = Color(0xFF27B092),
    mintDeep = Color(0xFF8EE4C9),
    mintDetail = Color(0xFF14826B),
    mintTint = Color(0xFF244038),
    mintTintSoft = Color(0xFF203731),
    mintGlow = Color(0x298EE4C9),
    actionGradStart = Color(0xFF837EE0),
    actionGradMid = Color(0xFF6561B8),
    actionGradEnd = Color(0xFF47438B),
    actionInk = Color(0xFFF8F7FF),
    actionShadow = Color(0xB8070814),
    violetSolid = Color(0xFF837DD6),
    violetTint = Color(0xFF33314D),
    lemonTint = Color(0xFF3C3623),
    lemonInk = Color(0xFFDFC879),
    goldBar = Color(0xFFEDCF75),
    coral = Color(0xFFF497A1),
    coralTint = Color(0xFF432C34),
    lilac = Color(0xFFCBB4E8),
    lilacTint = Color(0xFF37314A),
    iris = Color(0xFFB9ACF7),
    blueAccent = Color(0xFFA8BFF7),
    shadowColor = Color(0x61080910),
    logoSurfaceTop = Color(0xFF353849),
    logoSurfaceBottom = Color(0xFF292C3A),
    heroDecorAlpha = 0.95f,
    ctaArtAlpha = 1f,
    latinFont = AppQuicksandFont,
    numFont = AppFredokaFont,
)

private val DefaultAppLight = AppColors(
    dark = false,
    softPop = false,
    bg = Color(0xFFEDF3EE),
    bgAmbient1 = Color(0x122D6B53),
    bgAmbient2 = Color(0x0D5B9176),
    surface = Color(0xFFFFFFFF),
    surfaceSoft = Color(0xFFF5F9F6),
    surfaceTint = Color(0xFFD5E8DC),
    ink = Color(0xFF24352E),
    inkStrong = Color(0xFF17251F),
    subtle = Color(0xFF51665A),
    muted = Color(0xFF7B8F83),
    line = Color(0x1F2D6B53),
    lineSoft = Color(0x132D6B53),
    mint = Color(0xFF2D6B53),
    mintDeep = Color(0xFF245B45),
    mintDetail = Color(0xFF1F4E3C),
    mintTint = Color(0xFFD8EADF),
    mintTintSoft = Color(0xFFE8F3EC),
    mintGlow = Color(0x292D6B53),
    actionGradStart = Color(0xFF327C60),
    actionGradMid = Color(0xFF27644C),
    actionGradEnd = Color(0xFF1E503C),
    actionInk = Color(0xFFFFFFFF),
    actionShadow = Color(0x801E503C),
    violetSolid = Color(0xFF2D6B53),
    violetTint = Color(0xFFDCECE2),
    lemonTint = Color(0xFFF4F1DF),
    lemonInk = Color(0xFF6D5E26),
    goldBar = Color(0xFFA7C4B1),
    coral = Color(0xFFC95B63),
    coralTint = Color(0xFFF9E8EA),
    lilac = Color(0xFF5B7B6B),
    lilacTint = Color(0xFFE4EFE8),
    iris = Color(0xFF35755C),
    blueAccent = Color(0xFF3F6857),
    shadowColor = Color(0x141E503C),
    logoSurfaceTop = Color(0xFFFFFFFF),
    logoSurfaceBottom = Color(0xFFF3F8F5),
    heroDecorAlpha = 0.34f,
    ctaArtAlpha = 0.32f,
    latinFont = FontFamily.SansSerif,
    numFont = FontFamily.SansSerif,
)

private val DefaultAppDark = AppColors(
    dark = true,
    softPop = false,
    bg = Color(0xFF16201C),
    bgAmbient1 = Color(0x1689C29F),
    bgAmbient2 = Color(0x0F4E8B6E),
    surface = Color(0xFF212E27),
    surfaceSoft = Color(0xFF1B2721),
    surfaceTint = Color(0xFF2D4437),
    ink = Color(0xFFE4EEE8),
    inkStrong = Color(0xFFF2F8F4),
    subtle = Color(0xFFACBCB1),
    muted = Color(0xFF7C8F83),
    line = Color(0x1ABAE0C8),
    lineSoft = Color(0x0FBAE0C8),
    mint = Color(0xFF7FBD98),
    mintDeep = Color(0xFFB0DAC0),
    mintDetail = Color(0xFF64A07D),
    mintTint = Color(0xFF2B4235),
    mintTintSoft = Color(0xFF24382D),
    mintGlow = Color(0x24ACD5BB),
    actionGradStart = Color(0xFF4E8E70),
    actionGradMid = Color(0xFF3A6F56),
    actionGradEnd = Color(0xFF2C5642),
    actionInk = Color(0xFFF2FBF5),
    actionShadow = Color(0x99000000),
    violetSolid = Color(0xFF89C29F),
    violetTint = Color(0xFF293F33),
    lemonTint = Color(0xFF363425),
    lemonInk = Color(0xFFDEC985),
    goldBar = Color(0xFF6E8F7B),
    coral = Color(0xFFE89098),
    coralTint = Color(0xFF3E2A2D),
    lilac = Color(0xFF9DC2AC),
    lilacTint = Color(0xFF283A30),
    iris = Color(0xFF95C8AA),
    blueAccent = Color(0xFF9EC8B0),
    shadowColor = Color(0x5C000000),
    logoSurfaceTop = Color(0xFF2A3B32),
    logoSurfaceBottom = Color(0xFF1F2D26),
    heroDecorAlpha = 0.34f,
    ctaArtAlpha = 0.32f,
    latinFont = FontFamily.SansSerif,
    numFont = FontFamily.SansSerif,
)

internal val LocalAppColors = staticCompositionLocalOf { SoftPopAppLight }
internal val LocalAppReduceMotion = staticCompositionLocalOf { false }

@Composable
internal fun SeepAppTheme(
    themeMode: String,
    skin: KeyboardSkin,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = when (skin) {
        KeyboardSkin.SOFT_POP -> if (dark) SoftPopAppDark else SoftPopAppLight
        KeyboardSkin.DEFAULT -> if (dark) DefaultAppDark else DefaultAppLight
    }
    val materialScheme = if (dark) {
        darkColorScheme(
            primary = colors.mint,
            onPrimary = colors.actionInk,
            primaryContainer = colors.mintTint,
            onPrimaryContainer = colors.mintDeep,
            secondary = colors.violetSolid,
            onSecondary = colors.actionInk,
            secondaryContainer = colors.violetTint,
            onSecondaryContainer = colors.iris,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surfaceSoft,
            onSurfaceVariant = colors.subtle,
            outline = colors.line,
            outlineVariant = colors.lineSoft,
            error = colors.coral,
        )
    } else {
        lightColorScheme(
            primary = colors.mint,
            onPrimary = colors.actionInk,
            primaryContainer = colors.mintTint,
            onPrimaryContainer = colors.mintDeep,
            secondary = colors.violetSolid,
            onSecondary = colors.actionInk,
            secondaryContainer = colors.violetTint,
            onSecondaryContainer = colors.iris,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.surface,
            onSurface = colors.ink,
            surfaceVariant = colors.surfaceSoft,
            onSurfaceVariant = colors.subtle,
            outline = colors.line,
            outlineVariant = colors.lineSoft,
            error = colors.coral,
        )
    }
    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalAppReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = materialScheme, content = content)
    }
}
