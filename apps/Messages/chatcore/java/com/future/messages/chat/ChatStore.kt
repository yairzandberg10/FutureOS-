package com.future.messages.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * מצב מקומי של הצ'אט. ההודעות עצמן נשמרות כשורות רגילות ב-content://sms,
 * ולכן הן מופיעות בשיחות, בחיפוש ובגיבוי כמו כל הודעה. כאן נשמרים רק הנתונים
 * שספק ה-SMS לא יודע להחזיק: מזהה ההודעה בצ'אט, מצב "נקרא", נתיב התמונה,
 * וספר הכתובות של מי שרשום לצ'אט, כולל המפתחות המוצמדים שלו (TOFU).
 */
internal class ChatStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "chat.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE messages (
                sms_id INTEGER PRIMARY KEY,
                msg_id TEXT NOT NULL,
                phone TEXT NOT NULL,
                thread_id INTEGER NOT NULL DEFAULT 0,
                incoming INTEGER NOT NULL,
                read_receipt_pending INTEGER NOT NULL DEFAULT 0,
                read INTEGER NOT NULL DEFAULT 0,
                image_path TEXT,
                image_only INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX messages_msg ON messages(msg_id, incoming)")
        db.execSQL(
            """CREATE TABLE peers (
                phone TEXT PRIMARY KEY,
                uid TEXT,
                agree_key TEXT,
                sign_key TEXT,
                checked_at INTEGER NOT NULL
            )"""
        )
        createHandshakeTables(db)
        createWakeTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createHandshakeTables(db)
            // v1 זיהה אנשי קשר לפי המספר שבחשבון Firebase. עכשיו רק לחיצת יד ב-SMS
            // מוכיחה מספר, אז מה שנשמר קודם לא נחשב מאומת.
            db.delete("peers", null, null)
        }
        if (oldVersion < 3) createWakeTables(db)
    }

    /**
     * השכמה (ChatWake): wake - הכתובת שאיש קשר מסר לנו, ו-wake_sent - למי כבר מסרנו את שלנו.
     */
    private fun createWakeTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS wake (uid TEXT PRIMARY KEY, token TEXT NOT NULL, private_key TEXT NOT NULL, public_key TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS wake_sent (uid TEXT PRIMARY KEY, token TEXT NOT NULL)")
    }

    /**
     * לחיצת יד ב-SMS (FutureChat):
     *  hs_out - שלחנו "שלום" למספר הזה עם nonce, ומחכים לתשובה שמחזירה אותו.
     *  hs_in  - קיבלנו "שלום" מהמספר הזה וענינו עם nonce משלנו. השולח מאומת רק
     *           כשהוא מחזיר את ה-nonce שלנו בהודעת צ'אט חתומה.
     */
    private fun createHandshakeTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS hs_out (phone TEXT PRIMARY KEY, nonce TEXT NOT NULL, sent_at INTEGER NOT NULL)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS hs_in (
                phone TEXT PRIMARY KEY,
                nonce TEXT NOT NULL,
                uid TEXT NOT NULL,
                agree_key TEXT NOT NULL,
                sign_key TEXT NOT NULL,
                at INTEGER NOT NULL
            )"""
        )
    }

    // ---------------------------------------------------------------- הודעות

    class Info(val read: Boolean, val imagePath: String?, val imageOnly: Boolean)

    fun putOutgoing(smsId: Long, msgId: String, phone: String, threadId: Long, imagePath: String? = null, imageOnly: Boolean = false) =
        put(smsId, msgId, phone, threadId, incoming = false, readPending = false, imagePath, imageOnly)

    fun putIncoming(smsId: Long, msgId: String, phone: String, threadId: Long, imagePath: String?, imageOnly: Boolean) =
        put(smsId, msgId, phone, threadId, incoming = true, readPending = true, imagePath, imageOnly)

    private fun put(
        smsId: Long, msgId: String, phone: String, threadId: Long, incoming: Boolean,
        readPending: Boolean, imagePath: String?, imageOnly: Boolean,
    ) {
        writableDatabase.insertWithOnConflict("messages", null, ContentValues().apply {
            put("sms_id", smsId); put("msg_id", msgId); put("phone", phone); put("thread_id", threadId)
            put("incoming", if (incoming) 1 else 0); put("read_receipt_pending", if (readPending) 1 else 0)
            put("image_path", imagePath); put("image_only", if (imageOnly) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun hasIncoming(msgId: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM messages WHERE msg_id = ? AND incoming = 1", arrayOf(msgId)).use { it.moveToFirst() }

    /** מזהה שורת ה-SMS של הודעה יוצאת - רק אם היא נשלחה לאותו מספר (קבלה
     * ממספר אחר על אותו מזהה נדחית). */
    fun outgoingSmsId(msgId: String, phone: String): Long? =
        readableDatabase.rawQuery("SELECT sms_id FROM messages WHERE msg_id = ? AND incoming = 0 AND phone = ?", arrayOf(msgId, phone))
            .use { if (it.moveToFirst()) it.getLong(0) else null }

    fun markRead(smsId: Long) {
        writableDatabase.update("messages", ContentValues().apply { put("read", 1) }, "sms_id = ?", arrayOf(smsId.toString()))
    }

    fun remove(smsId: Long) {
        writableDatabase.delete("messages", "sms_id = ?", arrayOf(smsId.toString()))
    }

    /** נתיב התמונה המפוענחת של הודעה אחת (אם יש). */
    fun imagePathFor(smsId: Long): String? =
        readableDatabase.rawQuery("SELECT image_path FROM messages WHERE sms_id = ?", arrayOf(smsId.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null }

    /** מנקה את כל שורות הצ'אט של שיחה שנמחקה, ומחזיר את נתיבי התמונות שלהן למחיקה מהדיסק. */
    fun removeThread(threadId: Long): List<String> {
        val paths = readableDatabase.rawQuery("SELECT image_path FROM messages WHERE thread_id = ? AND image_path IS NOT NULL", arrayOf(threadId.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        writableDatabase.delete("messages", "thread_id = ?", arrayOf(threadId.toString()))
        return paths
    }

    /** הודעות נכנסות בשיחה שעוד לא נשלח עליהן אישור קריאה: טלפון → מזהים. */
    fun takeReadPending(threadId: Long): Map<String, List<String>> {
        val result = readableDatabase.rawQuery(
            "SELECT phone, msg_id FROM messages WHERE thread_id = ? AND incoming = 1 AND read_receipt_pending = 1",
            arrayOf(threadId.toString())
        ).use { c ->
            val map = HashMap<String, MutableList<String>>()
            while (c.moveToNext()) map.getOrPut(c.getString(0)) { mutableListOf() }.add(c.getString(1))
            map
        }
        if (result.isNotEmpty()) {
            writableDatabase.update("messages", ContentValues().apply { put("read_receipt_pending", 0) },
                "thread_id = ? AND incoming = 1", arrayOf(threadId.toString()))
        }
        return result
    }

    fun infoForThread(threadId: Long): Map<Long, Info> =
        readableDatabase.rawQuery("SELECT sms_id, read, image_path, image_only FROM messages WHERE thread_id = ?", arrayOf(threadId.toString()))
            .use { c -> buildMap { while (c.moveToNext()) put(c.getLong(0), Info(c.getInt(1) == 1, c.getString(2), c.getInt(3) == 1)) } }

    // ---------------------------------------------------------------- רשומים

    class Peer(val phone: String, val uid: String?, val agreeKey: String?, val signKey: String?, val checkedAt: Long) {
        val registered get() = uid != null && agreeKey != null && signKey != null
    }

    fun peer(phone: String): Peer? =
        readableDatabase.rawQuery("SELECT uid, agree_key, sign_key, checked_at FROM peers WHERE phone = ?", arrayOf(phone)).use {
            if (it.moveToFirst()) Peer(phone, it.getString(0), it.getString(1), it.getString(2), it.getLong(3)) else null
        }

    fun peerByUid(uid: String): Peer? =
        readableDatabase.rawQuery("SELECT phone, agree_key, sign_key, checked_at FROM peers WHERE uid = ?", arrayOf(uid)).use {
            if (it.moveToFirst()) Peer(it.getString(0), uid, it.getString(1), it.getString(2), it.getLong(3)) else null
        }

    fun putPeer(phone: String, uid: String?, agreeKey: String?, signKey: String?) {
        writableDatabase.insertWithOnConflict("peers", null, ContentValues().apply {
            put("phone", phone); put("uid", uid); put("agree_key", agreeKey); put("sign_key", signKey)
            put("checked_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearAll() {
        writableDatabase.delete("peers", null, null)
        writableDatabase.delete("hs_out", null, null)
        writableDatabase.delete("hs_in", null, null)
        writableDatabase.delete("wake", null, null)
        writableDatabase.delete("wake_sent", null, null)
    }

    fun removePeer(phone: String) {
        writableDatabase.delete("peers", "phone = ?", arrayOf(phone))
    }

    // ---------------------------------------------------------------- השכמה

    fun putWake(uid: String, address: ChatWake.Address) {
        writableDatabase.insertWithOnConflict("wake", null, ContentValues().apply {
            put("uid", uid); put("token", address.token); put("private_key", address.privateKey); put("public_key", address.publicKey)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun wake(uid: String): ChatWake.Address? =
        readableDatabase.rawQuery("SELECT token, private_key, public_key FROM wake WHERE uid = ?", arrayOf(uid)).use {
            if (it.moveToFirst()) ChatWake.Address(it.getString(0), it.getString(1), it.getString(2)) else null
        }

    fun removeWake(uid: String) {
        writableDatabase.delete("wake", "uid = ?", arrayOf(uid))
    }

    /** אנשי קשר מאומתים שעוד לא קיבלו את כתובת ההשכמה הנוכחית שלנו. */
    fun peersWithoutMyWake(token: String): List<Peer> =
        readableDatabase.rawQuery(
            "SELECT phone, uid, agree_key, sign_key, checked_at FROM peers WHERE uid IS NOT NULL AND agree_key IS NOT NULL AND sign_key IS NOT NULL " +
                "AND uid NOT IN (SELECT uid FROM wake_sent WHERE token = ?)", arrayOf(token)
        ).use { c -> buildList { while (c.moveToNext()) add(Peer(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4))) } }

    fun markMyWakeSent(uid: String, token: String) {
        writableDatabase.insertWithOnConflict("wake_sent", null, ContentValues().apply { put("uid", uid); put("token", token) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------------------------------------------------------------- לחיצת יד

    /** מתי נשלח "שלום" אחרון למספר (0 = אף פעם). */
    fun handshakeSentAt(phone: String): Long =
        readableDatabase.rawQuery("SELECT sent_at FROM hs_out WHERE phone = ?", arrayOf(phone)).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun putHandshakeOut(phone: String, nonce: String) {
        writableDatabase.insertWithOnConflict("hs_out", null, ContentValues().apply {
            put("phone", phone); put("nonce", nonce); put("sent_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun handshakeOutNonce(phone: String): String? =
        readableDatabase.rawQuery("SELECT nonce FROM hs_out WHERE phone = ?", arrayOf(phone)).use { if (it.moveToFirst()) it.getString(0) else null }

    /** המספר שאליו שלחנו את ה-nonce הזה (ורק הוא), או null. */
    fun handshakeOutPhone(nonce: String): String? =
        readableDatabase.rawQuery("SELECT phone FROM hs_out WHERE nonce = ?", arrayOf(nonce)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun removeHandshakeOut(phone: String) {
        writableDatabase.delete("hs_out", "phone = ?", arrayOf(phone))
    }

    class Incoming(val phone: String, val nonce: String, val uid: String, val agreeKey: String, val signKey: String)

    fun putHandshakeIn(h: Incoming) {
        writableDatabase.insertWithOnConflict("hs_in", null, ContentValues().apply {
            put("phone", h.phone); put("nonce", h.nonce); put("uid", h.uid)
            put("agree_key", h.agreeKey); put("sign_key", h.signKey); put("at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun handshakeInByUid(uid: String): Incoming? =
        readableDatabase.rawQuery("SELECT phone, nonce, agree_key, sign_key FROM hs_in WHERE uid = ?", arrayOf(uid)).use {
            if (it.moveToFirst()) Incoming(it.getString(0), it.getString(1), uid, it.getString(2), it.getString(3)) else null
        }

    fun removeHandshakeIn(phone: String) {
        writableDatabase.delete("hs_in", "phone = ?", arrayOf(phone))
    }

    companion object {
        @Volatile private var instance: ChatStore? = null
        fun get(context: Context): ChatStore = instance ?: synchronized(this) {
            instance ?: ChatStore(context).also { instance = it }
        }
    }
}
