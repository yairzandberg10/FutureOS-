package com.future.transfer.protocol

/**
 * The phone is closed: nothing that comes over the transfer may bring in an app. Every file is
 * checked twice, by name before it is accepted and by content after it arrived, whatever the old
 * phone claims it is. An APK renamed to .jpg, or glued to the end of a photo, doesn't pass.
 */
object FileGuard {
    private val IMAGE = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif", "dng")
    private val VIDEO = setOf("mp4", "m4v", "mov", "3gp", "3g2", "mkv", "webm", "avi", "mpg", "mpeg")
    private val AUDIO = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav", "amr", "mid", "midi", "m4r")
    private val OFFICE_ZIP = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp", "epub")
    private val DOCS = OFFICE_ZIP + setOf("pdf", "txt", "rtf", "doc", "xls", "ppt", "csv", "vcf", "ics")

    private val BY_KIND = mapOf(
        Kinds.PHOTOS to IMAGE,
        Kinds.WALLPAPER to IMAGE,
        Kinds.VIDEOS to VIDEO,
        Kinds.MUSIC to AUDIO,
        Kinds.SOUNDS to AUDIO,
        Kinds.DOCS to DOCS,
    )

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun nameAllowed(kind: String, name: String): Boolean = extension(name) in BY_KIND[kind].orEmpty()

    /** The file's own name with nothing in it that could point to another folder. */
    fun safeName(name: String): String {
        val last = name.replace('\\', '/').substringAfterLast('/')
        val clean = last.map { if (it.code < 32 || it.code == 127 || it in "<>:\"|?*") '_' else it }.joinToString("").trim(' ', '.')
        val ext = extension(clean)
        val base = if (ext.isEmpty()) clean else clean.dropLast(ext.length + 1)
        // 255 bytes is the file system's limit, and a Hebrew letter is two of them.
        return (base.ifEmpty { "file" }.take(100) + if (ext.isEmpty()) "" else ".$ext")
    }

    /** One folder level, for keeping albums. Empty = the kind's own folder. */
    fun safeFolder(folder: String): String {
        val f = safeName(folder.trimEnd('/')).take(60)
        return if (folder.isBlank() || f == "file") "" else f
    }

    /** Random access to a file that already arrived. */
    interface Source {
        val size: Long
        /** Fills [buffer] from [position]; returns how many bytes were read. */
        fun read(position: Long, buffer: ByteArray): Int
    }

    fun contentAllowed(kind: String, name: String, file: Source): Boolean {
        val head = ByteArray(minOf(file.size, 512L).toInt())
        file.read(0, head)
        if (isExecutable(head)) return false
        val ext = extension(name)
        val zip = zipEntries(file)
        if (zip != null && zip.any(::isAppEntry)) return false
        return when (ext) {
            in OFFICE_ZIP -> zip != null && head.startsWith("PK")
            in IMAGE -> isImage(head)
            in VIDEO -> isVideo(head)
            in AUDIO -> isAudio(head)
            "pdf" -> head.contains("%PDF")
            "doc", "xls", "ppt" -> head.startsWith(0xD0, 0xCF, 0x11, 0xE0) || head.startsWith("{\\rtf")
            "rtf" -> head.startsWith("{\\rtf")
            // Plain text: no zero bytes, unless it is UTF-16 (starts with a byte order mark)
            "txt", "csv", "vcf", "ics" -> head.startsWith(0xFF, 0xFE) || head.startsWith(0xFE, 0xFF) || head.none { it.toInt() == 0 }
            else -> false
        } && nameAllowed(kind, name) && (ext in OFFICE_ZIP || !head.startsWith("PK"))
    }

    private fun isExecutable(h: ByteArray) = h.startsWith("dex\n") || h.startsWith(0x7F, 'E'.code, 'L'.code, 'F'.code) || h.startsWith("MZ") || h.startsWith("#!/")

    private fun isAppEntry(name: String): Boolean {
        val n = name.lowercase()
        return n == "androidmanifest.xml" || n.endsWith("/androidmanifest.xml") ||
            listOf(".dex", ".apk", ".apks", ".apkm", ".xapk", ".aab", ".jar", ".so").any { n.endsWith(it) }
    }

