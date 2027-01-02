package com.jawad.honorcam

/** Three-way switch used for flash and HDR (Off / Auto / On). */
enum class Tri(val label: String) {
    OFF("Off"), AUTO("Auto"), ON("On");

    fun next(): Tri = values()[(ordinal + 1) % values().size]
}

enum class Aspect(val label: String, val key: String, val hOverW: Float, val use169: Boolean) {
    R4_3("4:3", "4_3", 4f / 3f, false),
    R16_9("16:9", "16_9", 16f / 9f, true),
    R1_1("1:1", "1_1", 1f, false);

    fun next(): Aspect = values()[(ordinal + 1) % values().size]

    companion object {
        fun fromKey(k: String?): Aspect = values().firstOrNull { it.key == k } ?: R4_3
    }
}

enum class Mode(val label: String, val video: Boolean = false) {
    NIGHT("NIGHT"),
    PORTRAIT("PORTRAIT"),
    HIGH_RES("HIGH-RES"),
    PHOTO("PHOTO"),
    SUPER_MACRO("SUPER MACRO"),
    VIDEO("VIDEO", true),
    PRO("PRO"),
    APERTURE("APERTURE"),
    MOVIE("MOVIE", true),
    SLOW_MO("SLOW-MO", true),
    PANORAMA("PANORAMA"),
    LIGHT_PAINTING("LIGHT PAINTING"),
    TIME_LAPSE("TIME-LAPSE"),
    MULTI_VIDEO("MULTI-VIDEO", true),
    SCAN_DOCUMENT("SCAN DOCUMENT"),
    STORY("STORY", true),
    STAGE("STAGE"),
    BEAUTY("BEAUTY");

    /** Zoom the mode starts at. Portrait uses the longer lens, super macro the wide macro lens. */
    fun defaultZoom(front: Boolean): Float = when (this) {
        PORTRAIT -> if (front) 1f else 2f
        SUPER_MACRO -> 0.5f
        STAGE -> 3f
        else -> 1f
    }

    /** True for modes that take a still photo with the ordinary photo pipeline. */
    val isStill: Boolean
        get() = !video && this != PANORAMA && this != TIME_LAPSE

    companion object {
        /** Modes shown next to the shutter button. */
        val rearMain = listOf(NIGHT, PORTRAIT, HIGH_RES, PHOTO, SUPER_MACRO, VIDEO, PRO)
        val frontMain = listOf(BEAUTY, PORTRAIT, PHOTO, NIGHT, VIDEO, PRO)

        /** Modes inside the MORE menu. */
        val rearMore = listOf(APERTURE, MOVIE, SLOW_MO, PANORAMA, LIGHT_PAINTING, TIME_LAPSE, MULTI_VIDEO, SCAN_DOCUMENT, STORY, STAGE)
        val frontMore = listOf(TIME_LAPSE, STORY)

        val rear = rearMain + rearMore
        val front = frontMain + frontMore
    }
}
