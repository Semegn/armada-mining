package com.armadamining.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** Figures side by side with hairlines between them. */
@Composable
fun Tiles(columns: Int, tiles: List<TileData>) = Column(Modifier.background(C.stone200), verticalArrangement = Arrangement.spacedBy(1.dp)) {
    tiles.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            row.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Tile(tile: TileData, modifier: Modifier) = Column(
    modifier.semantics(mergeDescendants = true) {}.then(
        if (!tile.alert) Modifier.background(Color.White) else Modifier.drawBehind {
            // A red tile covers the hairlines around it.
            val w = 1.dp.toPx()
            drawRect(C.red50.copy(alpha = 0.7f), Offset(-w, -w), Size(size.width + 2 * w, size.height + 2 * w))
            drawRect(C.red200, Offset(-w / 2, -w / 2), Size(size.width + w, size.height + w), style = Stroke(w))
        },
    ).padding(16.dp, 12.dp),
) {
    Caps(tile.label)
    Gap(4)
    Figure(tile)
    if (!tile.sub.isNullOrEmpty()) {
        Gap(2)
        Txt(tile.sub, size = 10, color = if (tile.alert) C.red600 else C.stone500)
    }
}

/** The figure with its unit beside it. */
@Composable
private fun Figure(tile: TileData) = Layout({
    Txt(tile.value, size = 20, color = if (tile.alert) C.red700 else C.stone900, weight = FontWeight.SemiBold, softWrap = false)
    Caps(tile.unit, tracking = WIDER)
}, Modifier.shrinkToFit()) { (value, unit), space ->
    val figure = value.measure(Constraints())
    val start = value.maxIntrinsicWidth(Constraints.Infinity) + 6.dp.roundToPx()
    val name = unit.measure(Constraints(maxWidth = space.offset(horizontal = -start).maxWidth))
    val line = maxOf(figure.baseline(), name.baseline())
    layout(space.constrainWidth(start + name.width), line + maxOf(figure.height - figure.baseline(), name.height - name.baseline())) {
        figure.place(0, line - figure.baseline())
        name.place(start, line - name.baseline())
    }
}

/** While only sizes are being asked for there is no baseline yet; the full height stands in for it. */
private fun Placeable.baseline(): Int = this[FirstBaseline].let { if (it == AlignmentLine.Unspecified) height else it }

/** The coloured line at the top of the dashboards: healthy, caution or critical. */
@Composable
fun StatusBanner(status: String, title: String, detail: String) {
    val (bg, line, fg, dot) = when (status) {
        "healthy" -> listOf(C.emerald50, C.emerald200, C.emerald800, C.emerald500)
        "caution" -> listOf(C.amber50, C.amber200, C.amber800, C.amber500)
        else -> listOf(C.red50, C.red200, C.red800, C.red500)
    }
    Row(
        Modifier.fillMaxWidth().background(bg).drawBehind { drawRect(line, size = Size(4.dp.toPx(), size.height)) }
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Gap(12)
        Column {
            Caps(title, size = 12, color = fg, weight = FontWeight.SemiBold)
            Gap(2)
            Txt(detail, size = 12, color = C.stone600)
        }
    }
}