    private fun isImage(h: ByteArray) = h.startsWith(0xFF, 0xD8, 0xFF) || h.startsWith(0x89, 'P'.code, 'N'.code, 'G'.code) ||
        h.startsWith("GIF8") || h.startsWith("BM") || h.startsWith("II*") || h.startsWith("MM") || riff(h, "WEBP") || isFtyp(h)

    private fun isVideo(h: ByteArray) = isFtyp(h) || h.startsWith(0x1A, 0x45, 0xDF, 0xA3) || riff(h, "AVI ") || h.startsWith(0, 0, 1, 0xBA) || h.startsWith(0, 0, 1, 0xB3)

    private fun isAudio(h: ByteArray) = h.startsWith("ID3") || (h.size > 1 && h[0] == 0xFF.toByte() && (h[1].toInt() and 0xE0) == 0xE0) ||
        isFtyp(h) || h.startsWith("OggS") || h.startsWith("fLaC") || riff(h, "WAVE") || h.startsWith("#!AMR") || h.startsWith("MThd") || h.startsWith("ADIF")

    /** MP4, MOV, M4A, HEIC, AVIF, 3GP: a box whose type is one of these comes first. */
    private fun isFtyp(h: ByteArray): Boolean {
        if (h.size < 8) return false
        val type = String(h, 4, 4, Charsets.ISO_8859_1)
        return type in setOf("ftyp", "moov", "mdat", "wide", "free", "skip")
    }

    private fun riff(h: ByteArray, format: String) = h.startsWith("RIFF") && h.size >= 12 && String(h, 8, 4, Charsets.ISO_8859_1) == format

    /**
     * The names inside a zip, or null when the file isn't one. Android finds the zip directory
     * from the end of the file, so that is where it is looked for here, in every kind of file.
     */
    fun zipEntries(file: Source): List<String>? {
        val tail = ByteArray(minOf(file.size, 22L + 65_535L).toInt())
        if (tail.size < 22) return null
        val tailStart = file.size - tail.size
        if (file.read(tailStart, tail) < tail.size) return null
        for (i in tail.size - 22 downTo 0) {
            if (tail[i] != 'P'.code.toByte() || tail[i + 1] != 'K'.code.toByte() || tail[i + 2].toInt() != 5 || tail[i + 3].toInt() != 6) continue
            if (i + 22 + u16(tail, i + 20) != tail.size) continue
            val size = u32(tail, i + 12)
            // Read back from the end record and not from the stored offset: bytes glued in front move the offset.
            val start = tailStart + i - size
            if (size > MAX_DIRECTORY || start < 0) return listOf("AndroidManifest.xml") // can't be checked, so not accepted
            val dir = ByteArray(size.toInt())
            if (file.read(start, dir) < dir.size) return listOf("AndroidManifest.xml")
            val names = ArrayList<String>()
            var p = 0
            while (p + 46 <= dir.size && u32(dir, p) == 0x02014b50L) {
                val n = u16(dir, p + 28)
                if (p + 46 + n > dir.size) break
                names += String(dir, p + 46, n, Charsets.UTF_8)
                p += 46 + n + u16(dir, p + 30) + u16(dir, p + 32)
            }
            // The directory must be read to its end, otherwise something in it is hidden.
            return if (p == dir.size) names else listOf("AndroidManifest.xml")
        }
        return null
    }

    private const val MAX_DIRECTORY = 16L * 1024 * 1024
    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, i: Int) = u16(b, i).toLong() or (u16(b, i + 2).toLong() shl 16)

    private fun ByteArray.startsWith(s: String) = startsWith(*s.map { it.code }.toIntArray())
    private fun ByteArray.startsWith(vararg v: Int) = size >= v.size && v.indices.all { this[it] == v[it].toByte() }
    private fun ByteArray.contains(s: String) = String(this, Charsets.ISO_8859_1).contains(s)
}
