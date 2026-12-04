package com.whalebeat.tv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Vector glyphs ported one-to-one from the echo-music web player
 * (`web/src/components/Icon.vue`) so the TV client can reproduce the exact
 * silhouette the desktop page draws.
 *
 * Everything inside the canvas works in the source 24x24 viewBox: the shapes are
 * expressed in those units and only the canvas transform scales them, which is
 * what keeps the stroke/corner ratios faithful at any size — a 3.7-unit stroke
 * on a 24-unit box is the same weight as the web version's
 * `--icon-stroke: 3.7`.
 *
 * Two families, exactly like the source:
 *  - filled shapes (play/pause/prev/next) are polygons/rects with quadratic
 *    corner rounding, then *also* stroked in the same colour. The same-colour
 *    stroke is deliberate: it fattens the solid shape, so the stroke weight
 *    affects filled glyphs too. Dropping it makes the arrows look thin and
 *    pointy, which is precisely the "not the same picture" complaint.
 *  - outline shapes (shuffle/repeat/heart/list) are plain strokes with round
 *    caps and joins.
 */
enum class GlyphShape {
    Play,
    Pause,
    Prev,
    Next,
    Shuffle,
    Repeat,
    RepeatOne,
    Heart,
    List,
    Plus,
}

/** Source viewBox edge. All geometry below is in these units. */
private const val VIEW_BOX = 24f

/** echo-music `ui.settings.iconStroke` for the transport row (`.np-controls`). */
const val STROKE_TRANSPORT = 3.7f

/** echo-music's fallback stroke for the round action buttons (`.np-round`). */
const val STROKE_ACTION = 1.9f

/** echo-music `ui.settings.iconRadius`. */
const val CORNER_RADIUS = 1.3f

@Composable
fun Glyph(
    shape: GlyphShape,
    size: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Float = STROKE_TRANSPORT,
    cornerRadius: Float = CORNER_RADIUS,
    fill: Boolean = false,
) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / VIEW_BOX
        if (k <= 0f) return@Canvas
        scale(k, k, pivot = Offset.Zero) {
            drawGlyph(shape, tint, strokeWidth, cornerRadius, fill)
        }
    }
}

private fun DrawScope.drawGlyph(
    shape: GlyphShape,
    tint: Color,
    strokeWidth: Float,
    cornerRadius: Float,
    fill: Boolean,
) {
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val radius = cornerRadius.coerceIn(0f, 3f)

    when (shape) {
        GlyphShape.Play -> drawSolid(PLAY, radius, tint, stroke)
        GlyphShape.Prev -> PREV.forEach { drawSolid(it, radius, tint, stroke) }
        GlyphShape.Next -> NEXT.forEach { drawSolid(it, radius, tint, stroke) }
        GlyphShape.Pause -> {
            // Two separate bars: 3 units of daylight between them, and the
            // rectangle radius is clampable to 1.65 so they stay rounded but
            // never merge into a blob.
            val r = min(radius, 1.65f)
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        Rect(PAUSE_A.x, PAUSE_A.y, PAUSE_A.x + PAUSE_A.z, PAUSE_A.y + PAUSE_A.w),
                        CornerRadius(r),
                    ),
                )
                addRoundRect(
                    RoundRect(
                        Rect(PAUSE_B.x, PAUSE_B.y, PAUSE_B.x + PAUSE_B.z, PAUSE_B.y + PAUSE_B.w),
                        CornerRadius(r),
                    ),
                )
            }
            drawPath(path, tint, style = Fill)
            drawPath(path, tint, style = stroke)
        }

        GlyphShape.Heart -> drawOutline(HEART, tint, stroke, if (fill) tint else null)
        GlyphShape.List -> drawOutline(LIST, tint, stroke, null)
        GlyphShape.Plus -> drawOutline(PLUS, tint, stroke, null)
        GlyphShape.Shuffle -> drawOutline(SHUFFLE, tint, stroke, null)
        GlyphShape.Repeat -> drawOutline(REPEAT, tint, stroke, null)
        GlyphShape.RepeatOne -> drawOutline(REPEAT_ONE, tint, stroke, null)
    }
}

private fun DrawScope.drawSolid(points: List<Offset>, radius: Float, tint: Color, stroke: Stroke) {
    val path = roundPolygon(points, radius)
    drawPath(path, tint, style = Fill)
    // The same-colour stroke is what makes the arrows look fat and soft, the
    // way the web version renders them.
    drawPath(path, tint, style = stroke)
}

