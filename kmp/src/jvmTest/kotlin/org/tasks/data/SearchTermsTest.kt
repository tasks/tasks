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
}
