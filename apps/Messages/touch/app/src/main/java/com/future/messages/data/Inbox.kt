package com.future.messages.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony.Sms
import com.future.messages.chat.ChatStore
import com.future.messages.chat.FutureChat
import com.future.messages.chat.SmsOut
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class Status { SENDING, SENT, DELIVERED, READ, FAILED }

data class Msg(
    val id: Long, val text: String, val time: Long, val mine: Boolean, val status: Status?, val viaChat: Boolean, val image: String?,
)

data class Chat(val threadId: Long, val address: String, val name: String, val last: Msg, val unread: Int)

data class Contact(val name: String, val phone: String)

/** קריאה וכתיבה של ההודעות למסכים. הכול חוסם - לקרוא מ-thread רקע. */
object Inbox {
    /** פולט בהתחלה ובכל שינוי בהודעות. */
    fun changes(context: Context): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        context.contentResolver.registerContentObserver(LocalMessages.uri(context), true, observer)
        trySend(Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    private const val COLUMNS = "_id, body, date, type, status, thread_id"

    fun chats(context: Context): List<Chat> {
        val db = LocalMessages.helper(context).readableDatabase
        return db.rawQuery(
            "SELECT s._id, s.body, s.date, s.type, s.status, s.thread_id, t.address, " +
                "(SELECT COUNT(*) FROM sms u WHERE u.thread_id = s.thread_id AND u.read = 0 AND u.type = 1) " +
                "FROM sms s JOIN threads t ON t._id = s.thread_id " +
                "WHERE s._id = (SELECT m._id FROM sms m WHERE m.thread_id = s.thread_id ORDER BY m.date DESC, m._id DESC LIMIT 1) ORDER BY s.date DESC", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val threadId = c.getLong(5)
                    val address = c.getString(6)
                    add(Chat(threadId, address, nameOf(context, address), message(c, ChatStore.get(context).infoForThread(threadId)), c.getInt(7)))
                }
            }
        }
    }

    fun messages(context: Context, threadId: Long): List<Msg> {
        val chat = ChatStore.get(context).infoForThread(threadId)
        return LocalMessages.helper(context).readableDatabase
            .rawQuery("SELECT $COLUMNS FROM sms WHERE thread_id = ? ORDER BY date, _id", arrayOf(threadId.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(message(c, chat)) } }
    }

    private fun message(c: android.database.Cursor, chat: Map<Long, ChatStore.Info>): Msg {
        val id = c.getLong(0)
        val type = c.getInt(3)
        val info = chat[id]
        val mine = type != Sms.MESSAGE_TYPE_INBOX
        return Msg(
            id = id,
            text = if (info?.imageOnly == true) "" else c.getString(1).orEmpty(),
            time = c.getLong(2),
            mine = mine,
            status = when {
                !mine -> null
                type == Sms.MESSAGE_TYPE_FAILED -> Status.FAILED
                type != Sms.MESSAGE_TYPE_SENT -> Status.SENDING
                info?.read == true -> Status.READ
                c.getInt(4) == Sms.STATUS_COMPLETE -> Status.DELIVERED
                else -> Status.SENT
            },
            viaChat = info != null,
            image = info?.imagePath,
        )
    }

    /** בצ'אט אם המספר מאומת ויש רשת, אחרת SMS - בדיוק כמו בטלפון FutureOS. */
    fun send(context: Context, address: String, text: String) {
        val values = ContentValues().apply {
            put(Sms.THREAD_ID, LocalMessages.threadIdFor(context, address))
            put(Sms.ADDRESS, address); put(Sms.BODY, text); put(Sms.DATE, System.currentTimeMillis())
            put(Sms.READ, 1); put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX)
        }
        val id = context.contentResolver.insert(LocalMessages.uri(context), values)?.let(ContentUris::parseId) ?: return
        val sms = { SmsOut.message(context, id, address, text) }
        if (!FutureChat.trySend(context, id, address, text, sms)) sms()
    }

    /** תמונה נשלחת רק בצ'אט: MMS הוא של אפליקציית ההודעות של הטלפון. */
    suspend fun sendImage(context: Context, address: String, caption: String, image: Uri, failed: () -> Unit) {
        if (!FutureChat.trySendImage(context, address, caption, image, failed)) failed()
    }

    fun retry(context: Context, address: String, message: Msg) {
        deleteMessage(context, message)
        send(context, address, message.text)
    }

    fun sendAsSms(context: Context, ask: FutureChat.SmsFallbackAsk) {
        update(context, ask.smsId) { put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX) }
        SmsOut.message(context, ask.smsId, ask.address, ask.text)
    }

    fun setSent(context: Context, id: Long, ok: Boolean) =
        update(context, id) { put(Sms.TYPE, if (ok) Sms.MESSAGE_TYPE_SENT else Sms.MESSAGE_TYPE_FAILED) }

    fun setDelivered(context: Context, id: Long) = update(context, id) { put(Sms.STATUS, Sms.STATUS_COMPLETE) }

    private fun update(context: Context, id: Long, block: ContentValues.() -> Unit) {
        context.contentResolver.update(ContentUris.withAppendedId(LocalMessages.uri(context), id), ContentValues().apply(block), null, null)
    }

    /** שורות שנשארו "בשליחה" כי האפליקציה נסגרה באמצע. */
    fun failStale(context: Context) {
        context.contentResolver.update(
            LocalMessages.uri(context), ContentValues().apply { put(Sms.TYPE, Sms.MESSAGE_TYPE_FAILED) },
            "type = ? AND date < ?", arrayOf(Sms.MESSAGE_TYPE_OUTBOX.toString(), (System.currentTimeMillis() - 120_000).toString()),
        )
    }

    fun markRead(context: Context, threadId: Long) {
        context.contentResolver.update(
            LocalMessages.uri(context), ContentValues().apply { put(Sms.READ, 1) }, "thread_id = ? AND read = 0", arrayOf(threadId.toString()),
        )
        FutureChat.onThreadRead(context, threadId)
    }

    fun deleteMessage(context: Context, message: Msg) {
        context.contentResolver.delete(ContentUris.withAppendedId(LocalMessages.uri(context), message.id), null, null)
        ChatStore.get(context).remove(message.id)
        message.image?.let { File(it).delete() }
    }

    fun deleteChat(context: Context, threadId: Long) {
        ChatStore.get(context).removeThread(threadId).forEach { File(it).delete() }
        context.contentResolver.delete(LocalMessages.uri(context), "thread_id = ?", arrayOf(threadId.toString()))
    }

    // ---- אנשי קשר (רק אם אישרו)

    private val names = ConcurrentHashMap<String, String>()

    fun contactsAllowed(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun forgetNames() = names.clear()

    fun nameOf(context: Context, address: String): String {
        if (!contactsAllowed(context)) return address
        return names.getOrPut(address) {
            runCatching {
                context.contentResolver.query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null,
                )?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: address
        }
    }

    fun contacts(context: Context): List<Contact> {
        if (!contactsAllowed(context)) return emptyList()
        val phone = ContactsContract.CommonDataKinds.Phone.NUMBER
        val name = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        return runCatching {
            context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(name, phone), null, null, "$name COLLATE LOCALIZED")
                ?.use { c -> buildList { while (c.moveToNext()) add(Contact(c.getString(0) ?: continue, c.getString(1) ?: continue)) } }
        }.getOrNull().orEmpty().distinctBy { it.name to it.phone.filter(Char::isDigit) }
    }
}
