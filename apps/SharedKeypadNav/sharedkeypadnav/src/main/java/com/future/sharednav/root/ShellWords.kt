package com.future.sharednav.root

/**
 * Splits a root command line the way sh would, but only for the simple shape
 * that SystemActions can run without a shell: words, '…' and "…" quoting,
 * and `a && b` / `a; b` sequences. Anything else (pipes, redirects, $var,
 * globs, backticks) returns null, and the command goes to su unchanged.
 */
object ShellWords {

    private const val UNSAFE = "|<>$`*?(){}[]~#\n"

    /** One command of a sequence. [onlyIfOk]: joined by `&&`, so it runs only if the one before succeeded. */
    data class Step(val argv: List<String>, val onlyIfOk: Boolean)

    /** The steps of the line, or null when the line isn't that simple. */
    fun parse(line: String): List<Step>? {
        val chain = ArrayList<Step>()
        var nextOnlyIfOk = false
        var words = ArrayList<String>()
        val word = StringBuilder()
        var inWord = false
        var i = 0
        fun endWord() {
            if (inWord) words.add(word.toString())
            word.setLength(0)
            inWord = false
        }
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\'' -> {
                    val end = line.indexOf('\'', i + 1)
                    if (end < 0) return null
                    word.append(line, i + 1, end)
                    inWord = true
                    i = end
                }
                c == '"' -> {
                    val end = line.indexOf('"', i + 1)
                    if (end < 0) return null
                    val inner = line.substring(i + 1, end)
                    if (inner.any { it == '$' || it == '`' || it == '\\' }) return null
                    word.append(inner)
                    inWord = true
                    i = end
                }
                c == '\\' -> {
                    // RootShell.quote writes an apostrophe as '\'' : outside quotes, \x is a literal x.
                    if (i + 1 >= line.length) return null
                    word.append(line[i + 1])
                    inWord = true
                    i++
                }
                c == ' ' || c == '\t' -> endWord()
                c == '&' -> {
                    if (i + 1 >= line.length || line[i + 1] != '&') return null
                    endWord()
                    if (words.isEmpty()) return null
                    chain.add(Step(words, nextOnlyIfOk))
                    nextOnlyIfOk = true
                    words = ArrayList()
                    i++
                }
                c == ';' -> {
                    endWord()
                    if (words.isEmpty()) return null
                    chain.add(Step(words, nextOnlyIfOk))
                    nextOnlyIfOk = false
                    words = ArrayList()
                }
                c in UNSAFE -> return null
                else -> {
                    word.append(c)
                    inWord = true
                }
            }
            i++
        }
        endWord()
        if (words.isEmpty()) return if (chain.isNotEmpty() && !nextOnlyIfOk) chain else null // "a;" is fine, "a &&" isn't
        chain.add(Step(words, nextOnlyIfOk))
        return chain
    }
}
