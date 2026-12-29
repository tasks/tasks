package org.tasks.filters

import com.todoroo.astrid.core.SortHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.data.TaskListQuery
import org.tasks.data.TaskMatch
import org.tasks.data.entity.Attachment
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Tag
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.UserActivity
import org.tasks.InMemoryDataStore
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.SearchPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.time.DateTimeUtils2.currentTimeMillis

class SearchFilterTest : TaskListTest() {
    private suspend fun search(query: String): Set<String?> =
        titles(filter = SearchFilter(title = query, query = query)).toSet()

    private suspend fun task(title: String, notes: String? = null): Task =
        newTask(title).also { task ->
            if (notes != null) {
                taskDao.update(task.copy(notes = notes))
            }
        }

    private suspend fun comment(task: Task, message: String) =
        db.userActivityDao().insert(UserActivity(message = message, targetId = task.remoteId))

    private suspend fun attach(task: Task, filename: String) {
        val file = TaskAttachment(name = filename, uri = "file:///$filename")
        db.taskAttachmentDao().insert(file)
        val fileId = db.taskAttachmentDao().getAttachment(file.remoteId)!!.id!!
        db.taskAttachmentDao().insert(listOf(Attachment(task = task.id, fileId = fileId, attachmentUid = file.remoteId)))
    }

    private val TaskMatch.row get() = text to task.title

    private fun everything() = preferences().apply { showHidden = true }

    private suspend fun comments(query: String, scope: Filter? = null, preferences: QueryPreferences = everything()) =
        db.searchDao().taskMatches(SearchFilter(query, query, scope).commentsSql(preferences)).map { it.row }

    private suspend fun attachments(query: String, scope: Filter? = null, preferences: QueryPreferences = everything()) =
        db.searchDao().taskMatches(SearchFilter(query, query, scope).attachmentsSql(preferences)).map { it.row }

    @Test
    fun commentsAndAttachmentsFollowTheUnstartedAndCompletedSwitches() = runBlocking {
        val unstarted = newTask("unstarted", hideUntil = currentTimeMillis() + ONE_DAY)
        val completed = newTask("completed", completed = true)
        val active = task("active")
        listOf(unstarted, completed, active).forEach {
            comment(it, "passport")
            attach(it, "passport.pdf")
        }
        val activeOnly = preferences(showCompleted = false)

        assertEquals(3, comments("passport").size)
        assertEquals(3, attachments("passport").size)
        assertEquals(listOf("active"), comments("passport", preferences = activeOnly).map { it.second })
        assertEquals(listOf("active"), attachments("passport", preferences = activeOnly).map { it.second })
    }

    @Test
    fun commentsAndAttachmentsDoNotMatchTheirTask() = runBlocking {
        val task = task("Call the bank")
        comment(task, "ok passport")
        attach(task, "w2 passport.pdf")

        listOf("passport", "ok", "w2").forEach {
            assertEquals(it, emptySet<String?>(), search(it))
        }
    }

    @Test
    fun findsCommentsWithTheirTask() = runBlocking {
        comment(task("Call the bank"), "bring a passport")
        comment(task("bread"), "sourdough")

        assertEquals(listOf("bring a passport" to "Call the bank"), comments("passp"))
    }

    @Test
    fun findsEachMatchingCommentNewestFirst() = runBlocking {
        val task = task("Call the bank")
        listOf("first passport", "unrelated", "second passport").forEach { comment(task, it) }

        assertEquals(listOf("second passport", "first passport"), comments("passport").map { it.first })
    }

    @Test
    fun commentsIgnoreAccentsAtAnyLength() = runBlocking {
        comment(task("Plan the trip"), "café")

        listOf("cafe", "fe", "FÉ").forEach {
            assertEquals(it, listOf("café" to "Plan the trip"), comments(it))
        }
    }

    @Test
    fun commentsWithMoreOfTheWordsComeFirst() = runBlocking {
        val task = task("Release")
        listOf("android needs a test", "android", "test", "bread").forEach { comment(task, it) }

        assertEquals(listOf("android needs a test", "test", "android"), comments("android test").map { it.first })
        assertEquals(emptyList<String>(), comments("\"android test\"").map { it.first })
    }

