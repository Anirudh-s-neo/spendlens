package com.spendlens.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * SpendLens is dark-only by design, not by omission.
 *
 * The chart palette was validated against the [Surface] value below for lightness
 * band, chroma floor, adjacent colour-blind separation and contrast. A light mode
 * would need its own selected steps re-validated against a light surface rather
 * than an automatic inversion, so it is a deliberate follow-up rather than a
 * half-done flip.
 */
object Ink {
    val Plane = Color(0xFF0B0D10)
    val Surface = Color(0xFF15191E)
    val SurfaceRaised = Color(0xFF1C2127)
    val SurfaceSunken = Color(0xFF101418)
    val Hairline = Color(0xFF252B32)
    val HairlineStrong = Color(0xFF333B44)

    val Primary = Color(0xFFF2F5F7)
    val Secondary = Color(0xFFA8B2BC)
    val Muted = Color(0xFF6B7681)
    val Faint = Color(0xFF4A535C)

    /** Signature accent - used for the primary action and single-series bars. */
    val Accent = Color(0xFFBEF264)
    val AccentDim = Color(0xFF8FBF3F)
    val AccentWash = Color(0x1FBEF264)
    val OnAccent = Color(0xFF14230A)

    val Income = Color(0xFF4ADE80)
    val Spend = Color(0xFFF2F5F7)

    val Good = Color(0xFF0CA30C)
    val Warning = Color(0xFFFAB219)
    val Serious = Color(0xFFEC835A)
    val Critical = Color(0xFFD03B3B)
}

/**
 * The five hues the stacked monthly trend is allowed to use, in order.
 *
 * Five, not twelve: at achievable chroma only about eight hues can stay
 * distinguishable for colour-blind readers, and a stack packs them edge to edge
 * where that matters most. Everything outside the top five folds into [StackOther].
 */
val StackPalette = listOf(
    Color(0xFF3987E5),
    Color(0xFFD95926),
    Color(0xFF199E70),
    Color(0xFFC98500),
    Color(0xFFD55181),
)

val StackOther = Color(0xFF7A8694)
