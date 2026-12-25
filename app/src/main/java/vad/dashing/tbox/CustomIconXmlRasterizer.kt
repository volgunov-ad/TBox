package vad.dashing.tbox

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.core.graphics.PathParser
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws a validated [CustomIconXml.Drawable] onto a bitmap of at most [maxEdgePx].
 * Does not inflate framework drawables from XML.
 */
internal object CustomIconXmlRasterizer {
    /** Android shape/layer-list without `<size>` is treated as a 24 dp icon. */
    internal const val DEFAULT_SHAPE_EDGE_DP = 24f

    fun rasterize(drawable: CustomIconXml.Drawable, maxEdgePx: Int): Bitmap? {
        val safeMax = maxEdgePx.coerceAtLeast(1)
        val (width, height) = rasterSize(drawable, safeMax)
        if (width <= 0 || height <= 0 || width > safeMax || height > safeMax) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val dest = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val scale = rasterScale(drawable, dest)
        return try {
            if (!drawDrawable(canvas, drawable, dest, scale)) {
                bitmap.recycle()
                null
            } else {
                bitmap
            }
        } catch (_: Exception) {
            bitmap.recycle()
            null
        }
    }

    internal fun rasterSize(drawable: CustomIconXml.Drawable, maxEdgePx: Int): Pair<Int, Int> {
        val (srcW, srcH) = sourceSize(drawable)
        val maxDim = max(srcW, srcH).coerceAtLeast(1f)
        val scale = if (maxDim > maxEdgePx) maxEdgePx / maxDim else maxEdgePx / maxDim
        val width = (srcW * scale).roundToInt().coerceIn(1, maxEdgePx)
        val height = (srcH * scale).roundToInt().coerceIn(1, maxEdgePx)
        return width to height
    }

    private fun defaultEdge(drawable: CustomIconXml.Drawable): Pair<Float, Float> = when (drawable) {
        is CustomIconXml.Drawable.Vector -> drawable.viewportWidth to drawable.viewportHeight
        is CustomIconXml.Drawable.Shape -> DEFAULT_SHAPE_EDGE_DP to DEFAULT_SHAPE_EDGE_DP
        is CustomIconXml.Drawable.LayerList -> layerListFallbackEdge(drawable)
    }

    private fun sourceSize(drawable: CustomIconXml.Drawable): Pair<Float, Float> {
        val intrinsic = intrinsicSize(drawable)
        val fallback = defaultEdge(drawable)
        // Layer-list width stored by the parser is the first child's size, not
        // LayerDrawable.getIntrinsicWidth. Always size the canvas from the layers.
        val explicitW = if (drawable is CustomIconXml.Drawable.LayerList) {
            null
        } else {
            drawable.widthPx?.takeIf { it > 0f }
        }
        val explicitH = if (drawable is CustomIconXml.Drawable.LayerList) {
            null
        } else {
            drawable.heightPx?.takeIf { it > 0f }
        }
        val srcW = explicitW ?: intrinsic.first?.takeIf { it > 0f } ?: fallback.first
        val srcH = explicitH ?: intrinsic.second?.takeIf { it > 0f } ?: fallback.second
        return srcW to srcH
    }

    /**
     * Intrinsic size in the same units as [CustomIconXml] dimensions.
     * Null means Android would report -1: the child has no size of its own.
     */
    private fun intrinsicSize(drawable: CustomIconXml.Drawable): Pair<Float?, Float?> = when (drawable) {
        is CustomIconXml.Drawable.Vector ->
            (drawable.widthPx?.takeIf { it > 0f } ?: drawable.viewportWidth) to
                (drawable.heightPx?.takeIf { it > 0f } ?: drawable.viewportHeight)
        is CustomIconXml.Drawable.Shape ->
            drawable.widthPx?.takeIf { it > 0f } to drawable.heightPx?.takeIf { it > 0f }
        is CustomIconXml.Drawable.LayerList -> layerListIntrinsic(drawable)
    }

    /** Same rule as `LayerDrawable.getIntrinsicWidth` / `getIntrinsicHeight` on API 28. */
    private fun layerListIntrinsic(list: CustomIconXml.Drawable.LayerList): Pair<Float?, Float?> {
        var width = -1f
        var height = -1f
        for (item in list.items) {
            val child = intrinsicSize(item.drawable)
            val childW = item.widthPx?.takeIf { it > 0f } ?: child.first
            val childH = item.heightPx?.takeIf { it > 0f } ?: child.second
            if (childW != null && childW >= 0f) {
                val w = childW + item.leftPx + item.rightPx
                if (w > width) width = w
            }
            if (childH != null && childH >= 0f) {
                val h = childH + item.topPx + item.bottomPx
                if (h > height) height = h
            }
        }
        return (width.takeIf { it >= 0f }) to (height.takeIf { it >= 0f })
    }

