package com.usbscreensaver

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.io.InputStream
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream
import javax.net.ssl.HttpsURLConnection

internal fun galleryPhotos(context: Context): List<() -> InputStream> =
    MediaGallery.PHOTOS.files(context).map { file -> { file.inputStream() } }

internal enum class MediaGallery(private val directory: String, val loadingMessage: Int) {
    PHOTOS("gallery", R.string.gallery_loading),
    VIDEOS("drive_videos", R.string.video_loading);

    private companion object {
        const val DRIVE_FILE_ID = "1kpR2uP6X0uZHwY4mpboGZbqlsjEi8Ni9"
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val DAY = 24 * 60 * 60 * 1000L
    private val maxBytes get() = (if (this == VIDEOS) 1024L else 256L) * 1024 * 1024
    private fun prefs(context: Context) = context.getSharedPreferences("firebase_$directory", Context.MODE_PRIVATE)
    private fun root(context: Context) = File(context.noBackupFilesDir, directory)

    private fun accepts(name: String) = if (this == VIDEOS) name == "$DRIVE_FILE_ID.mp4" else isPhoto(name)

    fun files(context: Context): List<File> {
        val active = prefs(context).getString("active", null) ?: return emptyList()
        return File(root(context), active).listFiles().orEmpty().filter { it.isFile && accepts(it.name) }
    }

    fun refresh(context: Context, force: Boolean = false, done: (Boolean) -> Unit = {}) {
        val app = context.applicationContext
        worker.execute {
            val state = prefs(app)
            val now = System.currentTimeMillis()
            if ((this == VIDEOS || !force && now - state.getLong("checked", 0) in 0 until DAY) && files(app).isNotEmpty()) {
                done(true)
                return@execute
            }
            val success = try {
                sync(app)
                true
            } catch (_: Exception) { false }
            state.edit().putLong("checked", now).apply()
            done(success)
        }
    }

    private var cleaned = false
    private fun sync(context: Context) {
        val state = prefs(context)
        val root = root(context)
        check(root.isDirectory || root.mkdirs())
        if (!cleaned) {
            // Only reclaim old generations at process startup; a running slideshow may still use one.
            val active = state.getString("active", null)
            root.listFiles()?.filter { it.name != active }?.forEach { it.deleteRecursively() }
            cleaned = true
        }
        val url = if (this == VIDEOS) {
            URL("https://drive.usercontent.google.com/download?id=$DRIVE_FILE_ID&export=download&confirm=t")
        } else {
            URL("https://firebasestorage.googleapis.com/v0/b/" + BuildConfig.GALLERY_BUCKET + "/o/gallery.zip?alt=media")
        }
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.useCaches = false
            if (files(context).isNotEmpty()) state.getString("etag", null)?.let {
                connection.setRequestProperty("If-None-Match", it)
            }
            if (connection.responseCode == 304) return
            check(connection.responseCode == 200 && connection.contentLength.toLong() <= maxBytes)
            val next = File(root, UUID.randomUUID().toString())
            check(next.mkdir())
            try {
                if (this == VIDEOS) {
                    check(!connection.contentType.orEmpty().startsWith("text/", ignoreCase = true))
                    val file = File(next, "$DRIVE_FILE_ID.mp4")
                    connection.inputStream.use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(32768)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= maxBytes)
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    val metadata = android.media.MediaMetadataRetriever()
                    try {
                        metadata.setDataSource(file.path)
                        require(metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
                    } finally {
                        metadata.release()
                    }
                } else {
                    connection.inputStream.use { unpack(it, next) }
                }
                check(state.edit().putString("active", next.name)
                    .putString("etag", connection.getHeaderField("ETag")).commit())
            } catch (e: Exception) {
                next.deleteRecursively()
                throw e
            }
        } finally { connection.disconnect() }
    }

    private fun unpack(input: InputStream, dir: File) {
        var count = 0
        var total = 0L
        val buffer = ByteArray(32768)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory && accepts(entry.name) && ++count <= 1000)
                val file = File(dir, "${count}." + entry.name.substringAfterLast('.').lowercase())
                file.outputStream().use { out ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= maxBytes)
                        out.write(buffer, 0, n)
                    }
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0)
            }
        }
        require(count > 0)
    }
}

internal class GalleryRequest(private val activity: MainActivity, private val gallery: MediaGallery, private val ready: () -> Unit) {
    private var closed = false
    fun start() {
        if (gallery.files(activity).isNotEmpty()) {
            gallery.refresh(activity, true)
            ready()
            return
        }
        activity.updatePrompt(activity.getString(gallery.loadingMessage))
        gallery.refresh(activity) { success ->
            activity.runOnUiThread {
                if (!closed) {
                    if (success) ready()
                    else activity.updatePrompt(activity.getString(R.string.gallery_failed), activity.getString(R.string.retry)) { start() }
                }
            }
        }
    }

    fun close() { closed = true }
}
