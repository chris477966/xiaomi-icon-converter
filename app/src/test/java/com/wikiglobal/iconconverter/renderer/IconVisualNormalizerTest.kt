package com.wikiglobal.iconconverter.renderer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconVisualNormalizerTest {
    private val box180 = ContentBox(35f, 35f, 215f, 215f)
    private val box208 = ContentBox(21f, 21f, 229f, 229f)
    private val target = IconVisualProfile.DEFAULT.targetContentRatio * IconVisualNormalizer.CANVAS

    @Test fun packScaleUsesMedianAndIgnoresMissingOrSparseBoxes() {
        val scale = IconVisualNormalizer.packScale(
            listOf(box180, null, box180, ContentBox(120f, 120f, 130f, 130f), box180, box208, box180),
            IconVisualProfile.DEFAULT,
        )
        assertEquals(target / 180f, scale, 1e-3f)
        assertEquals(1f, IconVisualNormalizer.packScale(emptyList(), IconVisualProfile.DEFAULT), 0f)
        assertEquals(1f, IconVisualNormalizer.packScale(listOf(null, ContentBox(0f, 0f, 0f, 0f)), IconVisualProfile.DEFAULT), 0f)
    }

    @Test fun packScaleIsClampedToProfileRange() {
        val tiny = listOf(ContentBox(110f, 110f, 150f, 150f)) // ideal 5.9x
        assertEquals(IconVisualProfile.DEFAULT.maxScale, IconVisualNormalizer.packScale(tiny, IconVisualProfile.DEFAULT), 1e-4f)
        val huge = listOf(ContentBox(0f, 0f, 250f, 250f)) // ideal 0.95x
        val low = IconVisualProfile.DEFAULT.copy(minScale = 0.97f)
        assertEquals(0.97f, IconVisualNormalizer.packScale(huge, low), 1e-4f)
    }

    @Test fun planScalesToTargetAndCentersOffCenterContent() {
        val offCenter = ContentBox(60f, 60f, 240f, 240f)
        val scale = target / 180f
        val plan = IconVisualNormalizer.plan(offCenter, scale, IconVisualProfile.DEFAULT)
        assertTrue(plan.applied)
        assertFalse(plan.limitedBySafeBounds)
        assertEquals(scale, plan.scale, 1e-4f)
        assertEquals(target, plan.extentAfter, 0.05f)
        val left = offCenter.left * plan.scale + plan.offsetX
        val right = offCenter.right * plan.scale + plan.offsetX
        val top = offCenter.top * plan.scale + plan.offsetY
        val bottom = offCenter.bottom * plan.scale + plan.offsetY
        assertEquals(125f, (left + right) / 2f, 0.05f)
        assertEquals(125f, (top + bottom) / 2f, 0.05f)
        val safe = IconVisualProfile.DEFAULT.safeBounds
        assertTrue(left >= safe.left - 0.01f && right <= safe.right + 0.01f)
        assertTrue(top >= safe.top - 0.01f && bottom <= safe.bottom + 0.01f)
    }

    @Test fun planClampsOversizedIconToSafeBoundsWithoutClipping() {
        val packScale = target / 180f
        val plan = IconVisualNormalizer.plan(box208, packScale, IconVisualProfile.DEFAULT)
        assertTrue(plan.applied)
        assertTrue(plan.limitedBySafeBounds)
        val safe = IconVisualProfile.DEFAULT.safeBounds
        val expected = minOf(packScale, safe.width / 208f)
        assertEquals(expected, plan.scale, 1e-4f)
        assertEquals(208f * expected, plan.extentAfter, 0.05f)
        val left = box208.left * plan.scale + plan.offsetX
        val right = box208.right * plan.scale + plan.offsetX
        assertTrue("scaled content must stay inside safe bounds", left >= safe.left - 0.01f && right <= safe.right + 0.01f)
        assertEquals(125f, (left + right) / 2f, 0.05f)
    }

    @Test fun planLeavesSparseEmptyOrInvalidContentUntouched() {
        val nullPlan = IconVisualNormalizer.plan(null, 1.3f, IconVisualProfile.DEFAULT)
        assertFalse(nullPlan.applied)
        assertEquals(1f, nullPlan.scale, 0f)
        val sparse = IconVisualNormalizer.plan(ContentBox(120f, 120f, 140f, 140f), 1.3f, IconVisualProfile.DEFAULT)
        assertFalse(sparse.applied)
        val invalid = IconVisualNormalizer.plan(ContentBox(10f, 10f, 10f, 50f), 1.3f, IconVisualProfile.DEFAULT)
        assertFalse(invalid.applied)
    }

    @Test fun sparseContentIsBoundedByMaxScale() {
        val small = ContentBox(95f, 95f, 155f, 155f) // 60px content
        val plan = IconVisualNormalizer.plan(small, 10f, IconVisualProfile.DEFAULT)
        assertTrue(plan.applied)
        assertEquals(IconVisualProfile.DEFAULT.maxScale, plan.scale, 1e-4f)
        assertEquals(60f * IconVisualProfile.DEFAULT.maxScale, plan.extentAfter, 0.05f)
    }

    @Test fun candidateUpperBoundProfileUsesItsOwnTarget() {
        val candidate = IconVisualProfile.DEFAULT.copy(targetContentRatio = 0.98f)
        val scale = IconVisualNormalizer.packScale(listOf(box180), candidate)
        assertEquals(0.98f * 250f / 180f, scale, 1e-3f)
        val plan = IconVisualNormalizer.plan(box180, scale, candidate)
        assertEquals(245f, plan.extentAfter, 0.1f)
    }

    @Test fun planRespectsMinScaleWhenPackScaleIsLower() {
        val plan = IconVisualNormalizer.plan(box180, 0.5f, IconVisualProfile.DEFAULT)
        assertEquals(IconVisualProfile.DEFAULT.minScale, plan.scale, 1e-4f)
    }
}
