package org.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.data.db.SearchTerms

class SearchTermsTest {
    private fun terms(query: String) = SearchTerms.parse(query).all

    @Test
    fun splitsOnWhitespace() = assertEquals(listOf("android", "test"), terms("  android \t test "))

    @Test
    fun quotesKeepAFragmentTogether() = assertEquals(listOf("android test"), terms("\"android test\""))

    @Test
    fun mixesFragmentsAndWords() =
        assertEquals(listOf("call", "android test", "phone"), terms("call \"android test\" phone"))

    @Test
    fun anUnclosedQuoteRunsToTheEnd() = assertEquals(listOf("android te"), terms("\"android te"))

    @Test
    fun curlyQuotesWorkToo() = assertEquals(listOf("android test"), terms("\u201Candroid test\u201D"))

    @Test
    fun aQuoteInsideAWordIsLiteral() = assertEquals(listOf("27\"", "monitor"), terms("27\" monitor"))

    @Test
    fun emptyQuotesAreNotATerm() = assertEquals(emptyList<String>(), terms("\" \" \""))

    @Test
    fun repeatedWordsCountOnce() = assertEquals(listOf("Test"), terms("Test test"))

    @Test
    fun onlyTheFirstFiftyDifferentWordsCount() = assertEquals(
        (1..50).map { "word$it" },
        terms((1..60).joinToString(" ") { "word1 word$it" }),
    )

    @Test
    fun withoutQuotesKeepsTheTextAsTyped() = assertEquals(
        listOf("call android test phone", "android te", "27\" monitor", "the more the merrier", "android test", ""),
        listOf(
            "call \"android test\" phone",
            "\"android te",
            "27\" monitor",
            " the more the merrier ",
            "\u201Candroid test\u201D",
            "\" \"",
        ).map(SearchTerms::withoutQuotes),
    )

    private fun found(query: String, text: String) =
        SearchTerms.parse(query).find(text).map { text.substring(it) }

    @Test
    fun findsEveryOccurrenceOfEachTerm() =
        assertEquals(listOf("ML", "ml", "llm"), found("ml llm", "ML, html and an llm"))

    @Test
    fun findsAQuotedFragmentAsAWhole() =
        assertEquals(listOf("Android test"), found("\"android test\"", "test an Android testing app"))

    @Test
    fun findsTextIgnoringAccents() {
        assertEquals(listOf("Caf\u00E9"), found("cafe", "the Caf\u00E9"))
        assertEquals(listOf("e\u0301te\u0301"), found("et\u00E9", "l'e\u0301te\u0301 2026"))
    }
}
