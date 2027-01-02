package vad.dashing.tbox.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import vad.dashing.tbox.R
import vad.dashing.tbox.TboxFontFamily

/** Compatibility alias for UI code that still imports the theme package. */
typealias TboxFontFamily = vad.dashing.tbox.TboxFontFamily

fun TboxFontFamily.toComposeFontFamily(): FontFamily = when (this) {
    TboxFontFamily.Default -> FontFamily.Default
    TboxFontFamily.SansSerif -> FontFamily.SansSerif
    TboxFontFamily.Serif -> FontFamily.Serif
    TboxFontFamily.Monospace -> FontFamily.Monospace
    TboxFontFamily.Cabin -> BundledFonts.cabin
    TboxFontFamily.Nunito -> BundledFonts.nunito
    TboxFontFamily.Roboto -> BundledFonts.roboto
}

private object BundledFonts {
    val cabin = bundledFontFamily(
        regular = R.font.cabin_regular,
        medium = R.font.cabin_medium,
        semiBold = R.font.cabin_semibold,
    )
    val nunito = bundledFontFamily(
        regular = R.font.nunito_regular,
        medium = R.font.nunito_medium,
        semiBold = R.font.nunito_semibold,
    )
    val roboto = bundledFontFamily(
        regular = R.font.roboto_regular,
        medium = R.font.roboto_medium,
        semiBold = R.font.roboto_semibold,
    )
}

private fun bundledFontFamily(
    regular: Int,
    medium: Int,
    semiBold: Int,
): FontFamily = FontFamily(
    Font(regular, FontWeight.Normal),
    Font(medium, FontWeight.Medium),
    Font(semiBold, FontWeight.SemiBold),
)

fun resolveFontFamily(fontFamilyId: Int): FontFamily =
    TboxFontFamily.fromId(fontFamilyId).toComposeFontFamily()