    @Test
    fun commentsStartingAWordComeBeforeNewerMatchesInsideAWord() = runBlocking {
        val task = task("Move")
        listOf("the house is sold", "though", "a tiny-house").forEach { comment(task, it) }

        assertEquals(listOf("a tiny-house", "the house is sold", "though"), comments("hou").map { it.first })
    }

    @Test
    fun commentsWithMoreOfTheWordsStillComeBeforeWordStarts() = runBlocking {
        val task = task("Move")
        listOf("thousand chairs", "house").forEach { comment(task, it) }

        assertEquals(listOf("thousand chairs", "house"), comments("hou chair").map { it.first })
    }

    @Test
    fun followsEditsToComments() = runBlocking {
        comment(task("Call the bank"), "bring a passport")
        val comment = db.userActivityDao().getComments().single()

        db.userActivityDao().update(comment.copy(message = "bring a driving licence"))

        assertEquals(0, comments("passp").size)
        assertEquals(1, comments("licen").size)
    }

    @Test
    fun findsAttachmentsByName() = runBlocking {
        attach(task("File taxes"), "W2 statément.pdf")
        attach(task("bread"), "recipe.png")

        listOf("statem", "w2").forEach {
            assertEquals(it, listOf("W2 statément.pdf" to "File taxes"), attachments(it))
        }
    }

    @Test
    fun attachmentsStartingAWordComeBeforeNewerMatchesInsideAWord() = runBlocking {
        val task = task("File taxes")
        attach(task, "tax_statement.pdf")
        attach(task, "restatement.pdf")

        assertEquals(listOf("tax_statement.pdf", "restatement.pdf"), attachments("statem").map { it.first })
    }

    @Test
    fun attachmentWordStartsFollowTheFileNotTheAttachment() = runBlocking {
        db.taskAttachmentDao().insert(TaskAttachment(name = "unattached.pdf", uri = "file:///unattached.pdf"))
        val task = task("File taxes")
        attach(task, "tax_statement.pdf")
        attach(task, "restatement.pdf")

        assertEquals(listOf("tax_statement.pdf", "restatement.pdf"), attachments("statem").map { it.first })
    }

    @Test
    fun matchingMoreOfManyWordsStillComesFirst() = runBlocking {
        task("buy milk eggs bread cheese")
        task("everything", notes = "xbuy xmilk xeggs xbread xcheese xapples")

        assertEquals(listOf("everything", "buy milk eggs bread cheese"), ranked("buy milk eggs bread cheese apples"))
    }

    @Test
    fun findsTheRightFileOfATaskWithSeveral() = runBlocking {
        val task = task("File taxes")
        attach(task, "receipt.pdf")
        attach(task, "statement.pdf")

        assertEquals(listOf("receipt.pdf"), attachments("receipt").map { it.first })
    }

    @Test
    fun commentsAndAttachmentsOfDeletedTasksAreSkipped() = runBlocking {
        val task = task("Call the bank")
        comment(task, "passport")
        attach(task, "passport.pdf")

        taskDao.update(task.copy(deletionDate = 1))

        assertEquals(0, comments("passport").size)
        assertEquals(0, attachments("passport").size)
    }

    @Test
    fun commentsAndAttachmentsStayInsideTheScope() = runBlocking {
        val here = task("here")
        val elsewhere = taskInAnotherList("elsewhere")
        listOf(here, elsewhere).forEach {
            comment(it, "passport")
            attach(it, "passport.pdf")
        }

        assertEquals(listOf("here"), comments("passport", filter).map { it.second })
        assertEquals(listOf("here"), attachments("passport", filter).map { it.second })
        assertEquals(2, comments("passport").size)
        assertEquals(2, attachments("passport").size)
    }

    @Test
    fun commentsAndAttachmentsCanBeSearchedWithinToday() = runBlocking {
        listOf(
            newTask("due", dueDate = 1_000),
            newTask("later", dueDate = currentTimeMillis() + 7 * ONE_DAY),
            task("someday"),
        ).forEach {
            comment(it, "passport")
            attach(it, "passport.pdf")
        }
        val today = TodayFilter(title = "Today")

        assertEquals(listOf("due"), comments("passport", today).map { it.second })
        assertEquals(listOf("due"), attachments("passport", today).map { it.second })
    }

    @Test
    fun opensTheWholeTask() = runBlocking {
        val task = task("Call the bank", notes = "before noon")
        comment(task, "passport")

        val match = db.searchDao().taskMatches(SearchFilter("passport", "passport").commentsSql(everything())).single()

        assertEquals(taskDao.fetch(task.id), match.task)
    }

