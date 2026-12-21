package vad.dashing.tbox.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import vad.dashing.tbox.TboxTextSizeScales

/** Compatibility aliases for UI code that still imports the theme package. */
typealias TboxTextSizeScales = vad.dashing.tbox.TboxTextSizeScales
typealias TextSizeRole = vad.dashing.tbox.TextSizeRole

fun TboxTextSizeScales.forWidgetRole(role: TboxWidgetTextRole): Float = when (role) {
    TboxWidgetTextRole.TITLE -> widgetTitle
    TboxWidgetTextRole.VALUE -> widgetValue
    TboxWidgetTextRole.UNIT -> widgetUnit
}

val LocalTboxTextSizeScales = staticCompositionLocalOf { TboxTextSizeScales.Default }
