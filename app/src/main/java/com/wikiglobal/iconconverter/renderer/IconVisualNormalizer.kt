package com.wikiglobal.iconconverter.renderer

/**
 * Pure geometry for SIZE-02 icon visual normalization. It works in the canonical 250-coordinate
 * space and never touches bitmaps, so every rule is unit-testable without Android.
 *
 * Experimental defaults are intentionally not final release values: [IconVisualProfile.DEFAULT]
 * uses the initial 0.95 target and 0.98 upper bound candidate; the production default is decided
 * after the remaining SIZE-01 measurements (Nada / Lawnicons / Material You).
 */
data class ContentBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val maxExtent: Float get() = maxOf(width, height)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun isValid(): Boolean = width > 0f && height > 0f && right > left && bottom > top
}

/** Result of a normalization decision for one icon. `scale` and offsets are in canonical 250 space. */
data class NormalizationPlan(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val extentBefore: Float,
    val extentAfter: Float,
    val limitedBySafeBounds: Boolean,
    val applied: Boolean,
) {
    val identity: Boolean get() = !applied
}

data class IconVisualProfile(
    /** Desired visible longest side as a fraction of the 250 canvas. 0.95 experimental, 0.98 candidate cap. */
    val targetContentRatio: Float = 0.95f,
    val minScale: Float = 0.90f,
    val maxScale: Float = 1.40f,
    /** Alpha at or above this value counts as visible content (ignores soft shadow tails). */
    val alphaThreshold: Int = 16,
    /** Content must stay inside [safeInset, 250 - safeInset] on both axes. */
    val safeInset: Float = 2f,
    /** Boxes smaller than this fraction of the canvas are treated as sparse/abnormal and left untouched. */
    val minContentRatio: Float = 0.12f,
) {
    val safeBounds: ContentBox get() = ContentBox(safeInset, safeInset, CANVAS - safeInset, CANVAS - safeInset)

    companion object {
        const val CANVAS = 250f
        /** Initial experiment profile (0.95 target); not a locked release default. */
        val DEFAULT = IconVisualProfile()
        /** Upper-bound candidate profile (0.98 target) used for A/B comparison before locking defaults. */
        val CANDIDATE_0_98 = IconVisualProfile(targetContentRatio = 0.98f)

        /** Profile currently used by preview and apply (A+C decision: 0.98 candidate, not yet released). */
        val ACTIVE = CANDIDATE_0_98
        val DISABLED = IconVisualProfile(targetContentRatio = 1f, minScale = 1f, maxScale = 1f)
    }
}

object IconVisualNormalizer {
    const val CANVAS = IconVisualProfile.CANVAS
    /** Width of the historical canonical bounds 12..238. */
    const val CANONICAL_EXTENT = 226f

    /**
     * Uniform outer-frame scale for adaptive and Material You output: the whole composition (shape and
     * layers/glyph together) is scaled about the center so relative 108/72/66 geometry is unchanged
     * while the visible outer frame reaches the target content ratio.
     */
    fun outerScale(profile: IconVisualProfile = IconVisualProfile.DEFAULT): Float =
        (profile.targetContentRatio * CANVAS / CANONICAL_EXTENT).coerceIn(1f, profile.maxScale)

    /**
     * Pack-level scale: median of the per-icon ideal scales (target extent / own visible extent),
     * clamped to the profile range. Using one factor keeps icons of the same pack optically consistent;
     * icons whose box is too sparse or abnormal are ignored.
     */
    fun packScale(boxes: List<ContentBox?>, profile: IconVisualProfile = IconVisualProfile.DEFAULT): Float {
        val target = profile.targetContentRatio * CANVAS
        val ideals = boxes.filterNotNull()
            .filter { it.isValid() && it.maxExtent >= profile.minContentRatio * CANVAS }
            .map { target / it.maxExtent }
            .sorted()
        if (ideals.isEmpty()) return 1f
        val median = if (ideals.size % 2 == 1) ideals[ideals.size / 2]
        else (ideals[ideals.size / 2 - 1] + ideals[ideals.size / 2]) / 2f
        return median.coerceIn(profile.minScale, profile.maxScale)
    }

    /**
     * Plans one icon: apply [packScale], but never exceed the scale that keeps the scaled box inside
     * [IconVisualProfile.safeBounds] (per-icon clamp, prevents clipping of larger icons), then center
     * the visible content on the safe bounds center. Sparse/empty boxes stay untouched.
     */
    fun plan(
        content: ContentBox?,
        packScale: Float = 1f,
        profile: IconVisualProfile = IconVisualProfile.DEFAULT,
    ): NormalizationPlan {
        if (content == null || !content.isValid() || content.maxExtent < profile.minContentRatio * CANVAS) {
            return NormalizationPlan(1f, 0f, 0f, content?.maxExtent ?: 0f, content?.maxExtent ?: 0f, false, false)
        }
        val safe = profile.safeBounds
        val fitLimit = minOf(safe.width / content.width, safe.height / content.height)
        val desired = packScale.coerceIn(profile.minScale, profile.maxScale)
        val scale = minOf(desired, fitLimit).coerceAtMost(profile.maxScale)
        val limited = scale < desired - 1e-4f
        // Center the scaled visible box on the safe bounds center, then keep it inside the safe bounds.
        val safeCenterX = (safe.left + safe.right) / 2f
        val safeCenterY = (safe.top + safe.bottom) / 2f
        var dx = safeCenterX - content.centerX * scale
        var dy = safeCenterY - content.centerY * scale
        val scaledW = content.width * scale
        val scaledH = content.height * scale
        val minDx = safe.left - (content.centerX * scale - scaledW / 2f)
        val maxDx = safe.right - (content.centerX * scale + scaledW / 2f)
        val minDy = safe.top - (content.centerY * scale - scaledH / 2f)
        val maxDy = safe.bottom - (content.centerY * scale + scaledH / 2f)
        // When the scaled box exactly fills the safe bounds the feasible interval collapses to a
        // single point; float rounding can make max slightly smaller than min, so normalize order.
        dx = dx.coerceIn(minOf(minDx, maxDx), maxOf(minDx, maxDx))
        dy = dy.coerceIn(minOf(minDy, maxDy), maxOf(minDy, maxDy))
        return NormalizationPlan(
            scale = scale,
            offsetX = dx,
            offsetY = dy,
            extentBefore = content.maxExtent,
            extentAfter = content.maxExtent * scale,
            limitedBySafeBounds = limited,
            applied = true,
        )
    }
}