    @Test
    fun aVeryLongQueryStillFindsTasks() = runBlocking {
        newTask("word1")

        assertEquals(setOf("word1"), search((1..2000).joinToString(" ") { "word$it" }))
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
    fun quotesInsideAFragmentOrWordAreHandled() = runBlocking {
        task("say \"hi\" to mom's friend")
        task("say hi")

        assertEquals(setOf("say \"hi\" to mom's friend"), search("\"mom's friend\""))
        assertEquals(setOf("say \"hi\" to mom's friend", "say hi"), search("say \"hi\""))
    }

    @Test
    fun ftsSyntaxIsNotInterpreted() = runBlocking {
        task("milk OR bread")
        task("milk")

        assertEquals(setOf("milk OR bread"), search("\"milk OR\""))
        assertEquals(emptySet<String?>(), search("title:milk -milk"))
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

    @Test
    fun findsTasksWithEitherWord() = runBlocking {
        listOf("test", "android", "bread").forEach { task(it) }

        assertEquals(setOf("test", "android"), search("android test"))
    }

    @Test
    fun quotesMatchTheExactFragment() = runBlocking {
        task("android testing strategies")
        task("test on android")
        task("android something something test")

        assertEquals(setOf("android testing strategies"), search("\"android test\""))
    }

    @Test
    fun syntaxCharactersAreJustText() = runBlocking {
        task("it's 100% (really) AND* fine")

        listOf("it's", "(really)", "AND*", "NOT fine", "27\" fine").forEach {
            assertEquals(it, setOf("it's 100% (really) AND* fine"), search(it))
        }
    }

    private fun bestMatch(): QueryPreferences =
        SearchPreferences(DefaultQueryPreferences(), TasksPreferences(InMemoryDataStore()))

    private suspend fun ranked(query: String): List<String?> =
        taskDao.fetchTasks(TaskListQuery.getQuery(bestMatch(), SearchFilter(title = query, query = query)))
            .map { it.title }

    @Test
    fun titleMatchesRankAboveNotes() = runBlocking {
        task("b notes", notes = "milk")
        task("c milk")

        assertEquals(listOf("c milk", "b notes"), ranked("milk"))
    }

    @Test
    fun shorterTitlesRankHigher() = runBlocking {
        task("a very long title that happens to mention milk somewhere")
        task("milk")

        assertEquals(
            listOf("milk", "a very long title that happens to mention milk somewhere"),
            ranked("milk"),
        )
    }

    @Test
    fun bestMatchIgnoresTheSortDirection() = runBlocking {
        newTask("urgent errand, also pick up milk", dueDate = 1_000, priority = Task.Priority.HIGH)
        task("milk")
        val filter = SearchFilter(title = "milk", query = "milk")

        listOf(true, false).forEach { ascending ->
            val preferences = bestMatch().apply { sortAscending = ascending }
            assertEquals(
                listOf("milk", "urgent errand, also pick up milk"),
                taskDao.fetchTasks(TaskListQuery.getQuery(preferences, filter)).map { it.title },
            )
        }
    }

    @Test
    fun otherSortModesIgnoreTheMatch() = runBlocking {
        task("milk")
        task("almond milk")
        task("buy milk", notes = "and bread")
        val filter = SearchFilter(title = "milk", query = "milk")
        val preferences = preferences().apply {
            groupMode = SortHelper.GROUP_NONE
            sortMode = SortHelper.SORT_ALPHA
        }

        assertEquals(
            listOf("almond milk", "buy milk", "milk"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, filter)).map { it.title },
        )
    }

    @Test
    fun otherSortModesKeepTheirDirection() = runBlocking {
        task("milk")
        task("almond milk")
        val filter = SearchFilter(title = "milk", query = "milk")
        val preferences = preferences().apply {
            groupMode = SortHelper.GROUP_NONE
            sortMode = SortHelper.SORT_ALPHA
            sortAscending = false
        }

        assertEquals(
            listOf("milk", "almond milk"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, filter)).map { it.title },
        )
    }

    @Test
    fun equalMatchesAreAlphabetical() = runBlocking {
        listOf("z ok", "a ok", "m ok").forEach { task(it) }

        assertEquals(listOf("a ok", "m ok", "z ok"), ranked("ok"))
    }

