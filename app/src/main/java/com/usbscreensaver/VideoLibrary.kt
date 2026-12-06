package com.usbscreensaver

import android.content.Context

internal object VideoLibrary {
    data class Clip(val id: String, val title: String, val url: String, val thumbnail: Int)

    val clips = listOf(
        Clip("1cK2QHPjDGlol6vTLbNUiowNvgjT_ya8t", "Coal Mine Canyon, Arizona",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/M013_C012_F01_2K_AVC.mov",
            R.drawable.thumb_coal_mine_canyon),
        Clip("g010_c026", "Grand Canyon River Valley",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/G010_C026_UHD_SDR_v02_2K_AVC.mov",
            R.drawable.thumb_g010_c026),
        Clip("h005_c012", "Hawaii Valley",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_H005_C012_PS_v01_SDR_PS_20180925_SDR_2K_AVC.mov",
            R.drawable.thumb_h005_c012),
        Clip("ch_c007", "China Mountains",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_CH_C007_C011_PSNK_v02_SDR_PS_FINAL_20180709_SDR_2K_AVC.mov",
            R.drawable.thumb_ch_c007),
        Clip("gl_g010", "Greenland Evening",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/comp_GL_G010_C006_PSNK_NOSUN_v12_SDR_PS_FINAL_20180709_SDR_2K_AVC.mov",
            R.drawable.thumb_gl_g010),
        Clip("r013_c039", "Redwoods River",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/R013_C039_F01_2K_AVC.mov",
            R.drawable.thumb_r013_c039),
        Clip("w014_c018", "California’s Temblor Range",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/e6/1a/ca/e61acac6-1c10-41a6-b796-7dc03fbc4517/W014_C018_F01_2K_AVC.mov",
            R.drawable.thumb_w014_c018),
        Clip("fk_u009", "Gray Reef Sharks",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/FK_U009_C004_SDR_20191220_SDR_2K_AVC.mov",
            R.drawable.thumb_fk_u009),
        Clip("i003_c015", "Iceland Riverbed",
            "https://sylvan.apple.com/itunes-assets/Aerials116/v4/97/e9/06/97e90616-1227-c670-6118-bd5ae991b43b/I003_C015_SDR_2K_AVC.mov",
            R.drawable.thumb_i003_c015)
    )

    private fun prefs(context: Context): android.content.SharedPreferences {
        val prefs = context.getSharedPreferences("video_selection", Context.MODE_PRIVATE)
        // Older versions saved only toggled rows. Preserve the entire old checklist if customized.
        if (prefs.all.isEmpty()) {
            val editor = prefs.edit()
            clips.take(5).forEach { editor.putBoolean(it.id, true) }
            editor.apply()
        }
        return prefs
    }

    fun checked(context: Context, clip: Clip) = prefs(context).getBoolean(clip.id, false)

    fun select(context: Context, clip: Clip, checked: Boolean) {
        prefs(context).edit().putBoolean(clip.id, checked).apply()
    }

    fun selected(context: Context) = clips.filter { checked(context, it) }
}
