package com.jawad.honorcam

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/** Reads the same SharedPreferences file that the Settings screen writes. */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(ctx.applicationContext)

    val grid get() = sp.getBoolean("pref_grid", true)
    val level get() = sp.getBoolean("pref_level", true)
    val mute get() = sp.getBoolean("pref_mute", false)
    val mirror get() = sp.getBoolean("pref_mirror", true)
    val location get() = sp.getBoolean("pref_location", false)
    val watermark get() = sp.getBoolean("pref_watermark", false)
    val watermarkText get() = sp.getString("pref_watermark_text", "Alhazen Cam") ?: "Alhazen Cam"
    val sceneTips get() = sp.getBoolean("pref_scene_tips", true)
    val remember get() = sp.getBoolean("pref_remember", true)
    val audio get() = sp.getBoolean("pref_audio", true)
    val aspect get() = Aspect.fromKey(sp.getString("pref_aspect", "4_3"))
    val maxRes get() = sp.getString("pref_photo_res", "max") == "max"
    val jpegQuality get() = (sp.getString("pref_jpeg_quality", "95") ?: "95").toIntOrNull() ?: 95
    val volumeKey get() = sp.getString("pref_volume_key", "shutter") ?: "shutter"
    val videoQuality get() = sp.getString("pref_video_quality", "uhd") ?: "uhd"
    val videoFps get() = (sp.getString("pref_video_fps", "30") ?: "30").toIntOrNull() ?: 30

    // State that "Remember settings" keeps between launches
    fun saveState(mode: Mode, filterId: String, flash: Tri, hdr: Tri, timer: Int) {
        sp.edit()
            .putString("state_mode", mode.name)
            .putString("state_filter", filterId)
            .putString("state_flash", flash.name)
            .putString("state_hdr", hdr.name)
            .putInt("state_timer", timer)
            .apply()
    }

    fun savedMode(): Mode =
        Mode.values().firstOrNull { it.name == sp.getString("state_mode", "") } ?: Mode.PHOTO

    fun savedFilter(): String = sp.getString("state_filter", "default") ?: "default"
    fun savedFlash(): Tri = Tri.values().firstOrNull { it.name == sp.getString("state_flash", "") } ?: Tri.OFF
    fun savedHdr(): Tri = Tri.values().firstOrNull { it.name == sp.getString("state_hdr", "") } ?: Tri.AUTO
    fun savedTimer(): Int = sp.getInt("state_timer", 0)
}
