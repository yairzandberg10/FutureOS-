package com.future.transfer.protocol

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * Reads vCard 2.1/3.0/4.0 (contacts sent over Bluetooth, a .vcf file, a Nokia backup) into the
 * same records the companion apps send, and call-history cards (X-IRMC-CALL-DATETIME) too.
 */
object VCard {
    private class Line(val name: String, val params: List<String>, val value: String) {
        fun has(p: String) = params.any { it == p || it.substringAfter('=') == p || it.substringAfter('=').split(',').any { v -> v.trim('"') == p } }
    }

    fun parse(text: String): List<JSONObject> {
        val cards = ArrayList<JSONObject>()
        var current: MutableList<Line>? = null
        for (raw in unfold(text)) {
            val line = split(raw) ?: continue
            when {
                line.name == "BEGIN" && line.value.equals("VCARD", true) -> current = ArrayList()
                line.name == "END" && line.value.equals("VCARD", true) -> { current?.let { cards += contact(it) }; current = null }
                else -> current?.add(line)
            }
        }
        return cards
    }

    fun contacts(text: String): List<JSONObject> =
        parse(text).filter { it.optString("name").isNotBlank() || it.getJSONArray("phones").length() > 0 }

    /** [type] = in/out/miss, from the phone book the card came from (ich/och/mch). */
    fun calls(text: String, type: String): List<JSONObject> = parse(text).mapNotNull { c ->
        val number = c.getJSONArray("phones").optJSONObject(0)?.optString("n").orEmpty()
        val time = c.optLong("callTime", 0)
        if (number.isEmpty() || time == 0L) null
        else JSONObject().put("n", number).put("d", time).put("s", 0).put("t", type).put("name", c.optString("name"))
    }

    private fun unfold(text: String): List<String> {
        val out = ArrayList<String>()
        for (l in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val last = out.lastOrNull()
            when {
                last != null && (l.startsWith(" ") || l.startsWith("\t")) -> out[out.size - 1] = last + l.substring(1)
                // vCard 2.1 quoted-printable goes on to the next line after a trailing "="
                last != null && last.endsWith("=") && last.substringBefore(':').uppercase().contains("QUOTED-PRINTABLE") ->
                    out[out.size - 1] = last.dropLast(1) + l
                else -> out += l
            }
        }
        return out
    }

    private fun split(line: String): Line? {
        var quoted = false
        val colon = line.indices.firstOrNull { if (line[it] == '"') quoted = !quoted; line[it] == ':' && !quoted } ?: return null
        val head = line.substring(0, colon).split(';')
        val name = head[0].substringAfterLast('.').trim().uppercase()
        val params = head.drop(1).map { it.trim().uppercase() }
        var value = line.substring(colon + 1)
        if (params.any { it.contains("QUOTED-PRINTABLE") }) {
            val charset = params.firstOrNull { it.startsWith("CHARSET=") }?.substringAfter('=') ?: "UTF-8"
            value = quotedPrintable(value, runCatching { Charset.forName(charset) }.getOrDefault(Charsets.UTF_8))
        }
        return Line(name, params, value)
    }

    private fun quotedPrintable(s: String, charset: Charset): String {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val code = if (s[i] == '=' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (code != null) { out.write(code); i += 3 } else { out.write(s[i].toString().toByteArray(charset)); i++ }
        }
        return String(out.toByteArray(), charset)
    }

