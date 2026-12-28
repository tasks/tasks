package org.tasks.filters

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.stubbing.Answer
import org.tasks.InMemoryDataStore
import org.tasks.TaskListTest
import org.tasks.compose.drawer.DrawerConfiguration
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.entity.Place
import org.tasks.data.entity.TagData
import org.tasks.preferences.TasksPreferences

class FilterSearchTest : TaskListTest() {
    private fun filterSearch(
        configuration: DrawerConfiguration = object : DrawerConfiguration {},
        tags: TagDataDao = db.tagDataDao(),
        places: LocationDao = db.locationDao(),
        lists: CaldavDao = caldavDao,
    ) = FilterSearch(
        filterProvider = FilterProvider(
            filterDao = db.filterDao(),
            tagDataDao = tags,
            caldavDao = lists,
            configuration = configuration,
            locationDao = places,
            taskDao = taskDao,
            tasksPreferences = TasksPreferences(InMemoryDataStore()),
            purchaseState = mock(),
        ),
        searchDao = db.searchDao(),
        taskDao = taskDao,
        purchaseState = mock(),
    )

    private suspend fun search(
        query: String,
        configuration: DrawerConfiguration = object : DrawerConfiguration {},
    ) = filterSearch(configuration).search(query).map { it.filter }

    private inline fun <reified T : Any> unusedDao(): T =
        mock(defaultAnswer = Answer { throw AssertionError("Unexpected query ${it.method.name}") })

    @Test
    fun skipsCountsForCategoriesWithoutMatches() = runBlocking {
        val search = filterSearch(tags = unusedDao(), places = unusedDao(), lists = unusedDao())

        assertEquals(listOf(TodayFilter::class), search.search("today").map { it.filter::class })
    }

    @Test
    fun tagMatchDoesNotLoadPlacesOrLists() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Travel"))
        val search = filterSearch(places = unusedDao(), lists = unusedDao())

        assertEquals(listOf("Travel"), search.search("travel").map { it.title })
    }

    @Test
    fun keepsCategoriesMatchedByDifferentWords() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Travel"))
        db.locationDao().insert(Place(name = "Office"))
        caldavDao.update(caldavDao.getCalendar(CALENDAR)!!.copy(name = "Family"))
        newTask("Call")

        val results = filterSearch().search("travel office family")

        assertEquals(listOf("Travel", "Office", "Family"), results.map { it.title })
        assertEquals(listOf(0, 0, 1), results.map { it.count })
    }

    @Test
    fun findsEachKindByName() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Groceries"))
        db.locationDao().insert(Place(name = "Grocer's", address = "1 Elm Street"))
        db.filterDao().insert(org.tasks.data.entity.Filter(title = "Grocery run", sql = "WHERE 1"))
        caldavDao.update(caldavDao.getCalendar(CALENDAR)!!.copy(name = "Grocery list"))
        db.tagDataDao().insert(TagData(name = "Work"))

        val results = search("groc")

        assertEquals(
            setOf("Groceries", "Grocer's", "Grocery run", "Grocery list"),
            results.map { it.title }.toSet(),
        )
        assertEquals(
            setOf(TagFilter::class, PlaceFilter::class, CustomFilter::class, CaldavFilter::class),
            results.map { it::class }.toSet(),
        )
    }

    @Test
    fun findsPlacesByAddress() = runBlocking {
        db.locationDao().insert(Place(name = "Home", address = "1 Elm Street"))

        assertEquals(listOf("Home"), search("elm st").map { it.title })
    }

    @Test
    fun namesStartingAWordComeFirst() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Thousand Oaks"))
        db.tagDataDao().insert(TagData(name = "Tiny-house"))
        db.locationDao().insert(Place(name = "Cabin", address = "2 Houston St"))
        caldavDao.update(caldavDao.getCalendar(CALENDAR)!!.copy(name = "Lighthouse"))

        assertEquals(
            listOf("Tiny-house", "Cabin", "Thousand Oaks", "Lighthouse"),
            search("hou").map { it.title },
        )
    }

    @Test
    fun wordStartsIgnoreAccentsAndCase() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Décor"))
        db.tagDataDao().insert(TagData(name = "Mon ÉCOLE"))

        assertEquals(listOf("Mon ÉCOLE", "Décor"), search("eco").map { it.title })
    }

    @Test
    fun moreMatchedWordsStillComeBeforeWordStarts() = runBlocking {
        db.tagDataDao().insert(TagData(name = "House"))
        db.tagDataDao().insert(TagData(name = "Thousand chairs"))

        assertEquals(listOf("Thousand chairs", "House"), search("hou chair").map { it.title })
    }

    @Test
    fun findsBuiltInFilters() = runBlocking {
        assertEquals(listOf(MyTasksFilter::class), search("my tasks").map { it::class })
    }

    @Test
    fun builtInFiltersIgnoreAccents() = runBlocking {
        assertEquals(listOf(MyTasksFilter::class), search("m\u00FD t\u00E3sks").map { it::class }.distinct())
    }

    @Test
    fun blankQueryFindsNothing() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Groceries"))

        assertEquals(emptyList<Filter>(), search("  "))
    }

    @Test
    fun ignoresWhatTheDrawerIsSetToHide() = runBlocking {
        db.tagDataDao().insert(TagData(name = "Groceries"))
        db.locationDao().insert(Place(name = "Grocer's"))
        db.filterDao().insert(org.tasks.data.entity.Filter(title = "Grocery run", sql = "WHERE 1"))
        val hidden = object : DrawerConfiguration {
            override val filtersEnabled = false
            override val tagsEnabled = false
            override val placesEnabled = false
            override val hideUnusedTags = true
            override val hideUnusedPlaces = true
            override val todayFilter = false
        }

        assertEquals(
            setOf("Groceries", "Grocer's", "Grocery run"),
            search("groc", hidden).map { it.title }.toSet(),
        )
        assertEquals(listOf(TodayFilter::class), search("today", hidden).map { it::class })
    }

    @Test
    fun findsEitherWordWithTheBestMatchesFirst() = runBlocking {
        listOf("Android", "Test", "Work", "Testing on Android").forEach {
            db.tagDataDao().insert(TagData(name = it))
        }

        val results = search("android test").map { it.title }

        assertEquals("Testing on Android", results.first())
        assertEquals(setOf("Android", "Test"), results.drop(1).toSet())
    }

    @Test
    fun shortWordsMatchAlongsideLongerOnes() = runBlocking {
        listOf("ML", "LLM", "Work").forEach {
            db.tagDataDao().insert(TagData(name = it))
        }

        assertEquals(setOf("ML", "LLM"), search("ml llm").map { it.title }.toSet())
    }

    @Test
    fun quotesMatchTheExactName() = runBlocking {
        listOf("Android", "Testing on Android", "Android testing").forEach {
            db.tagDataDao().insert(TagData(name = it))
        }

        assertEquals(listOf("Android testing"), search("\"android test\"").map { it.title })
    }
}
