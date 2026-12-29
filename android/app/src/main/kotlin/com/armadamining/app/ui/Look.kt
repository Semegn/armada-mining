package com.armadamining.app.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.scale
import com.armadamining.app.R
import java.util.Locale
import kotlin.math.roundToInt

/** The website's colours (its Tailwind palette). */
object C {
    val paper = Color(0xFFFAF5F0)
    val stone50 = Color(0xFFFAFAF9)
    val stone100 = Color(0xFFF5F5F4)
    val stone200 = Color(0xFFE7E5E4)
    val stone300 = Color(0xFFD6D3D1)
    val stone400 = Color(0xFFA8A29E)
    val stone500 = Color(0xFF78716C)
    val stone600 = Color(0xFF57534E)
    val stone700 = Color(0xFF44403C)
    val stone800 = Color(0xFF292524)
    val stone900 = Color(0xFF1C1917)
    val amber50 = Color(0xFFFFFBEB)
    val amber100 = Color(0xFFFEF3C7)
    val amber200 = Color(0xFFFDE68A)
    val amber400 = Color(0xFFFBBF24)
    val amber500 = Color(0xFFF59E0B)
    val amber600 = Color(0xFFD97706)
    val amber700 = Color(0xFFB45309)
    val amber800 = Color(0xFF92400E)
    val amber900 = Color(0xFF78350F)
    val red50 = Color(0xFFFEF2F2)
    val red200 = Color(0xFFFECACA)
    val red300 = Color(0xFFFCA5A5)
    val red500 = Color(0xFFEF4444)
    val red600 = Color(0xFFDC2626)
    val red700 = Color(0xFFB91C1C)
    val red800 = Color(0xFF991B1B)
    val emerald50 = Color(0xFFECFDF5)
    val emerald200 = Color(0xFFA7F3D0)
    val emerald500 = Color(0xFF10B981)
    val emerald700 = Color(0xFF047857)
    val emerald800 = Color(0xFF065F46)
    val sky50 = Color(0xFFF0F9FF)
    val sky700 = Color(0xFF0369A1)
    val blue700 = Color(0xFF1D4ED8)
    val violet700 = Color(0xFF6D28D9)
}

@OptIn(ExperimentalTextApi::class)
private fun mono(weight: FontWeight) =
    Font(R.font.jetbrains_mono, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

val Mono = FontFamily(mono(FontWeight.Normal), mono(FontWeight.Medium), mono(FontWeight.SemiBold), mono(FontWeight.Bold))

/** Space between letters, in parts of the letter size. */
const val WIDER = 0.05
const val WIDEST = 0.1

/** The website's line height for each letter size. */
private fun lineFor(size: Int): TextUnit = when (size) {
    12 -> 16.sp
    14 -> 20.sp
    18, 20 -> 28.sp
    else -> (size * 1.5).sp
}

fun textStyle(
    size: Int = 14, color: Color = C.stone900, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0,
    align: TextAlign = TextAlign.Unspecified, line: TextUnit = lineFor(size), underline: Boolean = false,
) = TextStyle(
    color = color, fontSize = size.sp, fontWeight = weight, fontFamily = Mono, letterSpacing = tracking.em,
    lineHeight = line, textAlign = align, textDirection = TextDirection.Ltr,
    textDecoration = if (underline) TextDecoration.Underline else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

fun caps(text: String): String = text.uppercase(Locale.ROOT)

@Composable
fun Txt(
    text: String, modifier: Modifier = Modifier, size: Int = 14, color: Color = C.stone900, weight: FontWeight = FontWeight.Normal,
    tracking: Double = 0.0, align: TextAlign = TextAlign.Unspecified, line: TextUnit = lineFor(size), underline: Boolean = false,
    softWrap: Boolean = true,
) = BasicText(text, modifier, textStyle(size, color, weight, tracking, align, line, underline), softWrap = softWrap)

@Composable
fun Txt(text: AnnotatedString, modifier: Modifier = Modifier, size: Int = 14, color: Color = C.stone900, weight: FontWeight = FontWeight.Normal, line: TextUnit = lineFor(size)) =
    BasicText(text, modifier, textStyle(size, color, weight, line = line))

/** Small capitals with wide spacing: field labels and section titles. */
@Composable
fun Caps(
    text: String, modifier: Modifier = Modifier, color: Color = C.stone500, size: Int = 10, tracking: Double = WIDEST,
    weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Unspecified, line: TextUnit = lineFor(size),
) = Txt(caps(text), modifier, size, color, weight, tracking, align, line)

/** Where the contents don't fit side by side (a narrow phone, large text, a very long figure), all of it is shown smaller; no word or number is broken or cut. */
fun Modifier.shrinkToFit() = layout { content, limits ->
    val needed = maxOf(content.minIntrinsicWidth(Constraints.Infinity), limits.maxWidth)
    val scale = limits.maxWidth.toFloat() / needed
    val row = content.measure(limits.copy(minWidth = needed, maxWidth = needed))
    layout(limits.maxWidth, (row.height * scale).roundToInt()) {
        if (scale == 1f) row.place(0, 0)
        else row.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

@Composable
fun Logo(size: Int, description: String? = null) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.dp.roundToPx() }
    val picture = remember(px) { shields.getOrPut(px) { shield(context.resources, px).asImageBitmap() } }
    Image(picture, description, Modifier.size(size.dp))
}

private val shields = HashMap<Int, ImageBitmap>()

/** The file is much larger than it is shown. Halving it step by step keeps its edges smooth. */
private fun shield(resources: Resources, px: Int): Bitmap {
    var picture = BitmapFactory.decodeResource(resources, R.drawable.logo_shield)
    while (picture.width >= px * 2) picture = picture.scale(picture.width / 2, picture.height / 2)
    return if (picture.width > px) picture.scale(px, px) else picture
}

/** Whether the window is as wide as the website's "sm" (640) and "lg" (1024) layouts need. */
class Wide(val sm: Boolean, val lg: Boolean)

val LocalWide = compositionLocalOf { Wide(sm = false, lg = false) }
