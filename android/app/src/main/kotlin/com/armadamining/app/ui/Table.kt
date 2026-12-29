package com.armadamining.app.ui

import android.graphics.Paint
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.armadamining.app.R
import kotlin.math.ceil
import kotlin.math.max

/** Measures text without laying it out. In the app's own font every letter has the same width. */
class TextWidths(private val density: Density, private val paint: Paint) {
    private val letter = HashMap<Int, Float>()

    fun of(text: String, size: Int, tracking: Double = 0.0): Float {
        val px = with(density) { size.sp.toPx() }
        paint.textSize = px
        val letters = if (text.all { it.code < 0x250 || it in "—−·→…↗" }) text.length * letter.getOrPut(size) { ceil(paint.measureText("0")) } else paint.measureText(text)
        return letters + text.length * px * tracking.toFloat()
    }

    fun longestWord(text: String, size: Int, tracking: Double = 0.0): Float = text.split(' ').maxOf { of(it, size, tracking) }
}

/** One cell of a table: how narrow it can be, how wide it would like to be, and what it shows. */
class Cell(val min: Float, val max: Float, val content: @Composable () -> Unit)

class Col(val title: String, val right: Boolean = false, val weight: FontWeight = FontWeight.Bold)

/** Makes the kinds of cell the app's tables have. */
class Cells(val widths: TextWidths, private val density: Density) {
    private fun Int.px() = with(density) { this@px.dp.toPx() }

    fun text(value: String, color: Color = C.stone900, weight: FontWeight = FontWeight.Normal, wrap: Boolean = true, right: Boolean = false): Cell {
        val line = value.replace('\n', ' ')
        val full = widths.of(line, 12)
        return Cell(if (wrap) widths.longestWord(line, 12) else full, full) {
            Txt(line, size = 12, color = color, weight = weight, align = if (right) TextAlign.End else TextAlign.Unspecified)
        }
    }

    /** Text in more than one colour or size; `extra` is the small part at the end. */
    fun mixed(value: String, extra: String, shown: AnnotatedString): Cell = Cell(
        max(widths.longestWord(value, 12), widths.longestWord(extra, 10)), widths.of(value, 12) + 4.px() + widths.of(extra, 10),
    ) { Txt(shown, size = 12) }

    fun tag(text: String, bg: Color, fg: Color): Cell {
        val width = widths.of(text, 10, WIDER) + 12.px()
        return Cell(width, width) { Tag(text, bg, fg) }
    }

    fun nothing(): Cell = Cell(0f, 0f) {}

    /** A date, with the Edit button for people who may change the entry. */
    fun date(date: String, edit: String?, onEdit: () -> Unit): Cell {
        val width = widths.of(date, 12) + if (edit == null) 0f else 8.px() + widths.of(edit, 10, WIDEST) + 18.px()
        return Cell(width, width) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(date, size = 12, weight = FontWeight.Medium, softWrap = false)
                if (edit != null) {
                    Gap(8)
                    PushButton(edit, Look.edit, onClick = onEdit)
                }
            }
        }
    }
}

class TableData(
    val columns: List<Col>, val rows: List<List<Cell>>, val empty: String, val padding: Int,
    private val min: FloatArray, private val max: FloatArray, private val density: Density,
) {
    /**
     * Column widths as a browser gives them: everything on one line if it fits, otherwise narrower
     * columns down to their longest word, and after that the table scrolls sideways.
     */
    fun widths(available: Dp): List<Dp> = with(density) {
        val room = available.toPx()
        val least = min.sum()
        val most = max.sum()
        min.indices.map { i ->
            when {
                most <= room -> if (most > 0) max[i] + (room - most) * max[i] / most else room / min.size
                least >= room -> min[i]
                else -> min[i] + (room - least) * (max[i] - min[i]) / (most - least)
            }.toDp()
        }
    }
}

/** Works out a table's cells and column widths; again only when the records or one of the `keys` change. */
@Composable
fun <T> rememberTable(columns: List<Col>, records: List<T>, empty: String, vararg keys: Any?, padding: Int = 12, cells: Cells.(T) -> List<Cell>): TableData {
    val context = LocalContext.current
    val density = LocalDensity.current
    val maker = remember(density) {
        Cells(TextWidths(density, Paint().apply { typeface = ResourcesCompat.getFont(context, R.font.jetbrains_mono) }), density)
    }
    return remember(maker, records, columns.map { it.title }, *keys) {
        val rows = records.map { maker.cells(it) }
        val sides = with(density) { (padding * 2).dp.toPx() }
        val min = FloatArray(columns.size) { i -> sides + 2 + maxOf(maker.widths.longestWord(columns[i].title, 10, WIDER), rows.maxOfOrNull { it[i].min } ?: 0f) }
        val max = FloatArray(columns.size) { i -> sides + 2 + maxOf(maker.widths.of(columns[i].title, 10, WIDER), rows.maxOfOrNull { it[i].max } ?: 0f) }
        TableData(columns, rows, empty, padding, min, max, density)
    }
}

/** A table as part of a page's list, so only the rows on screen are drawn. All its rows scroll sideways together. */
fun LazyListScope.table(data: TableData, width: Dp, scroll: ScrollState, rowColor: (Int) -> Color = { Color.White }) {
    val widths = data.widths(width - 2.dp)
    item(contentType = "table head") {
        TableRow(scroll, Modifier.background(C.stone100).frame(C.stone200, top = true).padding(top = 1.dp)) {
            data.columns.forEachIndexed { i, c ->
                Caps(c.title, Modifier.width(widths[i]).padding(data.padding.dp, 8.dp), C.stone600, tracking = WIDER, weight = c.weight,
                    align = if (c.right) TextAlign.End else TextAlign.Start, line = 16.sp)
            }
        }
    }
    if (data.rows.isEmpty()) item(contentType = "table empty") {
        Box(Modifier.fillMaxWidth().background(Color.White).frame(C.stone200, bottom = true).padding(12.dp, 32.dp), Alignment.Center) {
            Txt(data.empty, size = 12, color = C.stone400, align = TextAlign.Center)
        }
    }
    items(data.rows.size, contentType = { "table row" }) { r ->
        val last = r == data.rows.lastIndex
        TableRow(scroll, Modifier.background(rowColor(r)).topLine(C.stone100).frame(C.stone200, bottom = last).padding(top = 1.dp, bottom = if (last) 1.dp else 0.dp)) {
            data.rows[r].forEachIndexed { i, cell ->
                Box(Modifier.width(widths[i]).padding(data.padding.dp, 8.dp), if (data.columns[i].right) Alignment.CenterEnd else Alignment.CenterStart) { cell.content() }
            }
        }
    }
}

@Composable
internal fun TableRow(scroll: ScrollState, modifier: Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().padding(horizontal = 1.dp).horizontalScroll(scroll, overscrollEffect = null), verticalAlignment = Alignment.CenterVertically, content = content)

// ---- Figures -----------------------------------------------------------------------------------------------

class TileData(val label: String, val value: String, val unit: String, val sub: String? = null, val alert: Boolean = false)

@Composable
fun Section(title: String, content: @Composable () -> Unit) = Column {
    Caps(title, Modifier.padding(horizontal = 4.dp))
    Gap(8)
    content()
}
