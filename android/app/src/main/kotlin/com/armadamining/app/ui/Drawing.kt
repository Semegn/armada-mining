package com.armadamining.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

enum class Anchor { Start, Middle, End }

/** Draws with the website's own chart coordinates: 300 units across, whatever the real width is. */
class Pen(private val scope: DrawScope, private val texts: TextMeasurer) {
    private val unit = scope.size.width / 300f

    private fun at(x: Double, y: Double) = Offset((x * unit).toFloat(), (y * unit).toFloat())
    private fun dashes(d: FloatArray?) = d?.let { PathEffect.dashPathEffect(FloatArray(it.size) { i -> it[i] * unit }) }

    fun line(x1: Double, y1: Double, x2: Double, y2: Double, color: Color, dash: FloatArray? = null) =
        scope.drawLine(color, at(x1, y1), at(x2, y2), unit, pathEffect = dashes(dash))

    fun rect(x: Double, y: Double, width: Double, height: Double, fill: Color, stroke: Color? = null, dash: FloatArray? = null) {
        val size = Size((width * unit).toFloat(), (height * unit).toFloat())
        scope.drawRect(fill, at(x, y), size)
        if (stroke != null) scope.drawRect(stroke, at(x, y), size, style = Stroke(0.5f * unit, pathEffect = dashes(dash)))
    }

    fun dot(x: Double, y: Double, radius: Double, color: Color) = scope.drawCircle(color, (radius * unit).toFloat(), at(x, y))

    fun path(points: List<Pair<Double, Double>>, color: Color, width: Double) {
        val path = Path()
        points.forEachIndexed { i, (x, y) -> at(x, y).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
        scope.drawPath(path, color, style = Stroke((width * unit).toFloat()))
    }

    /** `y` is the line the letters stand on. */
    fun text(value: String, x: Double, y: Double, color: Color, anchor: Anchor = Anchor.Start) {
        val size = with(scope) { (9 * unit).toSp() }
        val laid = texts.measure(value, textStyle(10, color).copy(fontSize = size, lineHeight = size * 1.5f), softWrap = false)
        val shift = when (anchor) { Anchor.Start -> 0f; Anchor.Middle -> laid.size.width / 2f; Anchor.End -> laid.size.width.toFloat() }
        scope.drawText(laid, topLeft = at(x, y) - Offset(shift, laid.firstBaseline))
    }
}

@Composable
fun Drawing(height: Int, maxWidth: Int, description: String, draw: Pen.() -> Unit) {
    val texts = rememberTextMeasurer(64)
    Canvas(Modifier.widthIn(max = maxWidth.dp).fillMaxWidth().aspectRatio(300f / height).semantics { contentDescription = description }) { Pen(this, texts).draw() }
}

/** A coloured square and what it stands for. */
@Composable
fun Legend(color: Color, text: String, frame: Modifier = Modifier) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).background(color).then(frame))
    Gap(4)
    Txt(text, size = 10, color = C.stone500)
}
