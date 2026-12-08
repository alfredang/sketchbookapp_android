package com.sketchbook.app.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Original eraser glyph (Material Icons has none): a tilted block with a
 * band across its tip, drawn on the standard 24 x 24 grid.
 */
val EraserIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "SketchbookEraser",
        defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        // Body outline
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(15.2f, 3.6f)
            lineTo(20.4f, 8.8f)
            lineTo(11.2f, 18f)
            lineTo(6.6f, 18f)
            lineTo(3.6f, 15f)
            lineTo(15.2f, 3.6f)
            close()
        }
        // Filled tip band
        path(fill = SolidColor(Color.Black)) {
            moveTo(9.6f, 9.2f)
            lineTo(14.8f, 14.4f)
            lineTo(11.2f, 18f)
            lineTo(6.6f, 18f)
            lineTo(3.6f, 15f)
            close()
        }
        // Floor line
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(12.5f, 20.4f)
            lineTo(20.4f, 20.4f)
        }
    }.build()
}
