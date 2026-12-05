package org.tasks.suggest

import org.tasks.data.entity.Task
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompletedSuggestionsTest {
    private var nextId = 1L

    private fun done(title: String, completedAt: Long, block: Task.() -> Unit = {}) =
        Task(id = nextId++, title = title, completionDate = completedAt).apply(block)

    private fun List<Task>.titles() = map { it.title }

    @Test
    fun caseAndAccentsAreIgnored() {
        assertEquals("milk", CompletedSuggestions.normalize("  MÍLK "))
        assertEquals("creme brulee", CompletedSuggestions.normalize("Crème   Brûlée"))
        assertEquals("strasse", CompletedSuggestions.normalize("Straße"))
        // decomposed accents (e + combining acute)
        assertEquals("cafe", CompletedSuggestions.normalize("Café"))
        val tasks = listOf(done("Crème fraîche", 1), done("Milk", 2))
        assertEquals(listOf("Crème fraîche"), CompletedSuggestions.suggest("CREME", tasks).titles())
        assertEquals(listOf("Milk"), CompletedSuggestions.suggest("míl", tasks).titles())
    }

    @Test
    fun prefixMatchesFirstThenContains() {
        val tasks = listOf(
            done("Buttermilk", 30),
            done("Milk", 10),
            done("Oat milk", 20),
            done("Milk chocolate", 5),
            done("Bread", 40),
        )
        assertEquals(
            // starts with "milk" (newest first), then contains it (newest first)
            listOf("Milk", "Milk chocolate", "Buttermilk", "Oat milk"),
            CompletedSuggestions.suggest("milk", tasks).titles(),
        )
    }

    @Test
    fun mostRecentlyCompletedFirstAndOnePerTitle() {
        val old = done("Milk", 10)
        val recent = done("milk", 50)
        val other = done("Milk powder", 30)
        val result = CompletedSuggestions.suggest("mil", listOf(old, other, recent))
        assertEquals(listOf(recent.id, other.id), result.map { it.id })
    }

    @Test
    fun atMostSix() {
        val tasks = (1..10).map { done("Appel $it", it.toLong()) }
        val result = CompletedSuggestions.suggest("appel", tasks)
        assertEquals(6, result.size)
        assertEquals("Appel 10", result.first().title)
    }

    @Test
    fun nothingForShortOrEmptyText() {
        val tasks = listOf(done("Milk", 1))
        assertEquals(emptyList(), CompletedSuggestions.suggest("", tasks))
        assertEquals(emptyList(), CompletedSuggestions.suggest(null, tasks))
        assertEquals(emptyList(), CompletedSuggestions.suggest(" m ", tasks))
        assertEquals(emptyList(), CompletedSuggestions.suggest("kaas", tasks))
    }

    @Test
    fun recurringDeletedSubtasksOpenAndReadOnlyTasksAreNeverSuggested() {
        val ok = done("Milk", 1)
        val recurring = done("Milk weekly", 2) { recurrence = "FREQ=WEEKLY" }
        val deleted = done("Milk gone", 3) { deletionDate = 5 }
        val subtask = done("Milk sub", 4) { parent = 99 }
        val open = Task(id = nextId++, title = "Milk open")
        val readOnly = done("Milk ro", 5) { readOnly = true }
        assertTrue(CompletedSuggestions.isCandidate(ok))
        listOf(recurring, deleted, subtask, open, readOnly).forEach {
            assertFalse(CompletedSuggestions.isCandidate(it), it.title)
        }
        assertEquals(
            listOf("Milk"),
            CompletedSuggestions.suggest("milk", listOf(ok, recurring, deleted, subtask, open, readOnly)).titles(),
        )
    }
}
