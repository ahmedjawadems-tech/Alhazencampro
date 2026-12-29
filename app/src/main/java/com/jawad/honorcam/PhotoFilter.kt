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
            PhotoFilter("natural", "Natural", "CLASSIC", "Softer colour and contrast.", sat = 0.92f, contrast = 0.96f),
            PhotoFilter("authentic", "Authentic", "CLASSIC", "Punchier contrast and colour.", sat = 1.10f, contrast = 1.15f),
            PhotoFilter("ke100", "Rich negative (KE100)", "FILM", "Rich saturated negative film look.", sat = 1.18f, contrast = 1.10f, r = 1.04f, b = 0.96f, grain = 0.25f),
            PhotoFilter("kg200", "Warm negative (KG200)", "FILM", "Warm golden negative film look.", r = 1.08f, b = 0.90f, grain = 0.30f),
            PhotoFilter("nc100", "Classic negative (NC100)", "FILM", "Flat, gentle classic negative.", contrast = 0.97f, grain = 0.20f),
            PhotoFilter("cc200", "Classic positive (CC200)", "FILM", "Muted slide-film look with cool shadows.", sat = 0.85f, b = 1.05f, r = 0.97f),
            PhotoFilter("nn400", "Nostalgic negative (NN400)", "FILM", "Strong warm tone with heavy grain.", r = 1.07f, b = 0.88f, grain = 0.45f),
            PhotoFilter("kp160", "Clear negative (KP160)", "FILM", "Clean, slightly muted negative.", sat = 0.85f, grain = 0.15f),
            PhotoFilter("warm_sunset", "Warm sunset", "MOOD", "Warm orange glow.", sat = 1.15f, r = 1.12f, b = 0.85f),
            PhotoFilter("golden_autumn", "Golden autumn", "MOOD", "Golden yellow tones.", r = 1.08f, g = 1.03f, b = 0.88f),
            PhotoFilter("romantic_blue", "Romantic blue", "MOOD", "Cool blue tint.", r = 0.94f, b = 1.10f, liftB = 0.03f)
        )

        fun byId(id: String?): PhotoFilter = all.firstOrNull { it.id == id } ?: all[0]
    }
}
