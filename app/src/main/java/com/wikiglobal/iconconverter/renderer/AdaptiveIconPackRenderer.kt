package com.wikiglobal.iconconverter.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.content.res.Resources
import com.wikiglobal.iconconverter.hyperos.IconShape
import com.wikiglobal.iconconverter.hyperos.IconShapePathFactory

/** Final production renderer shared by icon-pack Apply and icon-pack preview. */
object AdaptiveIconPackRenderer {
    const val ADAPTIVE_SAFE_SCALE = .66f
    fun renderPng(
        drawable: Drawable, shape: IconShape, targetSize: Int, resources: Resources? = null,
        visual: IconVisualProfile? = null, packScale: Float = 1f,
    ): ByteArray = IconRenderer.bitmapToPng(renderBitmap(drawable, shape, targetSize, resources, visual, packScale))

    /**
     * [visual] enables SIZE-02 content-aware normalization for legacy/vector drawables only; adaptive
     * icons keep the 108/72/66 layer semantics and are rendered exactly as before. Pass null (default)
     * for the pre-SIZE-02 output.
     */
    fun renderBitmap(
        drawable: Drawable, shape: IconShape, targetSize: Int, resources: Resources? = null,
        visual: IconVisualProfile? = null, packScale: Float = 1f,
    ): Bitmap {
        require(targetSize > 0)
        val output = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output).apply { drawColor(Color.TRANSPARENT) }
        canvas.save(); canvas.scale(targetSize / IconShapePathFactory.CANONICAL_SIZE, targetSize / IconShapePathFactory.CANONICAL_SIZE)
        if (drawable is AdaptiveIconDrawable) {
            if (visual == null) {
                canvas.clipPath(IconShapePathFactory.path(shape, resources = resources))
            } else {
                val safe = visual.safeBounds
                val outer = IconVisualNormalizer.outerScale(visual)
                canvas.clipPath(IconShapePathFactory.path(shape, bounds = RectF(safe.left, safe.top, safe.right, safe.bottom), resources = resources))
                canvas.translate(125f - 125f * outer, 125f - 125f * outer)
                canvas.scale(outer, outer)
            }
            drawAdaptive(canvas, drawable)
        } else if (visual == null) {
            canvas.clipPath(IconShapePathFactory.path(shape, resources = resources))
            drawLegacy(canvas, drawable)
        } else {
            val content = IconAlphaAnalyzer.legacyContentBox(drawable, visual.alphaThreshold)
            val plan = IconVisualNormalizer.plan(content, packScale, visual)
            val safe = visual.safeBounds
            canvas.clipPath(IconShapePathFactory.path(shape, bounds = RectF(safe.left, safe.top, safe.right, safe.bottom), resources = resources))
            if (plan.applied) {
                canvas.translate(plan.offsetX, plan.offsetY)
                canvas.scale(plan.scale, plan.scale)
            }
            drawLegacy(canvas, drawable)
        }
        canvas.restore()
        return output
    }

    private fun drawAdaptive(canvas: Canvas, icon: AdaptiveIconDrawable) {
        val safe = IconShapePathFactory.canonicalBounds
        val side = safe.width() / ADAPTIVE_SAFE_SCALE
        val rect = RectF(125f - side / 2f, 125f - side / 2f, 125f + side / 2f, 125f + side / 2f)
        drawDrawable(canvas, icon.background, rect)
        drawDrawable(canvas, icon.foreground, rect)
    }
    /** Legacy/vector icons retain their own alpha and aspect ratio: no invented backdrop or fill. */
    internal fun drawLegacy(canvas: Canvas, drawable: Drawable) {
        val bounds = IconShapePathFactory.canonicalBounds
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: bounds.width().toInt()
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: bounds.height().toInt()
        val scale = minOf(bounds.width() / width, bounds.height() / height)
        val w = width * scale; val h = height * scale
        drawDrawable(canvas, drawable, RectF(125f - w / 2f, 125f - h / 2f, 125f + w / 2f, 125f + h / 2f))
    }
    private fun drawDrawable(canvas: Canvas, drawable: Drawable, target: RectF) {
        val old = Rect(drawable.bounds)
        drawable.setBounds(target.left.toInt(), target.top.toInt(), target.right.toInt(), target.bottom.toInt())
        drawable.draw(canvas); drawable.bounds = old
    }
}
