package com.armadamining.app.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun Modifier.drawBehindLine(color: Color, width: Dp, top: Boolean): Modifier = drawBehind {
    val w = width.toPx()
    drawRect(color, Offset(0f, if (top) 0f else size.height - w), Size(size.width, w))
}

/** Lines at the left and right, and optionally the top and bottom: one piece of a framed list. */
internal fun Modifier.frame(color: Color, top: Boolean = false, bottom: Boolean = false): Modifier = drawWithContent {
    drawContent()
    val w = 1.dp.toPx()
    drawRect(color, Offset.Zero, Size(w, size.height))
    drawRect(color, Offset(size.width - w, 0f), Size(w, size.height))
    if (top) drawRect(color, Offset.Zero, Size(size.width, w))
    if (bottom) drawRect(color, Offset(0f, size.height - w), Size(size.width, w))
}
