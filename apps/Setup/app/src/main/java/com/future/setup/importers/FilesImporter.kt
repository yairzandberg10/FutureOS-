package com.future.setup.importers

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.media.RingtoneManager
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.future.transfer.protocol.DataSink
import com.future.transfer.protocol.FileGuard
import com.future.transfer.protocol.FileMeta
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.SecureChannel
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Photos, videos, music and documents go where the FutureOS apps look for them; sounds and wallpapers are put to use. */
class FilesImporter(private val context: Context) {
    private val cr = context.contentResolver
    private val journal = File(context.filesDir, "received.txt")
    private val received = HashSet<String>()
    private val here = HashSet<String>()

    init {
        // What came in an earlier, interrupted transfer. Holds fingerprints and not names.
        if (journal.exists()) journal.forEachLine { received += it }
        cr.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null,
        )?.use { c -> while (c.moveToNext()) here += "${c.getString(0)}|${c.getLong(1)}" }
    }

    private fun fingerprint(kind: String, f: FileMeta): String =
        MessageDigest.getInstance("SHA-256").digest("$kind|${f.uid}|${f.name}|${f.size}|${f.modified}".toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    fun has(kind: String, f: FileMeta): Boolean {
        val again = kind == Kinds.SOUNDS || kind == Kinds.WALLPAPER
        return fingerprint(kind, f) in received || (!again && f.size > 0 && "${f.name}|${f.size}" in here)
    }

    fun freeBytes(): Long = StatFs(Environment.getExternalStorageDirectory().path).availableBytes

    /** For the routes that write the file themselves (a cable to a phone without the app). */
    interface WithDescriptor : DataSink.Incoming { val descriptor: ParcelFileDescriptor }

    fun create(kind: String, f: FileMeta): DataSink.Incoming = if (kind == Kinds.WALLPAPER) Wallpaper(f) else Media(kind, f)

    private fun remember(kind: String, f: FileMeta) {
        val p = fingerprint(kind, f)
        received += p
        journal.appendText("$p\n")
    }

    private inner class Media(private val kind: String, private val f: FileMeta) : WithDescriptor {
        private val uri: Uri
        private val fd: ParcelFileDescriptor
        private val out: FileOutputStream

        init {
            val primary = MediaStore.VOLUME_EXTERNAL_PRIMARY
            val folder = f.folder.ifEmpty { "Camera" }
            val camera = folder.equals("Camera", true) || folder == "100APPLE" || folder == "DCIM"
            val (collection, path) = when (kind) {
                Kinds.PHOTOS -> MediaStore.Images.Media.getContentUri(primary) to if (camera) "DCIM/Camera" else "Pictures/$folder"
                Kinds.VIDEOS -> MediaStore.Video.Media.getContentUri(primary) to if (camera) "DCIM/Camera" else "Movies/$folder"
                Kinds.MUSIC -> MediaStore.Audio.Media.getContentUri(primary) to "Music"
                Kinds.SOUNDS -> MediaStore.Audio.Media.getContentUri(primary) to when (f.role) { "notification" -> "Notifications"; "alarm" -> "Alarms"; else -> "Ringtones" }
                else -> MediaStore.Files.getContentUri(primary) to "Documents"
            }
            uri = cr.insert(collection, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileGuard.extension(f.name))?.let { put(MediaStore.MediaColumns.MIME_TYPE, it) }
                put(MediaStore.MediaColumns.RELATIVE_PATH, path)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) ?: error("no row")
            fd = cr.openFileDescriptor(uri, "rw") ?: error("no file")
            out = FileOutputStream(fd.fileDescriptor)
        }

        override val descriptor: ParcelFileDescriptor get() = fd

        override fun write(frame: SecureChannel.Frame) = frame.writeTo(out)

        override fun content() = source(out)

        override fun commit() {
            out.fd.sync()
            fd.close()
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val path = cr.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            if (path != null && f.modified > 0) {
                // The date of the photo and not of the move, so the gallery keeps its order.
                File(path).setLastModified(f.modified)
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            }
            if (kind == Kinds.SOUNDS) {
                val type = when (f.role) { "notification" -> RingtoneManager.TYPE_NOTIFICATION; "alarm" -> RingtoneManager.TYPE_ALARM; else -> RingtoneManager.TYPE_RINGTONE }
                runCatching { RingtoneManager.setActualDefaultRingtoneUri(context, type, uri) }
            }
            remember(kind, f)
        }

        override fun abort() {
            runCatching { fd.close() }
            runCatching { cr.delete(uri, null, null) }
        }
    }

    private inner class Wallpaper(private val f: FileMeta) : DataSink.Incoming {
        private val file = File(context.cacheDir, "wallpaper-${f.id}.tmp")
        private val out = java.io.RandomAccessFile(file, "rw").apply { setLength(0) }
        private val stream = FileOutputStream(out.fd)

        override fun write(frame: SecureChannel.Frame) = frame.writeTo(stream)
        override fun content() = source(stream)
        override fun commit() {
            out.close()
            try {
                file.inputStream().use {
                    WallpaperManager.getInstance(context).setStream(it, null, true, if (f.role == "lock") WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM)
                }
                remember(Kinds.WALLPAPER, f)
            } finally {
                file.delete()
            }
        }
        override fun abort() { runCatching { out.close() }; file.delete() }
    }

    private fun source(out: FileOutputStream) = object : FileGuard.Source {
        // The same descriptor is open for reading too ("rw").
        private val channel = java.io.FileInputStream(out.fd).channel
        override val size: Long get() = channel.size()
        override fun read(position: Long, buffer: ByteArray): Int {
            val b = ByteBuffer.wrap(buffer)
            while (b.hasRemaining()) if (channel.read(b, position + b.position()) < 0) break
            return b.position()
        }
    }
}
