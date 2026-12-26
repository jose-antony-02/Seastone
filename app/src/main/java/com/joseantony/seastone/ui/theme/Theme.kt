package com.joseantony.seastone.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.joseantony.seastone.R

/** The colours of the design, named after what they look like. */
object Sea {
    val Stone = Color(0xFFCDD0C8)
    val Light = Color(0xFFE4E6E0)
    val Dark = Color(0xFF1E211D)
    val Lime = Color(0xFFC6F24E)
    val Night = Color(0xFF11130F)
    val DarkStone = Color(0xFF343B30)
    /** A stone lying on a dark screen. */
    val Raised = Color(0xFF2B302A)
    val Quiet = Color(0xFFB9BDB3)
    val Line = Color(0xFF6B7265)
}

val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold)
)

@OptIn(ExperimentalTextApi::class)
val BigShoulders = FontFamily(
    Font(
        R.font.big_shoulders_display, FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900))
    )
)

/** Body text. */
fun body(size: Int = 17, color: Color = Sea.Dark, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = Barlow, fontSize = size.sp, lineHeight = (size * 1.3f).sp,
        fontWeight = weight, color = color
    )

/**
 * A size for headlines and big numbers. These are large already, so they grow
 * with the phone's text size only a little, and long words keep fitting.
 */
@Composable
fun capped(size: Float): TextUnit {
    val scale = LocalDensity.current.fontScale
    return (size * minOf(scale, 1.2f) / scale).sp
}

/** Headlines. The caller upper-cases the text. */
@Composable
fun display(size: Int, color: Color = Sea.Dark, lineHeight: Float = 0.96f): TextStyle {
    val fontSize = capped(size.toFloat())
    return TextStyle(
        fontFamily = BigShoulders, fontWeight = FontWeight.Black, color = color,
        fontSize = fontSize, lineHeight = fontSize * lineHeight,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    )
}
