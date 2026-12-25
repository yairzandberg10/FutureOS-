package com.future.setup.importers

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds as Kind
import android.util.Base64
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import org.json.JSONObject

/** Last nine digits: the same number with 0, +972 or 00972 in front is one number. */
internal fun numberKey(n: String): String = n.filter { it.isDigit() }.let { if (it.length >= 7) it.takeLast(9) else n.trim().lowercase() }

/**
 * Adds contacts that aren't here yet. A contact with the same name and only known numbers is skipped;
 * with a new number it is added beside the old one, and Android shows the two as one person.
 */
class ContactsImporter(private val context: Context) {
    private val known = HashMap<String, HashSet<String>>()

    init {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1),
            "${ContactsContract.Data.MIMETYPE} IN (?, ?)", arrayOf(Kind.StructuredName.CONTENT_ITEM_TYPE, Kind.Phone.CONTENT_ITEM_TYPE), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val numbers = known.getOrPut(nameKey(c.getString(0).orEmpty())) { HashSet() }
                if (c.getString(1) == Kind.Phone.CONTENT_ITEM_TYPE) c.getString(2)?.let { numbers += numberKey(it) }
            }
        }
    }

    private fun nameKey(n: String) = n.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun list(o: JSONObject, key: String): List<JSONObject> = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()

    fun add(items: JSONArray): Tally {
        var added = 0
        var existing = 0
        var failed = 0
        val ops = ArrayList<ContentProviderOperation>()
        var inBatch = 0
        var weight = 0
        fun flush() {
            if (ops.isEmpty()) return
            try {
                context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                added += inBatch
            } catch (e: Exception) {
                failed += inBatch
            }
            ops.clear(); inBatch = 0; weight = 0
        }
        for (i in 0 until items.length()) {
            val c = items.optJSONObject(i) ?: continue
            val phones = list(c, "phones").filter { it.optString("n").isNotBlank() }
            val name = c.optString("name").ifBlank { c.optString("org") }.ifBlank { list(c, "emails").firstOrNull()?.optString("a").orEmpty() }
            val numbers = phones.map { numberKey(it.optString("n")) }
            // A contact without a name is shown by its number, and is found by it too.
            val key = nameKey(name.ifBlank { phones.firstOrNull()?.optString("n").orEmpty() })
            if (key.isEmpty()) continue
            val mine = known[key]
            if (mine != null && mine.containsAll(numbers)) { existing++; continue }
            known.getOrPut(key) { HashSet() } += numbers

            val photo = c.optString("photo").takeIf { it.isNotEmpty() && it.length < 600_000 }?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
            // One call to the contacts database can't carry much more than half a megabyte.
            if (ops.size > 350 || weight + (photo?.size ?: 0) > 400_000) flush()
            build(ops, c, name, phones, photo)
            inBatch++
            weight += photo?.size ?: 0
        }
        flush()
        return Tally(added = added, existing = existing, failed = failed)
    }

    private fun build(ops: ArrayList<ContentProviderOperation>, c: JSONObject, name: String, phones: List<JSONObject>, photo: ByteArray?) {
        val back = ops.size
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .withValue(ContactsContract.RawContacts.STARRED, if (c.optBoolean("star")) 1 else 0)
            .build()
        fun row(mime: String, vararg values: Pair<String, Any?>) {
            val op = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                .withValue(ContactsContract.Data.MIMETYPE, mime)
            values.forEach { (k, v) -> op.withValue(k, v) }
            ops += op.build()
        }
        fun text(key: String) = c.optString(key).trim().takeIf { it.isNotEmpty() }?.take(4000)
        if (name.isNotBlank()) {
            val given = text("given")
            val family = text("family")
            if (given != null || family != null) row(
                Kind.StructuredName.CONTENT_ITEM_TYPE, Kind.StructuredName.DISPLAY_NAME to name,
                Kind.StructuredName.GIVEN_NAME to given, Kind.StructuredName.FAMILY_NAME to family, Kind.StructuredName.MIDDLE_NAME to text("middle"),
                Kind.StructuredName.PREFIX to text("prefix"), Kind.StructuredName.SUFFIX to text("suffix"),
            ) else row(Kind.StructuredName.CONTENT_ITEM_TYPE, Kind.StructuredName.DISPLAY_NAME to name)
        }
        for (p in phones) {
            val type = when (p.optString("t")) {
                "mobile" -> Kind.Phone.TYPE_MOBILE; "home" -> Kind.Phone.TYPE_HOME; "work" -> Kind.Phone.TYPE_WORK
                "main" -> Kind.Phone.TYPE_MAIN; "fax" -> Kind.Phone.TYPE_FAX_WORK; else -> Kind.Phone.TYPE_OTHER
            }
            val label = p.optString("l").trim()
            if (type == Kind.Phone.TYPE_OTHER && label.isNotEmpty()) row(Kind.Phone.CONTENT_ITEM_TYPE, Kind.Phone.NUMBER to p.optString("n"), Kind.Phone.TYPE to Kind.Phone.TYPE_CUSTOM, Kind.Phone.LABEL to label.take(60))
            else row(Kind.Phone.CONTENT_ITEM_TYPE, Kind.Phone.NUMBER to p.optString("n"), Kind.Phone.TYPE to type)
        }
        fun simple(t: String) = when (t) { "home" -> 1; "work" -> 2; else -> 3 }
        list(c, "emails").filter { it.optString("a").isNotBlank() }.forEach { row(Kind.Email.CONTENT_ITEM_TYPE, Kind.Email.ADDRESS to it.optString("a"), Kind.Email.TYPE to simple(it.optString("t"))) }
        list(c, "addr").filter { it.optString("s").isNotBlank() }.forEach { row(Kind.StructuredPostal.CONTENT_ITEM_TYPE, Kind.StructuredPostal.FORMATTED_ADDRESS to it.optString("s"), Kind.StructuredPostal.TYPE to simple(it.optString("t"))) }
        list(c, "urls").filter { it.optString("u").isNotBlank() }.forEach { row(Kind.Website.CONTENT_ITEM_TYPE, Kind.Website.URL to it.optString("u")) }
        if (text("org") != null || text("title") != null) row(Kind.Organization.CONTENT_ITEM_TYPE, Kind.Organization.COMPANY to text("org"), Kind.Organization.TITLE to text("title"))
        text("note")?.let { row(Kind.Note.CONTENT_ITEM_TYPE, Kind.Note.NOTE to it) }
        text("nick")?.let { row(Kind.Nickname.CONTENT_ITEM_TYPE, Kind.Nickname.NAME to it) }
        text("bday")?.let { row(Kind.Event.CONTENT_ITEM_TYPE, Kind.Event.START_DATE to it, Kind.Event.TYPE to Kind.Event.TYPE_BIRTHDAY) }
        if (photo != null) row(Kind.Photo.CONTENT_ITEM_TYPE, Kind.Photo.PHOTO to photo)
    }
}
