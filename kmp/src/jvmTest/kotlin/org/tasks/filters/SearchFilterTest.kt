package org.tasks.filters

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.data.entity.Tag
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task

class SearchFilterTest : TaskListTest() {
    private suspend fun search(query: String): Set<String?> =
        titles(filter = SearchFilter(title = query, query = query)).toSet()

    private suspend fun task(title: String, notes: String? = null): Task =
        newTask(title).also { task ->
            if (notes != null) {
                taskDao.update(task.copy(notes = notes))
            }
        }

    @Test
    fun matchesInsideAWord() = runBlocking {
        task("Buy milk")
        task("bread")

        assertEquals(setOf("Buy milk"), search("ilk"))
    }

    @Test
    fun ignoresCase() = runBlocking {
        task("Buy milk")

        assertEquals(setOf("Buy milk"), search("MILK"))
    }

    @Test
    fun ignoresAccents() = runBlocking {
        task("Drop off at École Saint-Exupéry")
        task("cafe con leche")

        assertEquals(setOf("Drop off at École Saint-Exupéry"), search("ecole saint-exup"))
        assertEquals(setOf("cafe con leche"), search("café"))
    }

    @Test
    fun matchesNotes() = runBlocking {
        task("eggs", notes = "the oat milk kind")

        assertEquals(setOf("eggs"), search("oat milk"))
    }

    @Test
    fun matchesTheWholePhraseNotEachWord() = runBlocking {
        task("milk the cow")
        task("buy milk")

        assertEquals(setOf("buy milk"), search("buy milk"))
    }

    @Test
    fun followsEditsToTheTitle() = runBlocking {
        val task = task("Buy milk")

        taskDao.update(task.copy(title = "Buy bread"))

        assertEquals(emptySet<String>(), search("milk"))
        assertEquals(setOf("Buy bread"), search("bread"))
    }

    @Test
    fun skipsDeletedTasks() = runBlocking {
        val task = task("Buy milk")

        taskDao.update(task.copy(deletionDate = 1))

        assertEquals(emptySet<String>(), search("milk"))
    }

    @Test
    fun forgetsPurgedTasks() = runBlocking {
        val task = task("Buy milk")
        task("more milk")

        db.deletionDao().delete(listOf(task.id)) {}

        assertEquals(setOf("more milk"), search("milk"))
    }

    @Test
    fun shortQueriesStillMatch() = runBlocking {
        task("go to the zoo")
        task("bread")

        assertEquals(setOf("go to the zoo"), search("zo"))
    }

    @Test
    fun shortQueriesIgnoreAccentsAndCase() = runBlocking {
        val matching = listOf("n\u00E9", "ne\u0301", "N\u00C9E", "need")
        (matching + "nap").forEach { task(it) }

        listOf("ne", "NE", "n\u00E9", "ne\u0301").forEach {
            assertEquals(it, matching.toSet(), search(it))
        }
    }

    @Test
    fun shortQueriesMatchAnAccentInTheMiddle() = runBlocking {
        val matching = listOf("\u00E9a", "e\u0301a", "ea")
        (matching + "e a").forEach { task(it) }

        listOf("ea", "\u00E9a", "e\u0301a").forEach {
            assertEquals(it, matching.toSet(), search(it))
        }
    }

    @Test
    fun shortQueriesIgnoreAccentsInNotes() = runBlocking {
        task("a", notes = "\u00C9t\u00E9")

        assertEquals(setOf("a"), search("et"))
    }

    @Test
    fun shortQueriesTreatPatternCharactersAsText() = runBlocking {
        val titles = listOf("5*", "5?", "5[", "5]", "5%", "5_", "5-", "5^", "5'")
        (titles + "55").forEach { task(it) }

        titles.forEach { assertEquals(it, setOf(it), search(it)) }
    }

    @Test
    fun shortQueriesMatchOtherAlphabetsAndEmoji() = runBlocking {
        task("\u0414\u0430")
        task("\uD83C\uDF89 party")
        task("\uD83C\uDF88 balloon")

        assertEquals(setOf("\u0414\u0430"), search("\u0434\u0410"))
        assertEquals(setOf("\uD83C\uDF89 party"), search("\uD83C\uDF89"))
    }

    @Test
    fun aLoneAccentMarkDoesNotMatchEverything() = runBlocking {
        task("cafe")
        task("cafe\u0301")

        assertEquals(setOf("cafe\u0301"), search("\u0301"))
    }

    @Test
    fun matchesChineseText() = runBlocking {
        task("买牛奶")
        task("面包")

        assertEquals(setOf("买牛奶"), search("牛奶"))
        assertEquals(setOf("买牛奶"), search("买牛奶"))
    }

    @Test
    fun quotesInTheQueryAreLiteral() = runBlocking {
        task("say \"hi\" to mom's friend")
        task("say hi")

        assertEquals(setOf("say \"hi\" to mom's friend"), search("\"hi\""))
        assertEquals(setOf("say \"hi\" to mom's friend"), search("mom's"))
    }

    @Test
    fun ftsSyntaxIsNotInterpreted() = runBlocking {
        task("milk OR bread")
        task("milk")

        assertEquals(setOf("milk OR bread"), search("k OR b"))
    }

    @Test
    fun doesNotMatchTasksByTheirListName() = runBlocking {
        caldavDao.update(caldavDao.getCalendar(CALENDAR)!!.copy(name = "Groceries"))
        task("eggs")

        assertEquals(emptySet<String>(), search("groceries"))
    }

    @Test
    fun doesNotMatchTasksByTheirTagName() = runBlocking {
        val task = task("eggs")
        db.tagDataDao().insert(TagData(name = "Groceries", remoteId = "tag-1"))
        db.tagDataDao().insert(listOf(Tag(task = task.id, name = "Groceries", tagUid = "tag-1", taskUid = task.uuid)))

        assertEquals(emptySet<String>(), search("groceries"))
    }
}