    /**
     * When no layer has an intrinsic size, keep enough canvas for the insets
     * plus a 24 dp child so a previously visible icon is not clipped away.
     */
    private fun layerListFallbackEdge(list: CustomIconXml.Drawable.LayerList): Pair<Float, Float> {
        var width = DEFAULT_SHAPE_EDGE_DP
        var height = DEFAULT_SHAPE_EDGE_DP
        for (item in list.items) {
            width = max(width, item.leftPx + item.rightPx + DEFAULT_SHAPE_EDGE_DP)
            height = max(height, item.topPx + item.bottomPx + DEFAULT_SHAPE_EDGE_DP)
        }
        return width to height
    }

    /** Scale from the drawable's source units to the rasterized bitmap. */
    private fun rasterScale(drawable: CustomIconXml.Drawable, dest: RectF): Float {
        val (srcW, srcH) = sourceSize(drawable)
        val scaleX = dest.width() / srcW.coerceAtLeast(1f)
        val scaleY = dest.height() / srcH.coerceAtLeast(1f)
        return minOf(scaleX, scaleY)
    }

    private fun drawDrawable(
        canvas: Canvas,
        drawable: CustomIconXml.Drawable,
        dest: RectF,
        scale: Float,
    ): Boolean {
        return when (drawable) {
            is CustomIconXml.Drawable.Vector -> drawVector(canvas, drawable, dest)
            is CustomIconXml.Drawable.Shape -> {
                drawShape(canvas, drawable, dest, scale)
                true
            }
            is CustomIconXml.Drawable.LayerList -> {
                for (item in drawable.items) {
                    val inset = RectF(
                        dest.left + item.leftPx * scale,
                        dest.top + item.topPx * scale,
                        dest.right - item.rightPx * scale,
                        dest.bottom - item.bottomPx * scale,
                    )
                    val layerDest = layerItemDest(item, inset, scale)
                    if (layerDest.width() > 0f && layerDest.height() > 0f) {
                        if (!drawDrawable(canvas, item.drawable, layerDest, scale)) return false
                    }
                }
                true
            }
        }
    }

    private fun layerItemDest(
        item: CustomIconXml.LayerItem,
        inset: RectF,
        scale: Float,
    ): RectF {
        val width = item.widthPx?.takeIf { it > 0f }?.times(scale) ?: inset.width()
        val height = item.heightPx?.takeIf { it > 0f }?.times(scale) ?: inset.height()
        return RectF(inset.left, inset.top, inset.left + width, inset.top + height)
    }

    private fun drawVector(canvas: Canvas, vector: CustomIconXml.Drawable.Vector, dest: RectF): Boolean {
        val save = canvas.save()
        canvas.clipRect(dest)
        canvas.translate(dest.left, dest.top)
        canvas.scale(dest.width() / vector.viewportWidth, dest.height() / vector.viewportHeight)
        if (vector.alpha < 1f) {
            canvas.saveLayerAlpha(
                0f,
                0f,
                vector.viewportWidth,
                vector.viewportHeight,
                (vector.alpha * 255f).roundToInt().coerceIn(0, 255),
            )
        }
        val ok = drawVectorNodes(canvas, vector.children)
        canvas.restoreToCount(save)
        return ok
    }

    private fun drawVectorNodes(canvas: Canvas, nodes: List<CustomIconXml.VectorNode>): Boolean {
        val clips = mutableListOf<Path>()
        for (node in nodes) {
            when (node) {
                is CustomIconXml.VectorNode.ClipPath -> {
                    val clip = pathFromData(node.pathData, node.evenOdd) ?: return false
                    clips += clip
                }
                is CustomIconXml.VectorNode.Group -> {
                    val save = canvas.save()
                    for (clip in clips) canvas.clipPath(clip)
                    applyGroup(canvas, node)
                    val ok = drawVectorNodes(canvas, node.children)
                    canvas.restoreToCount(save)
                    if (!ok) return false
                }
                is CustomIconXml.VectorNode.Path -> {
                    val save = canvas.save()
                    for (clip in clips) canvas.clipPath(clip)
                    val ok = drawPath(canvas, node)
                    canvas.restoreToCount(save)
                    if (!ok) return false
                }
            }
        }
        return true
    }

