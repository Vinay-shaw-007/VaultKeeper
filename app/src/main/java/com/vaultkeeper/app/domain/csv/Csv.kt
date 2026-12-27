package com.vaultkeeper.app.domain.csv

// LEARN: Splitting CSV text into rows and fields. Written by hand because it is one page of code
// with a precise specification (RFC 4180), and because of what goes wrong when it is done casually:
// a password may contain a comma, a quote or a line break, and splitting on commas would cut it in
// two and import both halves without a word.
//
// Nothing here is lenient about quotes in a way that could change a value. In particular a backslash
// is an ordinary character. Some programs use it to escape a quote, but treating it so would eat the
// backslash at the end of somebody's password.
object Csv {

    /** The rows of [text], or null if a quote is opened and never closed. Empty lines are dropped. */
    fun parse(text: String): List<List<String>>? {
        val source = text.removePrefix(BYTE_ORDER_MARK)
        val delimiter = delimiterOf(source)

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false

        fun endField() {
            row += field.toString()
            field.clear()
        }

        fun endRow() {
            endField()
            if (row.any { it.isNotEmpty() }) rows += row
            row = mutableListOf()
        }

        var i = 0
        while (i < source.length) {
            val c = source[i]
            when {
                quoted -> when {
                    c != '"' -> field.append(c)
                    // Two quotes inside a quoted field stand for one.
                    source.getOrNull(i + 1) == '"' -> {
                        field.append('"')
                        i++
                    }
                    else -> quoted = false
                }
                // Only at the start of a field. Further in, a quote is part of the value.
                c == '"' && field.isEmpty() -> quoted = true
                c == delimiter -> endField()
                c == '\r' || c == '\n' -> {
                    if (c == '\r' && source.getOrNull(i + 1) == '\n') i++
                    endRow()
                }
                else -> field.append(c)
            }
            i++
        }
        if (quoted) return null
        endRow()
        return rows
    }

    /**
     * Whichever separator the first line uses most.
     *
     * A spreadsheet in much of Europe saves "comma-separated" files with semicolons.
     */
    private fun delimiterOf(source: String): Char {
        val header = source.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return DELIMITERS.maxBy { delimiter -> header.count { it == delimiter } }
    }

    private const val BYTE_ORDER_MARK = "\uFEFF"

    /** In order of preference, because maxBy keeps the first of equals. */
    private val DELIMITERS = listOf(',', ';', '\t')
}
