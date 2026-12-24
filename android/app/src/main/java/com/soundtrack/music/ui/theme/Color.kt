package com.soundtrack.music.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// "Morning Mint" fresh palette (light theme). Token names are kept from the earlier warm
// palette so call sites stay unchanged: Gold* = mint/teal accent family, Cream = primary ink.
val Bg = Color(0xFFF2F9F6)            // mist background
val BgWarm = Color(0xFFE1F3EB)        // soft mint wash at the top of pages
val Panel = Color(0xFFFFFFFF)         // cards, search field, sheets
val PanelElevated = Color(0xFFFFFFFF) // raised cards (separated by border + shadow)
val PanelHighest = Color(0xFFE4F2EC)  // tinted wells: selected tab, switch tracks, icon chips
val Cream = Color(0xFF16332C)         // primary text: deep pine ink
val Muted = Color(0xFF5C766F)         // secondary text
val Faint = Color(0xFF8CA39B)         // tertiary text / hints
val Gold = Color(0xFF10A882)          // primary accent: fresh mint
val GoldLight = Color(0xFF0A8068)     // accent used as text/icon: deeper emerald
val GoldDeep = Color(0xFF0D9A93)      // gradient end: teal
val Coral = Color(0xFFE86F55)         // warm coral secondary accent
val Sky = Color(0xFF3A8FE0)           // sky blue accent
val Honey = Color(0xFFC4881C)         // warm honey accent (QQ source)
val Outline = Color(0xFFE2EFE9)       // hairline
val OutlineSoft = Color(0xFFC7DDD4)   // stronger hairline
val OnGold = Color(0xFFFFFFFF)        // text/icons on accent fills
val ErrorWarm = Color(0xFFD9533C)

val GoldGradient = Brush.linearGradient(colors = listOf(GoldLight, Color(0xFF12A987), GoldDeep))
val GoldGradientHorizontal = Brush.horizontalGradient(colors = listOf(Gold, GoldDeep))
val CoverGradient = Brush.linearGradient(colors = listOf(Color(0xFFD9EFE6), Color(0xFFBEE3D7)))
