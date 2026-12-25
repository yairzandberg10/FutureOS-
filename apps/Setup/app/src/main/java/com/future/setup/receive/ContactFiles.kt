package com.future.setup.receive

import android.content.Context
import android.os.Environment
import android.provider.SimPhonebookContract.ElementaryFiles
import android.provider.SimPhonebookContract.SimRecords
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.Tally
import com.future.transfer.protocol.VCard
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The two oldest ways: contacts that were copied to the SIM, and contact cards the old phone sent over Bluetooth. */
object ContactFiles {
    fun fromSim(context: Context, sink: PhoneSink, progress: Receiver.Progress) {
        val books = ArrayList<Pair<Int, Int>>()
        context.contentResolver.query(ElementaryFiles.CONTENT_URI, arrayOf(ElementaryFiles.SUBSCRIPTION_ID, ElementaryFiles.EF_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getInt(1) == ElementaryFiles.EF_ADN) books += c.getInt(0) to c.getInt(1)
        }
        val contacts = ArrayList<JSONObject>()
        for ((sim, type) in books) {
            context.contentResolver.query(SimRecords.getContentUri(sim, type), arrayOf(SimRecords.NAME, SimRecords.PHONE_NUMBER), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val number = c.getString(1).orEmpty()
                    if (number.isBlank()) continue
                    contacts += JSONObject().put("name", c.getString(0).orEmpty())
                        .put("phones", JSONArray().put(JSONObject().put("n", number).put("t", "mobile").put("l", "")))
                }
            }
        }
        add(contacts, sink, progress)
    }

    /** Contact cards in the places a received file lands. */
    fun find(): List<File> {
        val root = Environment.getExternalStorageDirectory()
        val places = listOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), File(root, "bluetooth"), File(root, "Bluetooth"), File(root, "Documents"))
        return (places.flatMap { d -> d.walkTopDown().maxDepth(3).filter { it.isFile }.take(5000).toList() } + root.listFiles { f -> f.isFile }.orEmpty())
            .filter { it.extension.equals("vcf", true) && it.length() in 1..50_000_000 }.distinctBy { it.canonicalPath }
    }

    fun fromFiles(sink: PhoneSink, progress: Receiver.Progress) =
        add(find().flatMap { f -> runCatching { VCard.contacts(f.readText()) }.getOrDefault(emptyList()) }, sink, progress)

    private fun add(contacts: List<JSONObject>, sink: PhoneSink, progress: Receiver.Progress) {
        var tally = Tally()
        contacts.chunked(100).forEach {
            tally += sink.addItems(Kinds.CONTACTS, JSONArray(it))
            progress.report(Kinds.CONTACTS, tally, 0)
        }
    }
}
