package com.future.setup

import android.content.Context
import com.future.sharednav.i18n.Tr
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Setup's own texts. Hebrew is the source, like everywhere in the suite (sharednav i18n/Tr.kt); the
 * translations are in assets/setup_i18n and not in the shared tables, because only this app uses them.
 */
object Strings {
    private val tables = ConcurrentHashMap<String, Map<String, String>>()
    private lateinit var app: Context

    fun init(context: Context) { app = context.applicationContext }

    fun get(he: String): String {
        val lang = Tr.language
        if (lang == "he") return he
        val table = tables.getOrPut(lang) {
            runCatching {
                val json = JSONObject(app.assets.open("setup_i18n/$lang.json").bufferedReader().use { it.readText() })
                json.keys().asSequence().associateWith { json.getString(it) }
            }.getOrDefault(emptyMap())
        }
        return table[he] ?: Tr.t(he)
    }
}

fun s(he: String, vararg args: Any?): String {
    var out = Strings.get(he)
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a.toString()) }
    return out
}
