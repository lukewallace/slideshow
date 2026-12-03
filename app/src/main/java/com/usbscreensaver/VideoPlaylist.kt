package com.usbscreensaver

import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.VideoView

/** Plays each clip to completion and skips clips the device cannot decode. */
internal class VideoPlaylist(private val root: FrameLayout) {
    private var current: VideoView? = null
    private var shade: View? = null

    fun start(uris: List<Uri>, brightness: Int, onEmpty: () -> Unit) {
        stop()
        val playlist = uris.toMutableList()
        if (playlist.isEmpty()) {
            onEmpty()
            return
        }
        val video = VideoView(root.context)
        current = video
        video.isFocusable = false
        if (Build.VERSION.SDK_INT >= 26) {
            video.setAudioFocusRequest(android.media.AudioManager.AUDIOFOCUS_NONE)
        }
        root.addView(video, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
        shade = View(root.context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            alpha = 1f - brightness / 100f
            root.addView(this, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        var index = 0
        fun play() {
            video.setVideoURI(playlist[index])
            video.start()
        }
        video.setOnPreparedListener { it.setVolume(0f, 0f) }
        video.setOnCompletionListener {
            if (current === video) {
                index = (index + 1) % playlist.size
                play()
            }
        }
        video.setOnErrorListener { _, _, _ ->
            if (current === video) {
                playlist.removeAt(index)
                if (playlist.isEmpty()) {
                    stop()
                    onEmpty()
                } else {
                    index %= playlist.size
                    video.post { if (current === video) play() }
                }
            }
            true
        }
        play()
    }

    fun stop() {
        current?.let { video ->
            current = null
            video.setOnPreparedListener(null)
            video.setOnCompletionListener(null)
            video.setOnErrorListener(null)
            video.stopPlayback()
            root.removeView(video)
        }
        shade?.let { root.removeView(it) }
        shade = null
    }
}
