package com.future.settings.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.future.settings.BuildConfig
import com.future.settings.futureserver.FutureServerRegistration
import com.future.settings.update.UpdatePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * גיבוי Future+: מחזיק את קוד השחזור, מעלה גיבוי מוצפן לשרת FutureOS ומשחזר ממנו.
 *
 * קוד השחזור נשמר בטלפון מוצפן במפתח של Android Keystore (שלא יוצא מהחומרה), כדי שהגיבוי
 * הלילי ירוץ בלי להקליד אותו. השרת לא מקבל אף פעם את הקוד או את מפתח ההצפנה.
 */
object BackupRepository {
    private const val PREFS = "future_backup"
    private const val KEY_WRAPPED_CODE = "code"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_RESULT = "last_result"
    private const val KEY_LAST_COUNTS = "last_counts"
    private const val KEYSTORE_ALIAS = "future_backup_code"
    private const val TIMEOUT_MS = 30_000
    private const val MAX_DOWNLOAD = 8 * 1024 * 1024

    sealed interface Result {
        data class Ok(val counts: BackupData.Counts) : Result
        data object NotConfigured : Result
        data object NotRegistered : Result
        data object NoCode : Result
        data object WrongCode : Result
        data object NotFound : Result
        data object TooLarge : Result
        data object Failed : Result
    }

    data class Version(val version: Int, val size: Long, val createdAt: Long)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isConfigured(): Boolean = FutureServerRegistration.resolvedBaseUrl() != null

    fun isEnabled(context: Context): Boolean = prefs(context).contains(KEY_WRAPPED_CODE)

    fun lastSuccess(context: Context): Long = prefs(context).getLong(KEY_LAST_OK, 0L)
    fun lastFailed(context: Context): Boolean = prefs(context).getString(KEY_LAST_RESULT, "") == "failed"
    fun lastCounts(context: Context): String = prefs(context).getString(KEY_LAST_COUNTS, "") ?: ""

    /** מפעיל גיבוי עם קוד חדש ומחזיר אותו להצגה. הקוד הישן, אם היה, נמחק מהטלפון. */
    fun enable(context: Context): String {
        val code = BackupCrypto.newCode()
        saveCode(context, code)
        BackupJob.schedule(context)
        return code
    }

    /** מפעיל גיבוי עם קוד קיים (אחרי שחזור בטלפון חדש), כדי שהגיבויים ימשיכו לאותו מקום. */
    fun adoptCode(context: Context, code: String): Boolean {
        val clean = BackupCrypto.normalize(code) ?: return false
        saveCode(context, BackupCrypto.format(clean))
        BackupJob.schedule(context)
        return true
    }