    private fun applyGroup(canvas: Canvas, group: CustomIconXml.VectorNode.Group) {
        val matrix = Matrix()
        matrix.postTranslate(-group.pivotX, -group.pivotY)
        matrix.postScale(group.scaleX, group.scaleY)
        matrix.postRotate(group.rotation)
        matrix.postTranslate(group.translateX + group.pivotX, group.translateY + group.pivotY)
        canvas.concat(matrix)
    }

    private fun drawPath(canvas: Canvas, node: CustomIconXml.VectorNode.Path): Boolean {
        val path = pathFromData(node.pathData, node.evenOdd) ?: return false
        val drawn = trimmedPath(path, node.trimStart, node.trimEnd, node.trimOffset)
        node.fillColor?.let { color ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                this.color = applyAlpha(color, node.fillAlpha)
            }
            canvas.drawPath(drawn, paint)
        }
        if (node.strokeColor != null && node.strokeWidth > 0f) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = applyAlpha(node.strokeColor, node.strokeAlpha)
                strokeWidth = node.strokeWidth
                strokeCap = when (node.strokeLineCap) {
                    CustomIconXml.Cap.Butt -> Paint.Cap.BUTT
                    CustomIconXml.Cap.Round -> Paint.Cap.ROUND
                    CustomIconXml.Cap.Square -> Paint.Cap.SQUARE
                }
                strokeJoin = when (node.strokeLineJoin) {
                    CustomIconXml.Join.Miter -> Paint.Join.MITER
                    CustomIconXml.Join.Round -> Paint.Join.ROUND
                    CustomIconXml.Join.Bevel -> Paint.Join.BEVEL
                }
                strokeMiter = node.strokeMiterLimit
            }
            canvas.drawPath(drawn, paint)
        }
        return true
    }

    private fun drawShape(
        canvas: Canvas,
        shape: CustomIconXml.Drawable.Shape,
        dest: RectF,
        scale: Float,
    ) {
        val strokeWidth = shape.strokeWidthPx * scale
        val strokeInset = strokeWidth / 2f
        val rect = RectF(
            dest.left + strokeInset,
            dest.top + strokeInset,
            dest.right - strokeInset,
            dest.bottom - strokeInset,
        )
        if (rect.width() <= 0f || rect.height() <= 0f) return
        shape.fillColor?.let { color ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                this.color = color
            }
            drawShapeGeometry(canvas, shape, rect, paint, scale)
        }
        if (shape.strokeColor != null && strokeWidth > 0f) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = shape.strokeColor
                this.strokeWidth = strokeWidth
            }
            drawShapeGeometry(canvas, shape, rect, paint, scale)
        }
    }

    private fun drawShapeGeometry(
        canvas: Canvas,
        shape: CustomIconXml.Drawable.Shape,
        rect: RectF,
        paint: Paint,
        scale: Float,
    ) {
        when (shape.kind) {
            CustomIconXml.ShapeKind.Oval -> canvas.drawOval(rect, paint)
            CustomIconXml.ShapeKind.Rectangle -> {
                val radii = shape.cornerRadiiPx
                if (radii != null) {
                    val scaled = FloatArray(radii.size) { radii[it] * scale }
                    val path = Path()
                    path.addRoundRect(rect, scaled, Path.Direction.CW)
                    canvas.drawPath(path, paint)
                } else if (shape.cornerRadiusPx > 0f) {
                    val radius = shape.cornerRadiusPx * scale
                    canvas.drawRoundRect(rect, radius, radius, paint)
                } else {
                    canvas.drawRect(rect, paint)
                }
            }
        }
    }

    private fun pathFromData(pathData: String, evenOdd: Boolean): Path? {
        val path = runCatching { PathParser.createPathFromPathData(pathData) }.getOrNull() ?: return null
        path.fillType = if (evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        return path
    }

    private fun trimmedPath(path: Path, start: Float, end: Float, offset: Float): Path {
        if (start == 0f && end == 1f && offset == 0f) return path
        val measure = PathMeasure(path, false)
        val length = measure.length
        if (length <= 0f) return path
        var startD = ((start + offset) % 1f) * length
        var endD = ((end + offset) % 1f) * length
        if (startD < 0f) startD += length
        if (endD < 0f) endD += length
        val out = Path()
        if (startD <= endD) {
            measure.getSegment(startD, endD, out, true)
        } else {
            measure.getSegment(startD, length, out, true)
            measure.getSegment(0f, endD, out, true)
        }
        out.fillType = path.fillType
        return out
    }

    private fun applyAlpha(color: Int, alpha: Float): Int {
        val base = (color ushr 24) and 0xFF
        val scaled = (base * alpha).roundToInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (scaled shl 24)
    }
}
