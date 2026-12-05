package com.usbscreensaver

import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.View
import android.view.SurfaceView

internal class MenuBackground(private val view: SurfaceView, private val poster: View) : SurfaceHolder.Callback {
    private var active = false
    private var player: MediaPlayer? = null

    init {
        poster.visibility = View.VISIBLE
        view.holder.addCallback(this)
    }

    fun resume() {
        active = true
        if (view.holder.surface.isValid) start(view.holder)
    }

    fun pause() {
        active = false
        release()
    }

    private fun start(holder: SurfaceHolder) {
        if (!active || player != null) return
        val media = MediaPlayer()
        player = media
        try {
            media.setDisplay(holder)
            view.resources.openRawResourceFd(R.raw.white_cliffs).use { clip ->
                media.setDataSource(clip.fileDescriptor, clip.startOffset, clip.length)
            }
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setOnPreparedListener {
                if (player === it) {
                    it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    it.start()
                }
            }
            media.setOnInfoListener { current, what, _ ->
                if (player === current && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) poster.visibility = View.GONE
                false
            }
            media.setOnErrorListener { current, _, _ ->
                if (player === current) release()
                true
            }
            media.prepareAsync()
        } catch (_: java.io.IOException) {
            release()
        } catch (_: IllegalStateException) {
            release()
        }
    }

    private fun release() {
        val current = player
        player = null
        current?.release()
        poster.visibility = View.VISIBLE
    }

    override fun surfaceCreated(holder: SurfaceHolder) = start(holder)

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) = release()
}
