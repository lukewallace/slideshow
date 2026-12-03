package com.usbscreensaver

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal object VideoLibrary {
    data class Clip(val id: String, val title: String, val extension: String, val thumbnail: Int)
    val clips = listOf(
        Clip("1kpR2uP6X0uZHwY4mpboGZbqlsjEi8Ni9", "White Cliffs", "mp4", R.drawable.thumb_white_cliffs),
        Clip("1cK2QHPjDGlol6vTLbNUiowNvgjT_ya8t", "Coal Mine Canyon, Arizona", "mov", R.drawable.thumb_coal_mine_canyon)
    )
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val waiting = mutableMapOf<Clip, MutableList<(Boolean) -> Unit>>()

    private fun root(context: Context) = File(context.noBackupFilesDir, "drive_videos")
    private fun target(context: Context, clip: Clip) = File(root(context), "${clip.id}.${clip.extension}")

    fun cached(context: Context, clip: Clip): File? {
        target(context, clip).takeIf { it.isFile }?.let { return it }
        if (clip != clips.first()) return null
        // Version 1.3.33 saved White Cliffs in a generation directory.
        val old = context.getSharedPreferences("firebase_drive_videos", Context.MODE_PRIVATE)
            .getString("active", null) ?: return null
        return File(File(root(context), old), "${clip.id}.mp4").takeIf { it.isFile }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("video_selection", Context.MODE_PRIVATE)

    fun checked(context: Context, clip: Clip): Boolean =
        prefs(context).getBoolean(clip.id, clip == clips.first() && cached(context, clip) != null)

    fun select(context: Context, clip: Clip, checked: Boolean) {
        prefs(context).edit().putBoolean(clip.id, checked).apply()
    }

    fun selectedFiles(context: Context) = clips.filter { checked(context, it) }.mapNotNull { cached(context, it) }

    // Called on the main thread. Menu and screensaver share an in-flight download.
    fun prepare(context: Context, clip: Clip, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        if (cached(app, clip) != null) {
            done(true)
            return
        }
        waiting[clip]?.let { it.add(done); return }
        waiting[clip] = mutableListOf(done)
        worker.execute {
            val success = try {
                if (checked(app, clip)) download(app, clip)
                cached(app, clip) != null
            } catch (_: Exception) { false }
            main.post { waiting.remove(clip)?.forEach { it(success) } }
        }
    }

    private fun download(context: Context, clip: Clip) {
        val dir = root(context)
        check(dir.isDirectory || dir.mkdirs())
        val target = target(context, clip)
        val temp = File(dir, "${clip.id}.part")
        val url = URL("https://drive.usercontent.google.com/download?id=${clip.id}&export=download&confirm=t")
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            check(connection.responseCode == 200 && !connection.contentType.orEmpty().startsWith("text/", true))
            val expected = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            val limit = 1024L * 1024 * 1024
            require(expected <= limit)
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= limit)
                        output.write(buffer, 0, count)
                    }
                    check(total > 0 && (expected < 0 || total == expected))
                }
            }
            val metadata = MediaMetadataRetriever()
            try {
                metadata.setDataSource(temp.path)
                check(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
            } finally { metadata.release() }
            check(temp.renameTo(target))
        } finally {
            connection.disconnect()
            temp.delete()
        }
    }
}
