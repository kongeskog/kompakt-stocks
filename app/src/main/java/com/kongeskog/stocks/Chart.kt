package com.kongeskog.stocks

import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.text.TextMMD

/**
 * Anti-aliased edges are grey pixels, which e-ink renders slowly and leaves ghosts of. Off draws
 * every line in pure black, at the cost of visible steps on shallow slopes.
 */
private const val SMOOTH = false

private const val LINE_PX = 3f
private const val THIN_PX = 2f
private val Inset = 16.dp
private val Band = 20.dp
private val Axis = 24.dp

private fun stroke(width: Float) = Paint().apply {
    color = android.graphics.Color.BLACK
    style = Paint.Style.STROKE
    strokeWidth = width
    strokeJoin = Paint.Join.ROUND
    strokeCap = Paint.Cap.ROUND
    isAntiAlias = SMOOTH
}

private fun fill(color: Int) = Paint().apply {
    this.color = color
    style = Paint.Style.FILL
    isAntiAlias = SMOOTH
}

/**
 * The price line with its high and low marked, a dotted baseline and time labels. While a finger
 * is on the chart a cursor follows it; lifting returns to the current price. The cursor is drawn in its own layer so moving it leaves the line alone.
 */
@Composable
fun Chart(model: ChartModel?, cursor: Int?, onCursor: (Int?) -> Unit, modifier: Modifier = Modifier) {
    if (model == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            TextMMD(stringResource(R.string.no_chart_data), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    val line = remember { stroke(LINE_PX) }
    val thin = remember { stroke(THIN_PX) }
    val dotted = remember { stroke(THIN_PX).apply { pathEffect = DashPathEffect(floatArrayOf(2f, 6f), 0f); strokeCap = Paint.Cap.BUTT } }
    val black = remember { fill(android.graphics.Color.BLACK) }
    val white = remember { fill(android.graphics.Color.WHITE) }

    Box(
        modifier.pointerInput(model) {
            val left = Inset.toPx()
            // The cursor is there only while a finger is down, and follows it. It only moves when
            // the finger reaches a new point, so each redraw shows a different price.
            awaitEachGesture {
                var shown = -1
                fun follow(x: Float) {
                    val i = model.nearest((x - left) / (size.width - 2 * left))
                    if (i != shown) {
                        shown = i
                        onCursor(i)
                    }
                }
                val down = awaitFirstDown()
                try {
                    follow(down.position.x)
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        follow(change.position.x)
                        change.consume()
                    }
                } finally {
                    onCursor(null) // lifting the finger returns to the current price
                }
            }
        }
    ) {
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val left = Inset.toPx()
                val right = size.width - left
                val top = Band.toPx()
                val bottom = size.height - Band.toPx() - Axis.toPx()
                val w = right - left
                val h = bottom - top
                fun px(i: Int) = left + model.x[i] * w
                fun py(p: Double) = top + model.y(p) * h

                val path = Path()
                for (i in model.x.indices) if (i == 0) path.moveTo(px(i), py(model.price[i])) else path.lineTo(px(i), py(model.price[i]))
                val base = py(model.baseline)

                // High above its point and low below, kept inside the plot's width.
                val labels = if (model.price[model.hi] == model.price[model.lo]) emptyList() else listOf(model.hi to true, model.lo to false).map { (i, above) ->
                    val text = measurer.measure(price(model.price[i]), style)
                    val x = (px(i) - text.size.width / 2f).coerceIn(left, right - text.size.width)
                    val y = if (above) py(model.price[i]) - text.size.height - 2.dp.toPx() else py(model.price[i]) + 2.dp.toPx()
                    text to Offset(x, y)
                }
                var edge = Float.NEGATIVE_INFINITY
                val ticks = model.ticks.mapNotNull { t ->
                    val text = measurer.measure(t.text, style)
                    val x = (left + t.x * w - text.size.width / 2f).coerceIn(left, right - text.size.width)
                    if (x < edge + 8.dp.toPx()) return@mapNotNull null // would run into the previous label
                    edge = x + text.size.width
                    text to Offset(x, size.height - Axis.toPx() + (Axis.toPx() - text.size.height) / 2)
                }

                onDrawBehind {
                    val c = drawContext.canvas.nativeCanvas
                    c.drawLine(left, base, right, base, dotted)
                    if (model.last > 0) c.drawPath(path, line)
                    c.drawCircle(px(model.last), py(model.price[model.last]), 3.dp.toPx(), black)
                    // White behind the high and low, so the dotted baseline never runs through the digits.
                    labels.forEach { (text, at) ->
                        c.drawRect(at.x - 2.dp.toPx(), at.y, at.x + text.size.width + 2.dp.toPx(), at.y + text.size.height, white)
                        drawText(text, topLeft = at)
                    }
                    ticks.forEach { (text, at) -> drawText(text, topLeft = at) }
                }
            }
        )
        if (cursor != null && cursor in model.x.indices) Canvas(Modifier.fillMaxSize()) {
            val left = Inset.toPx()
            val top = Band.toPx()
            val bottom = size.height - Band.toPx() - Axis.toPx()
            val x = left + model.x[cursor] * (size.width - 2 * left)
            val y = top + model.y(model.price[cursor]) * (bottom - top)
            val c = drawContext.canvas.nativeCanvas
            c.drawLine(x, top, x, bottom, thin)
            c.drawCircle(x, y, 5.dp.toPx(), white)
            c.drawCircle(x, y, 5.dp.toPx(), thin)
        }
    }
}

/** A month of closes as a bare line, for the watchlist. */
@Composable
fun Sparkline(closes: FloatArray?, modifier: Modifier = Modifier) {
    val paint = remember { stroke(THIN_PX) }
    Spacer(
        modifier.drawWithCache {
            val path = Path()
            if (closes != null && closes.size > 1) {
                val min = closes.min()
                val span = (closes.max() - min).takeIf { it > 0f } ?: 1f
                val pad = THIN_PX
                closes.forEachIndexed { i, v ->
                    val x = pad + i / (closes.size - 1f) * (size.width - 2 * pad)
                    val y = pad + (1 - (v - min) / span) * (size.height - 2 * pad)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
            }
            onDrawBehind { drawContext.canvas.nativeCanvas.drawPath(path, paint) }
        }
    )
}
