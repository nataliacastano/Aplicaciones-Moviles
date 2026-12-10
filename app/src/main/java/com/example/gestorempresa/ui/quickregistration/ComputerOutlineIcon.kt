package com.example.gestorempresa.ui.quickregistration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun ComputerOutlineIcon(modifier: Modifier = Modifier, tint: Color, description: String? = null) {
    Canvas(modifier.size(24.dp).then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })) {
        val stroke = 1.8.dp.toPx()
        drawRoundRect(tint, topLeft = Offset(size.width * .12f, size.height * .16f),
            size = androidx.compose.ui.geometry.Size(size.width * .76f, size.height * .56f),
            cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke))
        drawLine(tint, Offset(size.width * .5f, size.height * .72f), Offset(size.width * .5f, size.height * .86f), stroke)
        drawLine(tint, Offset(size.width * .32f, size.height * .88f), Offset(size.width * .68f, size.height * .88f), stroke)
    }
}
