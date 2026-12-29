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
    PANORAMA("PANORAMA"),
    TIME_LAPSE("TIME-LAPSE"),
    SLOW_MO("SLOW-MO", true),
    MOVIE("MOVIE", true),
    LIGHT_PAINTING("LIGHT PAINTING"),
    SCAN_DOCUMENT("SCAN DOCUMENT"),
    BEAUTY("BEAUTY");

    /** Zoom the mode starts at. Portrait uses the longer lens, super macro the wide macro lens. */
    fun defaultZoom(front: Boolean): Float = when (this) {
        PORTRAIT -> if (front) 1f else 2f
        SUPER_MACRO -> 0.5f
        else -> 1f
    }

    /** True for modes that take a still photo with the ordinary photo pipeline. */
    val isStill: Boolean
        get() = !video && this != PANORAMA && this != TIME_LAPSE

    companion object {
        val rear = listOf(
            NIGHT, PORTRAIT, HIGH_RES, PHOTO, SUPER_MACRO, VIDEO, PRO, APERTURE,
            PANORAMA, TIME_LAPSE, SLOW_MO, MOVIE, LIGHT_PAINTING, SCAN_DOCUMENT
        )
        val front = listOf(BEAUTY, PORTRAIT, PHOTO, NIGHT, VIDEO, PRO, TIME_LAPSE)
    }
}
