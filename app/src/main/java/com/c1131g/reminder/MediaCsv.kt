package com.c1131g.reminder

import java.util.Locale

data class MediaImportRow(val type: String, val title: String, val tags: List<String>)
data class MediaCsvResult(val rows: List<MediaImportRow>, val errors: List<String>)

/** Parses a small UTF-8 CSV selected with Android's document picker. */
object MediaCsv {
    fun parse(input: String): MediaCsvResult {
        val cells = mutableListOf<String>()
        val records = mutableListOf<List<String>>()
        val value = StringBuilder()
        var quoted = false
        var afterQuote = false
        var index = 0
        fun cell() { cells.add(value.toString()); value.clear(); afterQuote = false }
        fun record() {
            cell()
            if (cells.any(String::isNotBlank)) records.add(cells.toList())
            cells.clear()
        }
        while (index < input.length) {
            val char = input[index]
            when {
                quoted && char == '"' && index + 1 < input.length && input[index + 1] == '"' -> {
                    value.append('"'); index++
                }
                quoted && char == '"' -> { quoted = false; afterQuote = true }
                quoted -> value.append(char)
                char == '"' && value.isEmpty() && !afterQuote -> quoted = true
                char == ',' -> cell()
                char == '\n' -> record()
                char == '\r' && index + 1 < input.length && input[index + 1] == '\n' -> { record(); index++ }
                char == '\r' -> record()
                afterQuote && char.isWhitespace() -> Unit
                afterQuote -> return MediaCsvResult(emptyList(), listOf("Unexpected text after a quoted value."))
                else -> value.append(char)
            }
            index++
        }
        if (quoted) return MediaCsvResult(emptyList(), listOf("A quoted value was not closed."))
        if (value.isNotEmpty() || cells.isNotEmpty() || afterQuote) record()
        if (records.isEmpty()) return MediaCsvResult(emptyList(), listOf("The CSV is empty."))

        val header = records.first().map { it.trim().removePrefix("\uFEFF").lowercase(Locale.ROOT) }
        val typeIndex = header.indexOf("type")
        val titleIndex = header.indexOf("title")
        val tagsIndex = header.indexOf("tags")
        if (typeIndex < 0 || titleIndex < 0 || header.size !in 2..3 || header.any { it !in setOf("type", "title", "tags") } || header.size != header.toSet().size) {
            return MediaCsvResult(emptyList(), listOf("Use headers type,title and optional tags."))
        }
        val rows = mutableListOf<MediaImportRow>()
        val errors = mutableListOf<String>()
        records.drop(1).forEachIndexed { rowIndex, record ->
            val number = rowIndex + 2
            if (record.size != header.size) {
                errors.add("Row $number has ${record.size} columns; expected ${header.size}.")
                return@forEachIndexed
            }
            val type = record[typeIndex].trim().uppercase(Locale.ROOT)
            val title = record[titleIndex].trim()
            when {
                type !in setOf("MOVIE", "SERIES") -> errors.add("Row $number needs type MOVIE or SERIES.")
                title.isBlank() || title.length > 240 -> errors.add("Row $number needs a title of 1 to 240 characters.")
                else -> rows.add(MediaImportRow(type, title,
                    if (tagsIndex < 0) emptyList() else record[tagsIndex].split(',', ';')
                        .map(String::trim).filter(String::isNotEmpty).distinct()))
            }
        }
        return MediaCsvResult(rows, errors)
    }
}
