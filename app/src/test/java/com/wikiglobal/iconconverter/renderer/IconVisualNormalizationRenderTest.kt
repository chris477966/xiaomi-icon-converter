package com.wikiglobal.iconconverter.renderer

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import com.wikiglobal.iconconverter.hyperos.IconShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconVisualNormalizationRenderTest {
    private fun drawableWithGlyph(glyphSize: Int): BitmapDrawable {
        val bitmap = Bitmap.createBitmap(250, 250, Bitmap.Config.ARGB_8888)
        val start = (250 - glyphSize) / 2f
        Canvas(bitmap).drawRect(start, start, start + glyphSize, start + glyphSize, Paint().apply {
            color = Color.RED; isAntiAlias = false
        })
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    private fun renderedBox(glyphSize: Int, visual: IconVisualProfile?, packScale: Float = 1f, size: Int = 250): ContentBox {
        val bitmap = AdaptiveIconPackRenderer.renderBitmap(drawableWithGlyph(glyphSize), IconShape.HYPEROS, size, null, visual, packScale)
        val box = IconAlphaAnalyzer.contentBox(bitmap, 16)
        assertNotNull(box)
        val factor = 250f / size
        return ContentBox(box!!.left * factor, box.top * factor, box.right * factor, box.bottom * factor)
    }

    @Test fun legacyOutputWithoutProfileStaysOnTheOldPlacement() {
        val box = renderedBox(200, null)
        assertEquals(180.8f, box.width, 1.5f)
        assertEquals(125f, box.centerX, 1.0f)
    }

    @Test fun profileScalesLegacyIconToTargetAndCentersIt() {
        val profile = IconVisualProfile.DEFAULT
        val packScale = IconAlphaAnalyzer.packScaleFor(listOf(drawableWithGlyph(200)), profile)
        val box = renderedBox(200, profile, packScale)
        assertEquals(profile.targetContentRatio * 250f, box.width, 2.0f)
        assertEquals(125f, box.centerX, 1.0f)
        assertEquals(125f, box.centerY, 1.0f)
        val bitmap = AdaptiveIconPackRenderer.renderBitmap(drawableWithGlyph(200), IconShape.HYPEROS, 250, null, profile, packScale)
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
    }

    @Test fun largerIconIsClampedToSafeBoundsInsteadOfBeingClipped() {
        val profile = IconVisualProfile.DEFAULT
        val packScale = IconAlphaAnalyzer.packScaleFor(
            listOf(drawableWithGlyph(200), drawableWithGlyph(200), drawableWithGlyph(200), drawableWithGlyph(232)),
            profile,
        )
        val legacy = IconAlphaAnalyzer.legacyContentBox(drawableWithGlyph(232), profile.alphaThreshold)!!
        val plan = IconVisualNormalizer.plan(legacy, packScale, profile)
        assertTrue(plan.limitedBySafeBounds)
        val box = renderedBox(232, profile, packScale)
        assertEquals(profile.safeBounds.width, box.width, 2.0f)
        assertEquals(125f, box.centerX, 1.0f)
        assertTrue("normalized icon must extend beyond the old canonical bounds", box.width > 226f)
    }

    @Test fun previewAndApplyShareTheSameGeometry() {
        val profile = IconVisualProfile.DEFAULT
        val packScale = IconAlphaAnalyzer.packScaleFor(listOf(drawableWithGlyph(200)), profile)
        val full = renderedBox(200, profile, packScale, 250)
        val preview = renderedBox(200, profile, packScale, 128)
        // renderedBox already converts both renders back to canonical 250 space.
        assertEquals(full.width, preview.width, 4.0f)
        assertEquals(full.centerX, preview.centerX, 3.0f)
    }

    @Test fun adaptiveOuterFrameScalesUniformlyWithProfile() {
        val adaptive = AdaptiveIconDrawable(
            BitmapDrawable(Resources.getSystem(), Bitmap.createBitmap(342, 342, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(Color.RED)
            }),
            BitmapDrawable(Resources.getSystem(), Bitmap.createBitmap(342, 342, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawRect(150f, 150f, 192f, 192f, Paint().apply { color = Color.BLUE })
            }),
        )
        val plain = IconAlphaAnalyzer.contentBox(AdaptiveIconPackRenderer.renderBitmap(adaptive, IconShape.CIRCLE, 250))!!
        val scaled = IconAlphaAnalyzer.contentBox(
            AdaptiveIconPackRenderer.renderBitmap(adaptive, IconShape.CIRCLE, 250, null, IconVisualProfile.ACTIVE, 1.3f)
        )!!
        val outer = IconVisualNormalizer.outerScale(IconVisualProfile.ACTIVE)
        assertEquals(IconVisualProfile.ACTIVE.targetContentRatio * 250f, scaled.maxExtent, 2.0f)
        assertEquals(plain.width * outer, scaled.width, 2.0f)
        assertEquals(125f, scaled.centerX, 1.0f)
        // Layer semantics are preserved: the whole composition is scaled by the same outer factor.
        assertEquals(plain.width / plain.height, scaled.width / scaled.height, 0.02f)
    }

    @Test fun materialOuterFrameScalesWithProfile() {
        val mask = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRect(64f, 64f, 192f, 192f, Paint().apply { color = Color.WHITE })
        }
        val result = com.wikiglobal.iconconverter.hyperos.MonetGlyphResult(
            mask, com.wikiglobal.iconconverter.hyperos.MonetGlyphSource.NATIVE_MONOCHROME, null
        )
        val palette = com.wikiglobal.iconconverter.hyperos.AospMonetPaletteFactory.tonalSpot(0xFF6750A4.toInt())
        val plainPng = com.wikiglobal.iconconverter.hyperos.MaterialStyledGlyphRenderer.render(result, palette, false, IconShape.HYPEROS, 250)
        val scaledPng = com.wikiglobal.iconconverter.hyperos.MaterialStyledGlyphRenderer.render(result, palette, false, IconShape.HYPEROS, 250, IconVisualProfile.ACTIVE)
        assertNotNull(plainPng); assertNotNull(scaledPng)
        val plain = IconAlphaAnalyzer.contentBox(android.graphics.BitmapFactory.decodeByteArray(plainPng, 0, plainPng!!.size))!!
        val scaled = IconAlphaAnalyzer.contentBox(android.graphics.BitmapFactory.decodeByteArray(scaledPng, 0, scaledPng!!.size))!!
        assertEquals(0.904f * 250f, plain.maxExtent, 3.0f)
        assertEquals(IconVisualProfile.ACTIVE.targetContentRatio * 250f, scaled.maxExtent, 3.0f)
        assertEquals(125f, scaled.centerX, 2.0f)
    }
}
