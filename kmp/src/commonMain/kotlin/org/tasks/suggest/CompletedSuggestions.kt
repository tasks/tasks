package org.tasks.suggest

import org.tasks.data.entity.Task

/**
 * While the title of a new task is typed: completed tasks of the same list with a matching title,
 * so an old "Milk" can be put back on the list instead of adding a second one.
 *
 * Case and accent insensitive. Titles that start with the typed text come first, then titles
 * that contain it; within each, the most recently completed first. One per title (the most
 * recently completed), at most [MAX].
 */
object CompletedSuggestions {
    const val MAX = 6

    /** Typed text shorter than this (after trimming) shows nothing. */
    const val MIN_LENGTH = 2

    /** How many completed tasks of a list are read once to match against. */
    const val CANDIDATES = 2000

    /** Whether [task] may be suggested: completed, top level, not recurring, not deleted, writable. */
    fun isCandidate(task: Task): Boolean =
        task.isCompleted && !task.isDeleted && !task.isRecurring && task.parent == 0L && !task.readOnly &&
            !task.title.isNullOrBlank()

    fun suggest(typed: String?, candidates: List<Task>, max: Int = MAX): List<Task> =
        match(typed, candidates.filter(::isCandidate), { it.title }, { it.completionDate }, max)

    fun <T> match(
        typed: String?,
        candidates: List<T>,
        title: (T) -> String?,
        completedAt: (T) -> Long,
        max: Int = MAX,
    ): List<T> {
        val query = normalize(typed)
        if (query.length < MIN_LENGTH) return emptyList()
        val newestFirst = candidates.sortedByDescending(completedAt)
        val keyed = newestFirst.map { it to normalize(title(it)) }
        val prefix = keyed.filter { (_, key) -> key.startsWith(query) }
        val contains = keyed.filter { (_, key) -> !key.startsWith(query) && key.contains(query) }
        return (prefix + contains)
            .distinctBy { (_, key) -> key }
            .take(max)
            .map { (item, _) -> item }
    }

    /** Lower case, accents removed, white space collapsed. */
    fun normalize(text: String?): String {
        if (text == null) return ""
        val builder = StringBuilder(text.length)
        var space = false
        for (char in text.trim().lowercase()) {
            when {
                char.isWhitespace() -> space = true
                char in '̀'..'ͯ' -> {} // combining accents (decomposed text)
                else -> {
                    if (space && builder.isNotEmpty()) builder.append(' ')
                    space = false
                    val index = ACCENTED.indexOf(char)
                    when {
                        index >= 0 -> builder.append(PLAIN[index])
                        char == 'ß' -> builder.append("ss")
                        char == 'æ' -> builder.append("ae")
                        char == 'œ' -> builder.append("oe")
                        char == 'ĳ' -> builder.append("ij")
                        else -> builder.append(char)
                    }
                }
            }
        }
        return builder.toString()
    }

    private const val ACCENTED =
        "àáâãäåāăąçćĉċčďđèéêëēĕėęěĝğġģĥħìíîïĩīĭįıĵķĺļľŀłñńņňòóôõöøōŏőŕŗřśŝşšșţťŧțùúûüũūŭůűųŵýÿŷźżž"
    private const val PLAIN =
        "aaaaaaaaacccccddeeeeeeeeegggghhiiiiiiiiijklllllnnnnooooooooorrrsssssttttuuuuuuuuuuwyyyzzz"

    init {
        check(ACCENTED.length == PLAIN.length)
    }
}
