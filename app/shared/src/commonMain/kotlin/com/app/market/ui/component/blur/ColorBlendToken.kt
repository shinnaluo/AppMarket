package com.app.market.ui.component.blur

import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode

internal object ColorBlendToken {

    val Pured_Regular_Light = listOf(
        BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
        BlendColorEntry(Color(0xB3FFFFFF.toInt()), BlurBlendMode.HardLight),
    )

    val Overlay_Extra_Thin_Dark = listOf(
        BlendColorEntry(Color(0x757A7A7A), BlurBlendMode.Luminosity),
    )

    /** 关于页大图标：深色下提亮、浅色下压暗，都是为了让图标边缘从背景里浮出来。 */
    val Logo_Dark = listOf(
        BlendColorEntry(Color(0xe6a1a1a1.toInt()), BlurBlendMode.ColorDodge),
        BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
        BlendColorEntry(Color(0xff1af500.toInt()), BlurBlendMode.Lab),
    )

    val Logo_Light = listOf(
        BlendColorEntry(Color(0xcc4a4a4a.toInt()), BlurBlendMode.ColorBurn),
        BlendColorEntry(Color(0xff4f4f4f.toInt()), BlurBlendMode.LinearLight),
        BlendColorEntry(Color(0xff1af200.toInt()), BlurBlendMode.Lab),
    )
}
