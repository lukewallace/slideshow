package com.usbscreensaver

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.View
import android.view.TextureView

internal class MenuBackground(private val view: TextureView, private val poster: View) : TextureView.SurfaceTextureListener {
    private var active = false
    private var player: MediaPlayer? = null

    init {
        poster.visibility = View.VISIBLE
        view.surfaceTextureListener = this
    }

    fun resume() {
        active = true
        view.surfaceTexture?.let { start(it) }
    }

    fun pause() {
        active = false
        release()
    }

    private fun start(texture: SurfaceTexture) {
        if (!active || player != null) return
        val media = MediaPlayer()
        player = media
        try {
            val surface = Surface(texture)
            try { media.setSurface(surface) } finally { surface.release() }
            view.resources.openRawResourceFd(R.raw.white_cliffs).use { clip ->
                media.setDataSource(clip.fileDescriptor, clip.startOffset, clip.length)
            }
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setOnPreparedListener {
                if (player === it) {
                    crop()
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

    private fun crop() {
        val width = view.width.toFloat()
        val height = view.height.toFloat()
        if (width <= 0 || height <= 0) return
        val ratio = (16f / 9f) / (width / height)
        view.setTransform(Matrix().apply {
            setScale(maxOf(1f, ratio), maxOf(1f, 1f / ratio), width / 2, height / 2)
        })
    }

    private fun release() {
        val current = player
        player = null
        current?.release()
        poster.visibility = View.VISIBLE
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = start(surface)
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = crop()
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        release()
        return true
    }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
}
