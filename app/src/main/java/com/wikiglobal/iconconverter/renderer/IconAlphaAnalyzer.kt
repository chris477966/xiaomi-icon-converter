package com.wikiglobal.iconconverter.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable

/** Measures visible alpha content of an icon in the canonical 250 space (SIZE-02 helper). */
object IconAlphaAnalyzer {
    const val CANVAS = 250

    fun contentBox(bitmap: Bitmap, alphaThreshold: Int = 16): ContentBox? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = -1
        var bottom = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((pixels[row + x] ushr 24) >= alphaThreshold) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return null
        return ContentBox(left.toFloat(), top.toFloat(), right + 1f, bottom + 1f)
    }

    /** Renders the drawable with the existing legacy placement and returns its visible box. */
    fun legacyContentBox(drawable: Drawable, alphaThreshold: Int = 16): ContentBox? {
        val bitmap = Bitmap.createBitmap(CANVAS, CANVAS, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        AdaptiveIconPackRenderer.drawLegacy(canvas, drawable)
        return contentBox(bitmap, alphaThreshold)
    }

    /** Pack-level scale from a deterministic sample of drawables (median of per-icon ideal scales). */
    fun packScaleFor(drawables: List<Drawable>, visual: IconVisualProfile, sampleLimit: Int = 24): Float {
        val boxes = drawables.take(sampleLimit).map { legacyContentBox(it, visual.alphaThreshold) }
        return IconVisualNormalizer.packScale(boxes, visual)
    }
}
