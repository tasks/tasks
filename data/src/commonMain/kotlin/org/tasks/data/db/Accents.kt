package org.tasks.data.db

object Accents {
    private const val MARKS = "\u0300-\u036F"
    private const val GLOB_SYNTAX = "*?["

    private val VARIANTS = listOf(
        "aàáâãäåāăąǎǟǻȁȃȧḁạảấầẩẫậắằẳẵặ",
        "bḃḅḇ",
        "cçćĉċčḉ",
        "dďḋḍḏḑḓ",
        "eèéêëēĕėęěȅȇȩḕḗḙḛḝẹẻẽếềểễệ",
        "fḟ",
        "gĝğġģǧǵḡ",
        "hĥȟḣḥḧḩḫẖ",
        "iìíîïĩīĭįİǐȉȋḭḯỉị",
        "jĵǰ",
        "kķǩḱḳḵ",
        "lĺļľḷḹḻḽ",
        "mḿṁṃ",
        "nñńņňǹṅṇṉṋ",
        "oòóôõöōŏőơǒǫǭȍȏȫȭȯȱṍṏṑṓọỏốồổỗộớờởỡợ",
        "pṕṗ",
        "rŕŗřȑȓṙṛṝṟ",
        "sśŝşšſșṡṣṥṧṩẛ",
        "tţťțṫṭṯṱẗ",
        "uùúûüũūŭůűųưǔǖǘǚǜȕȗṳṵṷṹṻụủứừửữự",
        "vṽṿ",
        "wŵẁẃẅẇẉẘ",
        "xẋẍ",
        "yýÿŷȳẏẙỳỵỷỹ",
        "zżźžẑẓẕ",
        "ßẞ",
        "σς",
    ).associateBy { it.first() }

    private val BASES = VARIANTS
        .flatMap { (base, variants) -> variants.map { it to base } }
        .toMap()

    fun strip(text: String): String = text.filterNot(::isMark)

    fun fold(text: String): String = strip(text).map(::fold).joinToString("")

    fun find(text: String, term: String): List<IntRange> {
        val folded = fold(term)
        if (folded.isEmpty()) return emptyList()
        val letters = text.indices.filterNot { isMark(text[it]) }
        val haystack = letters.map { fold(text[it]) }.joinToString("")
        return generateSequence(haystack.indexOf(folded)) { haystack.indexOf(folded, it + folded.length) }
            .takeWhile { it >= 0 }
            .map { letters[it] until (letters.getOrNull(it + folded.length) ?: text.length) }
            .toList()
    }

    fun globs(text: String): List<String> {
        val characters = fold(text).ifEmpty { text }.toCharacters().map(::anyVariant)
        return listOf("", "[$MARKS]")
            .map { separator -> characters.joinToString(separator, prefix = "*", postfix = "*") }
            .distinct()
    }

    private fun isMark(char: Char): Boolean = char in '\u0300'..'\u036F'

    private fun fold(char: Char): Char =
        BASES[char] ?: char.lowercaseChar().let { BASES[it] ?: it }

    private fun anyVariant(character: String): String {
        val char = character.singleOrNull() ?: return character
        val variants = (VARIANTS[char] ?: character)
            .flatMap { listOf(it, it.lowercaseChar(), it.uppercaseChar()) }
            .distinct()
        return if (variants.size > 1 || char in GLOB_SYNTAX) "[${ranges(variants)}]" else character
    }

    private fun ranges(chars: List<Char>): String =
        chars
            .sorted()
            .fold(emptyList<CharRange>()) { ranges, char ->
                val last = ranges.lastOrNull()
                if (last != null && char == last.last + 1) {
                    ranges.dropLast(1).plusElement(last.first..char)
                } else {
                    ranges.plusElement(char..char)
                }
            }
            .joinToString("") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
}

internal fun String.toCharacters(): List<String> = buildList {
    var i = 0
    while (i < this@toCharacters.length) {
        val paired = this@toCharacters[i].isHighSurrogate() &&
                this@toCharacters.getOrNull(i + 1)?.isLowSurrogate() == true
        val end = if (paired) i + 2 else i + 1
        add(this@toCharacters.substring(i, end))
        i = end
    }
}
