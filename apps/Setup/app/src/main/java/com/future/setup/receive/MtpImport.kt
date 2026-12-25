package com.future.setup.receive

import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.mtp.MtpObjectInfo
import com.future.setup.importers.FilesImporter
import com.future.transfer.protocol.FileGuard
import com.future.transfer.protocol.FileMeta
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.ReceiverSession
import com.future.transfer.protocol.Tally
import com.future.transfer.protocol.VCard
import org.json.JSONArray

/** Copies photos, videos, music and documents from the old phone's file access, and contact files (.vcf) as contacts. */
class MtpImport(private val device: MtpDevice, private val sink: PhoneSink, private val progress: Receiver.Progress, private val cancelled: () -> Boolean) {
    private class Found(val kind: String, val info: MtpObjectInfo, val folder: String)

    private val found = ArrayList<Found>()
    private val cards = ArrayList<MtpObjectInfo>()

    fun run() {
        for (storage in device.storageIds ?: IntArray(0)) scan(storage, ROOT, "", 0)
        if (cards.isNotEmpty()) {
            var tally = Tally()
            for (c in cards) {
                if (c.compressedSize > 50_000_000) continue
                val bytes = device.getObject(c.objectHandle, c.compressedSize) ?: continue
                VCard.contacts(String(bytes, Charsets.UTF_8)).chunked(100).forEach { tally += sink.addItems(Kinds.CONTACTS, JSONArray(it)) }
                progress.report(Kinds.CONTACTS, tally, 0)
            }
        }
        sink.onPlan(found.groupBy { it.kind }.map { (k, v) -> com.future.transfer.protocol.Part(k, v.size, v.sumOf { it.info.size() }) })
        for (kind in Kinds.FILES) {
            var tally = Tally()
            var bytes = 0L
            for (f in found) {
                if (f.kind != kind) continue
                if (cancelled()) return
                val one = copy(f)
                tally += one
                bytes += f.info.size()
                progress.report(kind, tally, bytes)
            }
        }
    }

    private fun MtpObjectInfo.size() = compressedSizeLong.coerceAtLeast(0)

    private fun scan(storage: Int, parent: Int, folder: String, depth: Int) {
        if (depth > 8 || cancelled()) return
        for (handle in device.getObjectHandles(storage, 0, parent) ?: return) {
            val info = device.getObjectInfo(handle) ?: continue
            val name = info.name ?: continue
            if (info.format == MtpConstants.FORMAT_ASSOCIATION) {
                // App caches and hidden folders hold thousands of thumbnails that nobody took.
                if (name.startsWith(".") || (depth == 0 && name.equals("Android", true)) || name.equals("cache", true) || name.contains("thumbnail", true)) continue
                scan(storage, handle, name, depth + 1)
            } else {
                if (name.startsWith(".")) continue
                if (FileGuard.extension(name) == "vcf") { cards += info; continue }
                val kind = KINDS.firstOrNull { FileGuard.nameAllowed(it, name) } ?: continue
                found += Found(kind, info, folder)
            }
        }
    }

    private fun copy(f: Found): Tally {
        val meta = FileMeta(f.info.objectHandle, FileGuard.safeName(f.info.name), f.info.size(), f.info.dateModified.let { if (it in 1..99_999_999_999L) it * 1000 else it }, "mtp", FileGuard.safeFolder(f.folder))
        if (sink.has(f.kind, meta)) return Tally(existing = 1)
        if (meta.size > sink.freeBytes() - ReceiverSession.RESERVE) return Tally(refused = 1)
        val out = try { sink.create(f.kind, meta) as FilesImporter.WithDescriptor } catch (e: Exception) { return Tally(failed = 1) }
        return try {
            when {
                !device.importFile(f.info.objectHandle, out.descriptor) -> { out.abort(); Tally(failed = 1) }
                !FileGuard.contentAllowed(f.kind, meta.name, out.content()) -> { out.abort(); Tally(refused = 1) }
                else -> { out.commit(); Tally(added = 1) }
            }
        } catch (e: Exception) {
            out.abort()
            Tally(failed = 1)
        }
    }

    private companion object {
        const val ROOT = -1
        val KINDS = listOf(Kinds.PHOTOS, Kinds.VIDEOS, Kinds.MUSIC, Kinds.DOCS)
    }
}