    /** Splits on ';' that isn't escaped, and removes the escapes. */
    private fun fields(v: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                cur.append(if (v[i + 1] == 'n' || v[i + 1] == 'N') '\n' else v[i + 1]); i += 2; continue
            }
            if (c == ';') { out += cur.toString(); cur.setLength(0) } else cur.append(c)
            i++
        }
        out += cur.toString()
        return out
    }

    private fun plain(v: String) = fields(v.replace(";", "\\;")).first().trim()

    private fun contact(lines: List<Line>): JSONObject {
        val o = JSONObject()
        val phones = JSONArray()
        val emails = JSONArray()
        val addresses = JSONArray()
        for (l in lines) {
            when (l.name) {
                "FN" -> plain(l.value).takeIf { it.isNotEmpty() }?.let { o.put("name", it) }
                "N" -> {
                    val f = fields(l.value).map { it.trim() } + List(5) { "" }
                    listOf("family" to 0, "given" to 1, "middle" to 2, "prefix" to 3, "suffix" to 4).forEach { (k, i) -> if (f[i].isNotEmpty()) o.put(k, f[i]) }
                }
                "TEL" -> plain(l.value).removePrefix("tel:").takeIf { it.isNotEmpty() }?.let { phones.put(JSONObject().put("n", it).put("t", type(l))) }
                "EMAIL" -> plain(l.value).takeIf { it.isNotEmpty() }?.let { emails.put(JSONObject().put("a", it).put("t", type(l))) }
                "ADR" -> fields(l.value).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ").takeIf { it.isNotEmpty() }
                    ?.let { addresses.put(JSONObject().put("s", it).put("t", type(l))) }
                "ORG" -> fields(l.value).filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotEmpty() }?.let { o.put("org", it) }
                "TITLE" -> plain(l.value).takeIf { it.isNotEmpty() }?.let { o.put("title", it) }
                "NOTE" -> plain(l.value).takeIf { it.isNotEmpty() }?.let { o.put("note", it) }
                "NICKNAME" -> plain(l.value).takeIf { it.isNotEmpty() }?.let { o.put("nick", it) }
                "BDAY" -> birthday(l.value)?.let { o.put("bday", it) }
                "PHOTO" -> photo(l)?.let { o.put("photo", it) }
                "X-IRMC-CALL-DATETIME" -> callTime(l.value)?.let { o.put("callTime", it) }
            }
        }
        if (o.optString("name").isBlank()) {
            val joined = listOf("prefix", "given", "middle", "family", "suffix").map { o.optString(it) }.filter { it.isNotEmpty() }.joinToString(" ")
            if (joined.isNotEmpty()) o.put("name", joined)
        }
        return o.put("phones", phones).put("emails", emails).put("addr", addresses)
    }

    private fun type(l: Line) = when {
        l.has("CELL") || l.has("MOBILE") || l.has("IPHONE") -> "mobile"
        l.has("FAX") -> "fax"
        l.has("WORK") -> "work"
        l.has("HOME") -> "home"
        l.has("MAIN") -> "main"
        else -> "other"
    }

    private fun birthday(v: String): String? {
        val d = v.trim().substringBefore('T').filter { it.isDigit() }
        return if (d.length == 8) "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6)}" else null
    }

    private fun photo(l: Line): String? {
        val b64 = when {
            l.value.startsWith("data:", true) -> l.value.substringAfter("base64,", "")
            l.params.any { it.contains("BASE64") || it == "ENCODING=B" } -> l.value
            else -> ""
        }.filter { !it.isWhitespace() }
        return b64.takeIf { it.isNotEmpty() && it.length < 400_000 }
    }

    private fun callTime(v: String): Long? = DateTime.parse(v)
}

/** The basic ISO form both Bluetooth profiles use: 20261224T171500, with an optional Z or offset. */
object DateTime {
    private val RX = Regex("(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})(Z|[+-]\\d{4})?")

    fun parse(v: String, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long? {
        val m = RX.matchEntire(v.trim()) ?: return null
        val g = m.groupValues
        val tz = when {
            g[7] == "Z" -> java.util.TimeZone.getTimeZone("UTC")
            g[7].isNotEmpty() -> java.util.TimeZone.getTimeZone("GMT${g[7]}")
            else -> zone
        }
        return java.util.Calendar.getInstance(tz).run {
            clear()
            set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].toInt())
            timeInMillis
        }
    }
}
