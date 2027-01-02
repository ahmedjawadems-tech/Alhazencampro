package com.jawad.honorcam

import android.graphics.ColorMatrix

/**
 * Plain colour-grade filters (fixed colour matrices and optional film grain).
 * No AI, no scene analysis: the same maths is applied to every pixel.
 * "default" is a pass-through, the untouched sensor image.
 */
data class PhotoFilter(
    val id: String,
    val label: String,
    val group: String,
    val desc: String,
    val sat: Float = 1f,
    val contrast: Float = 1f,
    val bright: Float = 0f,
    val r: Float = 1f,
    val g: Float = 1f,
    val b: Float = 1f,
    val liftR: Float = 0f,
    val liftG: Float = 0f,
    val liftB: Float = 0f,
    val grain: Float = 0f
) {
    val isDefault: Boolean get() = id == "default"

    fun colorMatrix(): ColorMatrix {
        val s = ColorMatrix().apply { setSaturation(sat) }
        // contrast pivots around mid-grey (127.5)
        val t = 127.5f * (1f - contrast) + bright * 255f
        val m = ColorMatrix(
            floatArrayOf(
                contrast * r, 0f, 0f, 0f, t + liftR * 255f,
                0f, contrast * g, 0f, 0f, t + liftG * 255f,
                0f, 0f, contrast * b, 0f, t + liftB * 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        s.postConcat(m)
        return s
    }

    companion object {
        val all: List<PhotoFilter> = listOf(
            PhotoFilter("default", "Vibrant | Default", "CLASSIC", "Natural sensor colour, no processing."),
            PhotoFilter("natural", "Natural", "CLASSIC", "True-to-life colour, slightly gentler contrast.", sat = 0.95f, contrast = 0.98f),
            PhotoFilter("authentic", "Authentic", "CLASSIC", "Documentary look: firm contrast, honest colour.", sat = 1.05f, contrast = 1.12f),
            // Film looks follow the published character of each stock
            PhotoFilter("ke100", "Rich negative (KE100)", "FILM", "Fine-grain, very saturated negative film (Ektar 100 style).", sat = 1.30f, contrast = 1.15f, r = 1.03f, b = 0.98f, grain = 0.12f),
            PhotoFilter("kg200", "Warm negative (KG200)", "FILM", "Warm golden negative film (Gold 200 style).", sat = 1.12f, contrast = 1.05f, r = 1.08f, g = 1.02f, b = 0.88f, grain = 0.22f),
            PhotoFilter("nc100", "Classic negative (NC100)", "FILM", "Soft, low-contrast negative with gentle skin tones (Portra style).", sat = 0.92f, contrast = 0.94f, r = 1.02f, b = 0.98f, liftR = 0.02f, liftG = 0.02f, liftB = 0.02f, grain = 0.10f),
            PhotoFilter("cc200", "Classic positive (CC200)", "FILM", "Slide film: strong contrast and saturation, deep blacks.", sat = 1.28f, contrast = 1.22f, r = 0.99f, b = 1.03f, grain = 0.05f),
            PhotoFilter("nn400", "Nostalgic negative (NN400)", "FILM", "Faded, warm 400-speed negative with visible grain.", sat = 0.88f, contrast = 0.95f, r = 1.06f, b = 0.90f, liftR = 0.04f, liftG = 0.04f, liftB = 0.04f, grain = 0.45f),
            PhotoFilter("kp160", "Clear negative (KP160)", "FILM", "Clean, slightly muted negative (Portra 160 style).", sat = 0.88f, contrast = 0.96f, r = 1.01f, liftR = 0.015f, liftG = 0.015f, liftB = 0.015f, grain = 0.10f),
            PhotoFilter("warm_sunset", "Warm sunset", "MOOD", "Sunlit warm orange for sunset and dusk.", sat = 1.12f, contrast = 1.06f, r = 1.14f, g = 1.02f, b = 0.82f),
            PhotoFilter("golden_autumn", "Golden autumn", "MOOD", "Golden yellow tones.", sat = 1.15f, r = 1.10f, g = 1.04f, b = 0.86f),
            PhotoFilter("romantic_blue", "Romantic blue", "MOOD", "Cool blue tint with lifted shadows.", sat = 0.95f, contrast = 0.98f, r = 0.92f, g = 0.98f, b = 1.12f, liftB = 0.03f)
        )

        fun byId(id: String?): PhotoFilter = all.firstOrNull { it.id == id } ?: all[0]
    }
}
