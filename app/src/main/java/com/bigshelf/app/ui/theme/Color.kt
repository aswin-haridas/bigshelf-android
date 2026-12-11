package com.bigshelf.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Colour tokens (bigshelf/DESIGN.md): true black and neutral greys; white marks selection, switches and progress,
 * and the only hue on screen comes from the photos. Status colours are success / warning / info / danger.
 */
object BsColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF141414)
    val SurfaceHover = Color(0xFF1C1C1C)
    val SurfaceActive = Color(0xFF52525B)
    val Border = Color(0xFF1F1F1F)
    val BorderFocus = Color(0xFF82828D) // >= 3:1 on every surface
    val ControlBorder = Color(0xFF72727D)
    val FocusRing = Color(0xFFD4D4D4)
    val Floating = Color(0xEB1C1C1C)

    val Foreground = Color(0xFFFFFFFF)
    val Muted = Color(0xFFA3A3A3)
    val MutedSoft = Color(0xFFD4D4D4)
    val MutedFaint = Color(0xFF909090)

    val Primary = Color(0xFFF2F2F2)
    val OnPrimary = Color(0xFF000000)
    val PrimaryDeep = Color(0xFF3B0764)

    val Danger = Color(0xFFF87171)
    val DangerBg = Color(0xFF450A0A)
    val DangerBorder = Color(0x80991B1B) // rgb(153 27 27 / 0.5)

    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Info = Color(0xFF60A5FA)
    val Favorite = Color(0xFFF472B6) // pink-400, the favourite / heart accent
}

/** Greys a few older components use directly, tuned to the black palette. New UI should use [BsColors]. */
internal object Neutral {
    val N300 = Color(0xFFD4D4D4)
    val N700 = Color(0xFF2A2A2A)
    val N800 = Color(0xFF1C1C1C)
}