    fun currentCode(context: Context): String? {
        val wrapped = prefs(context).getString(KEY_WRAPPED_CODE, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(wrapped, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, bytes, 0, 12))
            String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.US_ASCII)
        }.getOrNull()
    }

    /** מכבה את הגיבוי בטלפון הזה. הגיבויים בשרת נשארים, ונמחקים רק ב-[deleteFromServer]. */
    fun disable(context: Context) {
        prefs(context).edit().clear().apply()
        BackupJob.cancel(context)
    }

    private fun saveCode(context: Context, code: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val wrapped = cipher.iv + cipher.doFinal(code.toByteArray(Charsets.US_ASCII))
        prefs(context).edit().putString(KEY_WRAPPED_CODE, Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit()
    }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEYSTORE_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    // ---------- גיבוי ----------

    suspend fun backupNow(context: Context): Result = withContext(Dispatchers.IO) {
        val result = runBackup(context)
        val p = prefs(context).edit().putString(KEY_LAST_RESULT, if (result is Result.Ok) "ok" else "failed")
        if (result is Result.Ok) {
            p.putLong(KEY_LAST_OK, System.currentTimeMillis()).putString(KEY_LAST_COUNTS, describe(result.counts))
        }
        p.apply()
        result
    }

    private fun runBackup(context: Context): Result {
        val base = FutureServerRegistration.resolvedBaseUrl() ?: return Result.NotConfigured
        val creds = FutureServerRegistration.loadCredentials(context)
        if (creds == null) {
            FutureServerRegistration.registerInBackgroundIfNeeded(context)
            return Result.NotRegistered
        }
        val keys = currentCode(context)?.let { BackupCrypto.keys(it) } ?: return Result.NoCode
        val (json, counts) = BackupData.collect(context)
        val blob = BackupCrypto.seal(json.toString().toByteArray(Charsets.UTF_8), keys)
        if (blob.size > MAX_DOWNLOAD) return Result.TooLarge
        val status = request(
            "$base/backup/${keys.id}", "PUT", creds, keys,
            body = blob, extraHeaders = mapOf("X-Backup-Sha256" to BackupCrypto.sha256Hex(blob)),
        )?.first ?: return Result.Failed
        return when (status) {
            in 200..299 -> Result.Ok(counts)
            401 -> Result.WrongCode
            413 -> Result.TooLarge
            else -> Result.Failed
        }
    }

    // ---------- שחזור ----------

    /** הגרסאות ששמורות בשרת לקוד הזה, מהחדשה לישנה. */
    suspend fun versions(context: Context, code: String): Pair<Result, List<Version>> = withContext(Dispatchers.IO) {
        val base = FutureServerRegistration.resolvedBaseUrl() ?: return@withContext Result.NotConfigured to emptyList()
        val creds = FutureServerRegistration.loadCredentials(context)
            ?: return@withContext Result.NotRegistered.also { FutureServerRegistration.registerInBackgroundIfNeeded(context) } to emptyList()
        val keys = BackupCrypto.keys(code) ?: return@withContext Result.WrongCode to emptyList()
        val (status, body) = request("$base/backup/${keys.id}", "GET", creds, keys) ?: return@withContext Result.Failed to emptyList()
        when (status) {
            200 -> runCatching {
                val arr = JSONObject(String(body, Charsets.UTF_8)).getJSONArray("backups")
                Result.Ok(BackupData.Counts(emptyMap(), emptyList())) to (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    Version(o.getInt("version"), o.getLong("size"), o.getLong("created_at"))
                }
            }.getOrElse { Result.Failed to emptyList() }
            // 404: אין גיבוי לקוד הזה. 401: הקוד נכון בצורה אבל לא שלו (לא אמור לקרות)
            404 -> Result.NotFound to emptyList()
            401 -> Result.WrongCode to emptyList()
            else -> Result.Failed to emptyList()
        }
    }

    suspend fun restore(context: Context, code: String, version: Int): Result = withContext(Dispatchers.IO) {
        val base = FutureServerRegistration.resolvedBaseUrl() ?: return@withContext Result.NotConfigured
        val creds = FutureServerRegistration.loadCredentials(context) ?: return@withContext Result.NotRegistered
        val keys = BackupCrypto.keys(code) ?: return@withContext Result.WrongCode
        val (status, blob) = request("$base/backup/${keys.id}/$version", "GET", creds, keys) ?: return@withContext Result.Failed
        if (status == 404) return@withContext Result.NotFound
        if (status !in 200..299) return@withContext Result.Failed
        val plain = BackupCrypto.open(blob, keys) ?: return@withContext Result.WrongCode
        val root = runCatching { JSONObject(String(plain, Charsets.UTF_8)) }.getOrNull() ?: return@withContext Result.Failed
        if (root.optInt("v") != BackupData.FORMAT) return@withContext Result.Failed
        val counts = BackupData.restore(context, root)
        // מכאן הטלפון הזה ממשיך לגבות לאותו קוד
        if (!isEnabled(context)) adoptCode(context, code)
        Result.Ok(counts)
    }

    /** מוחק את כל הגיבויים של הקוד מהשרת. */
    suspend fun deleteFromServer(context: Context, code: String): Boolean = withContext(Dispatchers.IO) {
        val base = FutureServerRegistration.resolvedBaseUrl() ?: return@withContext false
        val creds = FutureServerRegistration.loadCredentials(context) ?: return@withContext false
        val keys = BackupCrypto.keys(code) ?: return@withContext false
        val status = request("$base/backup/${keys.id}", "DELETE", creds, keys)?.first
        status == 204 || status == 404
    }

    fun describe(counts: BackupData.Counts): String {
        val names = mapOf("contacts" to "אנשי קשר", "sms" to "הודעות", "calls" to "שיחות", "events" to "אירועים", "settings" to "הגדרות")
        return counts.parts.entries.joinToString(" · ") { (k, v) -> "$v ${names[k] ?: k}" }
    }

    // ---------- רשת ----------

    private fun request(
        url: String,
        method: String,
        creds: Pair<String, String>,
        keys: BackupCrypto.Keys,
        body: ByteArray? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Pair<Int, ByteArray>? = try {
        if (!UpdatePolicy.transportAllowed(url, BuildConfig.DEBUG)) null
        else {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Authorization", "Bearer ${creds.second}")
                setRequestProperty("X-Device-Id", creds.first)
                setRequestProperty("X-Backup-Auth", keys.auth)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/octet-stream")
                    setFixedLengthStreamingMode(body.size)
                    outputStream.use { it.write(body) }
                }
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val bytes = stream?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_DOWNLOAD) throw IllegalStateException("too large")
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
                code to bytes
            } finally {
                conn.disconnect()
            }
        }
    } catch (e: Exception) {
        null
    }
}