    @Test
    fun titlesStartingAWordRankAboveMatchesInsideAWord() = runBlocking {
        task("though")
        task("the house")
        task("thousand")

        assertEquals(listOf("the house", "though", "thousand"), ranked("hou"))
    }

    @Test
    fun titlesStartingWithTheTextRankFirst() = runBlocking {
        task("shout")
        task("house")

        assertEquals(listOf("house", "shout"), ranked("hou"))
    }

    @Test
    fun shortQueriesRankWordStartsFirst() = runBlocking {
        task("show")
        task("a hose")

        assertEquals(listOf("a hose", "show"), ranked("ho"))
    }

    @Test
    fun wordsStartAfterPunctuation() = runBlocking {
        task("thousand")
        task("(house)")
        task("tiny-house")

        assertEquals(listOf("(house)", "tiny-house", "thousand"), ranked("hou"))
    }

    @Test
    fun wordStartsIgnoreAccentsAndCase() = runBlocking {
        task("dorée")
        task("pick up Éclairs")

        assertEquals(listOf("pick up Éclairs", "dorée"), ranked("e"))
    }

    @Test
    fun wordStartsIgnoreCombiningAccents() = runBlocking {
        task("decline")
        task("pick up e\u0301clairs")

        assertEquals(listOf("pick up e\u0301clairs", "decline"), ranked("ecl"))
    }

    @Test
    fun wordStartsFollowEditsToTheTitle() = runBlocking {
        val thousand = task("thousand")
        task("though")
        taskDao.update(thousand.copy(title = "a house"))

        assertEquals(listOf("a house", "though"), ranked("hou"))
    }

    @Test
    fun wordsWithoutLettersStillMatch() = runBlocking {
        task("100% sure")
        task("50% off milk")

        assertEquals(listOf("100% sure", "50% off milk"), ranked("%"))
        assertEquals(listOf("50% off milk", "100% sure"), ranked("% milk"))
    }

    @Test
    fun notesStartingAWordRankAboveMatchesInsideAWord() = runBlocking {
        task("a", notes = "though")
        task("b", notes = "the house")

        assertEquals(listOf("b", "a"), ranked("hou"))
    }

    @Test
    fun titlesInsideAWordStillRankAboveNotesStartingAWord() = runBlocking {
        task("a", notes = "house")
        task("though")

        assertEquals(listOf("though", "a"), ranked("hou"))
    }

