package org.tasks.data.db

data class SearchTerms(val all: List<String>, val phrase: String?) {
    fun find(text: String): List<IntRange> = all.flatMap { Accents.find(text, it) }

    companion object {
        private const val MAX_TERMS = 50
        private const val QUOTES = "\"\u201C\u201D\u201E"
        private val FRAGMENT = Regex("(^|\\s)[$QUOTES]([^$QUOTES]*)([$QUOTES]|$)")

        fun withoutQuotes(query: String): String =
            query.replace(FRAGMENT) { it.groupValues[1] + it.groupValues[2] }.trim()

        fun parse(query: String): SearchTerms {
            val terms = mutableListOf<String>()
            val current = StringBuilder()
            var quoted = false
            fun finish() {
                current.toString().takeIf { it.isNotBlank() }?.let(terms::add)
                current.clear()
            }
            query.forEach { char ->
                when {
                    quoted && char in QUOTES -> {
                        finish()
                        quoted = false
                    }
                    quoted -> current.append(char)
                    char in QUOTES && current.isEmpty() -> quoted = true
                    char.isWhitespace() -> finish()
                    else -> current.append(char)
                }
            }
            finish()
            return SearchTerms(
                all = terms.distinctBy { it.lowercase() }.take(MAX_TERMS),
                phrase = terms.take(MAX_TERMS).takeIf { it.size > 1 }?.joinToString(" "),
            )
        }
    }
}