private fun DrawScope.drawOutline(
    data: String,
    tint: Color,
    stroke: Stroke,
    fillColor: Color?,
) {
    val path = PathParser().parsePathString(data).toPath()
    if (fillColor != null) drawPath(path, fillColor, style = Fill)
    drawPath(path, tint, style = stroke)
}

/**
 * Port of `roundCorners()` in Icon.vue: every vertex gets a quadratic-bevel
 * whose cut length is limited both by the angle (so sharp tips do not collapse)
 * and by half of each adjacent edge (so short edges survive).
 */
private fun roundPolygon(points: List<Offset>, radius: Float): Path {
    val path = Path()
    val n = points.size
    if (n < 2) return path
    if (radius <= 0.02f) {
        path.moveTo(points[0].x, points[0].y)
        for (i in 1 until n) path.lineTo(points[i].x, points[i].y)
        path.close()
        return path
    }
    for (i in 0 until n) {
        val prev = points[(i - 1 + n) % n]
        val cur = points[i]
        val next = points[(i + 1) % n]

        val v1x = prev.x - cur.x
        val v1y = prev.y - cur.y
        val v2x = next.x - cur.x
        val v2y = next.y - cur.y
        val l1 = max(hypot(v1x, v1y), 1e-4f)
        val l2 = max(hypot(v2x, v2y), 1e-4f)
        val u1x = v1x / l1
        val u1y = v1y / l1
        val u2x = v2x / l2
        val u2y = v2y / l2

        val cos = (u1x * u2x + u1y * u2y).coerceIn(-1f, 1f)
        val theta = acos(cos)
        val cut = min(radius / max(0.05f, tan(theta / 2f)), min(l1 / 2f, l2 / 2f))

        val ax = cur.x + u1x * cut
        val ay = cur.y + u1y * cut
        val bx = cur.x + u2x * cut
        val by = cur.y + u2y * cut

        if (i == 0) path.moveTo(ax, ay) else path.lineTo(ax, ay)
        path.quadraticBezierTo(cur.x, cur.y, bx, by)
    }
    path.close()
    return path
}

// ---------------------------------------------------------------------------
// Geometry, copied from Icon.vue
// ---------------------------------------------------------------------------

private fun pts(vararg xy: Float): List<Offset> =
    List(xy.size / 2) { Offset(xy[it * 2], xy[it * 2 + 1]) }

private val PLAY = pts(9.1f, 5.5f, 19.5f, 12f, 9.1f, 18.5f)

private val PREV = listOf(
    pts(9.7f, 6.1f, 3.1f, 12f, 9.7f, 17.9f),
    pts(20.9f, 6.1f, 14.3f, 12f, 20.9f, 17.9f),
)

private val NEXT = listOf(
    pts(14.3f, 6.1f, 20.9f, 12f, 14.3f, 17.9f),
    pts(3.1f, 6.1f, 9.7f, 12f, 3.1f, 17.9f),
)

/** x, y, width, height of each pause bar. */
private class Bar(val x: Float, val y: Float, val z: Float, val w: Float)

private val PAUSE_A = Bar(6.6f, 4.9f, 3.3f, 14.2f)
private val PAUSE_B = Bar(14.1f, 4.9f, 3.3f, 14.2f)

private const val SHUFFLE = "M16 3h5v5M4 20 21 3M21 16v5h-5M15 15l6 6M4 4l5 5"

private const val REPEAT =
    "M17 2l4 4-4 4M3 11V9a4 4 0 0 1 4-4h14M7 22l-4-4 4-4M21 13v2a4 4 0 0 1-4 4H3"

private const val REPEAT_ONE =
    "M17 2l4 4-4 4M3 11V9a4 4 0 0 1 4-4h14M7 22l-4-4 4-4M21 13v2a4 4 0 0 1-4 4H3M12 10v5"

private const val HEART =
    "M20.8 5.6a5.2 5.2 0 0 0-7.4 0L12 7l-1.4-1.4a5.2 5.2 0 0 0-7.4 7.4L12 21l8.8-8a5.2 5.2 0 0 0 0-7.4Z"

private const val LIST = "M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01"

private const val PLUS = "M12 5v14M5 12h14"
