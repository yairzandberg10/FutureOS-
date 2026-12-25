package com.future.messages.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.UriMatcher
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.Telephony.Sms
import com.future.messages.chat.FutureChat

/**
 * ההודעות של הגרסה הזו, באותו מבנה של content://sms (אותן עמודות), כדי שהקוד המשותף של
 * הצ'אט יעבוד בלי לדעת על זה. ב-content://sms עצמו רק אפליקציית ה-SMS של הטלפון יכולה לכתוב,
 * והגרסה הזו לא מחליפה אותה.
 */
class LocalMessages : ContentProvider() {
    private lateinit var db: SQLiteOpenHelper
    private lateinit var matcher: UriMatcher

    override fun onCreate(): Boolean {
        db = helper(context!!)
        matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI("${context!!.packageName}.messages", "sms", ALL)
            addURI("${context!!.packageName}.messages", "sms/#", ONE)
        }
        return true
    }

    private fun where(uri: Uri, selection: String?): String? = when (matcher.match(uri)) {
        ONE -> "_id = ${ContentUris.parseId(uri)}" + (selection?.let { " AND ($it)" } ?: "")
        ALL -> selection
        else -> throw IllegalArgumentException("Unknown uri $uri")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor =
        db.readableDatabase.query("sms", projection, where(uri, selection), args, null, null, order)
            .apply { setNotificationUri(context!!.contentResolver, uri(context!!)) }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val row = ContentValues(values)
        if (row.getAsLong(Sms.THREAD_ID) == null) {
            row.put(Sms.THREAD_ID, threadIdFor(context!!, row.getAsString(Sms.ADDRESS) ?: return null))
        }
        val id = db.writableDatabase.insert("sms", null, row)
        if (id < 0) return null
        changed()
        return ContentUris.withAppendedId(uri(context!!), id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int =
        db.writableDatabase.update("sms", values, where(uri, selection), args).also { if (it > 0) changed() }

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int =
        db.writableDatabase.delete("sms", where(uri, selection), args).also { if (it > 0) changed() }

    private fun changed() = context!!.contentResolver.notifyChange(uri(context!!), null)

    override fun getType(uri: Uri): String? = null

    private class Helper(context: Context) : SQLiteOpenHelper(context, "messages.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE threads (_id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT NOT NULL UNIQUE)")
            db.execSQL(
                "CREATE TABLE sms (_id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER NOT NULL, address TEXT NOT NULL, " +
                    "body TEXT, date INTEGER NOT NULL DEFAULT 0, date_sent INTEGER NOT NULL DEFAULT 0, read INTEGER NOT NULL DEFAULT 0, " +
                    "type INTEGER NOT NULL DEFAULT 1, status INTEGER NOT NULL DEFAULT -1)"
            )
            db.execSQL("CREATE INDEX sms_thread ON sms(thread_id, date)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    companion object {
        private const val ALL = 1
        private const val ONE = 2

        @Volatile private var helper: SQLiteOpenHelper? = null
        internal fun helper(context: Context): SQLiteOpenHelper = helper ?: synchronized(this) {
            helper ?: Helper(context.applicationContext).also { helper = it }
        }

        fun uri(context: Context): Uri = Uri.parse("content://${context.packageName}.messages/sms")

        /** שיחה אחת לכל מספר, גם כשהוא נכתב פעם 050 ופעם 972+. */
        fun threadIdFor(context: Context, address: String): Long {
            val key = FutureChat.e164(context, address) ?: address.trim()
            val db = helper(context).writableDatabase
            db.insertWithOnConflict("threads", null, ContentValues().apply { put("address", key) }, SQLiteDatabase.CONFLICT_IGNORE)
            return db.rawQuery("SELECT _id FROM threads WHERE address = ?", arrayOf(key)).use { it.moveToFirst(); it.getLong(0) }
        }
    }
}
