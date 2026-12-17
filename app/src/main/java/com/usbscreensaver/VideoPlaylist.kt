package com.usbscreensaver

import android.graphics.Color
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import okhttp3.OkHttpClient
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

@androidx.annotation.OptIn(UnstableApi::class)
internal class VideoPlaylist(private val root: FrameLayout) {
    private var player: ExoPlayer? = null
    private var surface: PlayerView? = null
    private var shade: View? = null

    // Only the fixed Apple video URLs use this trust store. Keep hostname checks enabled.
    private val videoClient by lazy {
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        root.resources.openRawResource(R.raw.apple_root_ca).use {
            store.setCertificateEntry("apple", CertificateFactory.getInstance("X.509").generateCertificate(it))
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(store)
        val trust = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        OkHttpClient.Builder().sslSocketFactory(tls.socketFactory, trust).followRedirects(false).build()
    }

    fun start(clips: List<VideoLibrary.Clip>, brightness: Int, onEmpty: () -> Unit) {
        stop()
        if (clips.isEmpty()) {
            onEmpty()
            return
        }
        val source = DefaultMediaSourceFactory(OkHttpDataSource.Factory(videoClient))
        // These are fixed-quality video files. Buffer by playback time so a high-bitrate
        // clip can build up enough playable video even after reaching the byte target.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 60_000,
                /* maxBufferMs = */ 90_000,
                /* bufferForPlaybackMs = */ 3_000,
                /* bufferForPlaybackAfterRebufferMs = */ 8_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val current = ExoPlayer.Builder(root.context)
            .setMediaSourceFactory(source)
            .setLoadControl(loadControl)
            .build()
        player = current
        surface = PlayerView(root.context).apply {
            useController = false
            isFocusable = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            player = current
            root.addView(this, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        shade = View(root.context).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 1f - brightness / 100f
            root.addView(this, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        current.volume = 0f
        current.repeatMode = Player.REPEAT_MODE_ALL
        current.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                root.post {
                    if (player !== current) return@post
                    val failed = current.currentMediaItemIndex
                    current.removeMediaItem(failed)
                    if (current.mediaItemCount == 0) {
                        stop()
                        onEmpty()
                    } else {
                        current.seekToDefaultPosition(failed % current.mediaItemCount)
                        current.prepare()
                        current.play()
                    }
                }
            }
        })
        current.setMediaItems(clips.map { MediaItem.fromUri(it.url) })
        current.prepare()
        current.play()
    }

    fun stop() {
        surface?.player = null
        player?.release()
        player = null
        surface?.let(root::removeView)
        surface = null
        shade?.let(root::removeView)
        shade = null
    }
}
