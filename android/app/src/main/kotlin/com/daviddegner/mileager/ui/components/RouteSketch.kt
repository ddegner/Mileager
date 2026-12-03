package com.daviddegner.mileager.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.daviddegner.mileager.core.model.Coordinate
import kotlin.math.cos
import kotlin.math.max

/**
 * Draws the route as a line, without map tiles: no map provider sees the trip and
 * no API key is needed. Longitude is scaled by cos(latitude) to keep the shape true.
 */
@Composable
fun RouteSketch(route: List<Coordinate>, contentDescription: String, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.primary
    val startColor = MaterialTheme.colorScheme.tertiary
    val endColor = MaterialTheme.colorScheme.error
    Canvas(modifier.semantics { this.contentDescription = contentDescription }) {
        if (route.isEmpty()) return@Canvas
        val midLat = Math.toRadians(route.sumOf { it.latitude } / route.size)
        val xs = route.map { it.longitude * cos(midLat) }
        val ys = route.map { it.latitude }
        val minX = xs.min()
        val minY = ys.min()
        val span = max(xs.max() - minX, ys.max() - minY).takeIf { it > 0 } ?: 1e-6
        val pad = 16.dp.toPx()
        val scale = (minOf(size.width, size.height) - pad * 2) / span
        val offsetX = (size.width - (xs.max() - minX) * scale) / 2
        val offsetY = (size.height - (ys.max() - minY) * scale) / 2
        val points = route.indices.map { i ->
            Offset((offsetX + (xs[i] - minX) * scale).toFloat(), (size.height - offsetY - (ys[i] - minY) * scale).toFloat())
        }
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, lineColor, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(startColor, radius = 6.dp.toPx(), center = points.first())
        drawCircle(endColor, radius = 6.dp.toPx(), center = points.last())
    }
}