    @Test
    fun completedSubtasksKeepMyOrderByBestMatch() = runBlocking {
        val parent = task("milk")
        listOf("first" to 1_000L, "third" to 3_000L, "second" to 2_000L).forEach { (title, completed) ->
            taskDao.update(newTask(title, parent = parent.id).copy(completionDate = completed))
        }
        val preferences = bestMatch()

        assertEquals(
            listOf("milk", "first", "third", "second"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, SearchFilter(title = "milk", query = "milk")))
                .map { it.title },
        )
    }

    @Test
    fun titleMatchesRankAboveNotesHoweverLongTheirOwnNotesAre() = runBlocking {
        repeat(50) { task("errand $it", notes = "everyday notes") }
        task("x", notes = "milk")
        task("milk", notes = "quick brown foxes jump over lazy dogs ".repeat(50))

        assertEquals(listOf("milk", "x"), ranked("milk"))
    }

    @Test
    fun titlesWithCombiningAccentsRankAboveNotes() = runBlocking {
        repeat(50) { task("errand $it", notes = "everyday notes") }
        task("x", notes = "ecole")
        task("e\u0301cole", notes = "quick brown foxes jump over lazy dogs ".repeat(50))

        assertEquals(listOf("e\u0301cole", "x"), ranked("ecole"))
    }

    @Test
    fun aVeryLongFragmentStillFindsTasks() = runBlocking {
        val paragraph = "quick brown foxes jump over lazy dogs ".repeat(500).trim()
        task("x", notes = "start $paragraph end")

        assertEquals(listOf("x"), ranked("\"$paragraph"))
    }

    @Test
    fun shortWordsInTheTitleRankAboveRareWordsInTheNotes() = runBlocking {
        repeat(200) { task("errand $it", notes = "everyday notes") }
        task("x", notes = "milk")
        task("go")

        assertEquals(listOf("go", "x"), ranked("go milk"))
    }

    @Test
    fun repeatedWordsStillCountTowardsTheExactPhrase() = runBlocking {
        task("new york jersey")
        task("new york new jersey")

        assertEquals(listOf("new york new jersey", "new york jersey"), ranked("new york new jersey"))
    }

    @Test
    fun completedMatchesRankWithTheRest() = runBlocking {
        newTask("milk", completed = true)
        task("remember to buy some milk")

        assertEquals(listOf("milk", "remember to buy some milk"), ranked("milk"))
    }

    @Test
    fun bestMatchCanMoveCompletedMatchesToTheBottomInMatchOrder() = runBlocking {
        taskDao.update(task("milk").copy(completionDate = 1_000))
        taskDao.update(task("milk run").copy(completionDate = 2_000))
        task("remember to buy some milk")
        val preferences = bestMatch().apply { completedTasksAtBottom = true }

        assertEquals(
            listOf("remember to buy some milk", "milk", "milk run"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, SearchFilter(title = "milk", query = "milk")))
                .map { it.title },
        )
    }

    @Test
    fun openMatchesComeFirstWhenTheyMatchEquallyWell() = runBlocking {
        newTask("a milk", completed = true)
        task("b milk")

        assertEquals(listOf("b milk", "a milk"), ranked("milk"))
    }

    @Test
    fun otherSortsMoveCompletedMatchesToTheBottomNewestFirst() = runBlocking {
        taskDao.update(task("a milk").copy(completionDate = 1_000))
        taskDao.update(task("b milk").copy(completionDate = 2_000))
        task("c milk")
        val preferences = bestMatch().apply { sortMode = SortHelper.SORT_ALPHA }

        assertEquals(
            listOf("c milk", "b milk", "a milk"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, SearchFilter(title = "milk", query = "milk")))
                .map { it.title },
        )
    }

    @Test
    fun otherSortsCanKeepCompletedMatchesInPlace() = runBlocking {
        newTask("b milk", completed = true)
        task("c milk")
        task("a milk")
        val preferences = bestMatch().apply {
            sortMode = SortHelper.SORT_ALPHA
            completedTasksAtBottom = false
        }

        assertEquals(
            listOf("a milk", "b milk", "c milk"),
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, SearchFilter(title = "milk", query = "milk")))
                .map { it.title },
        )
    }

    @Test
    fun unstartedAndCompletedMatchesCanBeHidden() = runBlocking {
        newTask("unstarted milk", hideUntil = currentTimeMillis() + ONE_DAY)
        newTask("completed milk", completed = true)
        task("milk")
        val filter = SearchFilter(title = "milk", query = "milk")
        fun titles(showHidden: Boolean, showCompleted: Boolean) = runBlocking {
            val preferences = bestMatch().apply {
                this.showHidden = showHidden
                this.showCompleted = showCompleted
            }
            taskDao.fetchTasks(TaskListQuery.getQuery(preferences, filter)).map { it.title }.toSet()
        }

        assertEquals(setOf("milk", "unstarted milk", "completed milk"), titles(showHidden = true, showCompleted = true))
        assertEquals(setOf("milk", "completed milk"), titles(showHidden = false, showCompleted = true))
        assertEquals(setOf("milk", "unstarted milk"), titles(showHidden = true, showCompleted = false))
        assertEquals(setOf("milk"), titles(showHidden = false, showCompleted = false))
    }

    @Test
    fun shortQueriesRankTitlesFirst() = runBlocking {
        task("a", notes = "ok")
        task("b ok")

        assertEquals(listOf("b ok", "a"), ranked("ok"))
    }

    @Test
    fun subtasksStayUnderTheirMatchingParent() = runBlocking {
        val parent = task("plan the big milk delivery")
        newTask("call the farm", parent = parent.id)
        task("milk")

        assertEquals(listOf("milk", "plan the big milk delivery", "call the farm"), ranked("milk"))
    }

    @Test
    fun findsTasksWithEitherWordRankingBothFirst() = runBlocking {
        task("test")
        task("android")
        task("bread")
        task("a long title where the test comes well before any mention of android")

        val results = ranked("android test")

        assertEquals("a long title where the test comes well before any mention of android", results.first())
        assertEquals(setOf("test", "android"), results.drop(1).toSet())
    }

    @Test
    fun wordsSideBySideRankAboveWordsApart() = runBlocking {
        task("test on android")
        task("android testing strategies for very large teams and codebases")

        assertEquals(
            listOf("android testing strategies for very large teams and codebases", "test on android"),
            ranked("android test"),
        )
    }

    @Test
    fun countsWordsFoundInDifferentPlaces() = runBlocking {
        task("write down everything about the android release", notes = "needs a test")
        task("android")

        assertEquals(
            listOf("write down everything about the android release", "android"),
            ranked("android test"),
        )
    }

    @Test
    fun shortWordsMatchAlongsideLongerOnes() = runBlocking {
        task("ml")
        task("notes", notes = "ml")
        task("llm")
        task("bread")
        task("a long title about using ml to build an llm")

        val results = ranked("ml llm")

        assertEquals("a long title about using ml to build an llm", results.first())
        assertEquals(setOf("ml", "notes", "llm"), results.drop(1).toSet())
    }

    @Test
    fun shortWordsInTheTitleRankAboveNotesAlongsideLongerOnes() = runBlocking {
        task("a page", notes = "html")
        task("intro to ml")
        task("ml and llm")

        assertEquals(listOf("ml and llm", "intro to ml", "a page"), ranked("ml llm"))
    }

    @Test
    fun shortWordsAloneMatchEither() = runBlocking {
        task("go")
        task("up")
        task("bread")
        task("set up before we go")

        val results = ranked("go up")

        assertEquals("set up before we go", results.first())
        assertEquals(setOf("go", "up"), results.drop(1).toSet())
    }

    private suspend fun taskInAnotherList(title: String): Task {
        caldavDao.getCalendar(OTHER) ?: caldavDao.insert(CaldavCalendar(uuid = OTHER, account = ACCOUNT))
        val task = Task(title = title, remoteId = "uuid-$title")
        taskDao.createNew(task)
        caldavDao.insert(
            task = task,
            caldavTask = CaldavTask(task = task.id, calendar = OTHER, remoteId = "uuid-$title"),
            addToTop = false,
        )
        return task
    }

    private suspend fun searchIn(query: String, scope: Filter): Set<String?> =
        titles(filter = SearchFilter(title = query, query = query, scope = scope)).toSet()

    @Test
    fun scopedSearchOnlyLooksInsideTheScope() = runBlocking {
        task("milk here")
        taskInAnotherList("milk elsewhere")

        assertEquals(setOf("milk here"), searchIn("milk", filter))
        assertEquals(setOf("milk here", "milk elsewhere"), search("milk"))
    }

    @Test
    fun scopedSearchIncludesCompletedTasksInTheScope() = runBlocking {
        newTask("old milk", completed = true)

        assertEquals(setOf("old milk"), searchIn("milk", filter))
    }

    @Test
    fun scopedSearchIncludesSubtasksShownUnderTheScope() = runBlocking {
        val parent = task("groceries")
        val child = newTask("buy milk", parent = parent.id)
        newTask("milk the cow", parent = child.id)
        task("milk elsewhere")
        db.tagDataDao().insert(TagData(name = "Errands", remoteId = "tag-1"))
        db.tagDataDao().insert(listOf(Tag(task = parent.id, name = "Errands", tagUid = "tag-1", taskUid = parent.uuid)))
        val tag = TagFilter(db.tagDataDao().getByUuid("tag-1")!!)
        comment(child, "milk is out")

        assertEquals(setOf("buy milk", "milk the cow"), searchIn("milk", tag))
        assertEquals(listOf("milk is out" to "buy milk"), comments("milk", tag))
    }

    @Test
    fun scopedSearchIgnoresTheScopesOrdering() = runBlocking {
        task("milk here")
        val sorted = CustomFilter(
            org.tasks.data.entity.Filter(title = "Sorted", sql = "WHERE tasks.deleted = 0 ORDER BY tasks.title")
        )

        assertEquals(setOf("milk here"), searchIn("milk", sorted))
    }

    @Test
    fun scopeAppliesToShortQueriesToo() = runBlocking {
        task("go to the zoo")
        taskInAnotherList("zoo trip")

        assertEquals(setOf("go to the zoo"), searchIn("zo", filter))
    }

    companion object {
        private const val OTHER = "calendar-2"
        private const val ONE_DAY = 86_400_000L
    }
}

