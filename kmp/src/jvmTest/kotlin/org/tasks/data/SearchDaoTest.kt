package org.tasks.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.DatabaseTest
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.Filter
import org.tasks.data.entity.Place
import org.tasks.data.entity.TagData

class SearchDaoTest : DatabaseTest() {
    private val searchDao = db.searchDao()

    @Test
    fun findsTagsInsideTheirName() = runBlocking {
        val groceries = db.tagDataDao().insert(TagData(name = "Groceries"))
        db.tagDataDao().insert(TagData(name = "Work"))

        assertEquals(setOf(groceries), searchDao.matches("cerie").tags)
    }

    @Test
    fun ignoresAccents() = runBlocking {
        val cafe = db.tagDataDao().insert(TagData(name = "Café"))

        assertEquals(setOf(cafe), searchDao.matches("cafe").tags)
    }

    @Test
    fun findsPlacesByNameOrAddress() = runBlocking {
        val home = db.locationDao().insert(Place(name = "Home", address = "1 Elm Street"))
        val office = db.locationDao().insert(Place(name = "Office", address = "9 Oak Avenue"))

        assertEquals(setOf(home), searchDao.matches("elm st").places)
        assertEquals(setOf(office), searchDao.matches("offi").places)
    }

    @Test
    fun findsListsByName() = runBlocking {
        db.caldavDao().insert(CaldavCalendar(uuid = "a", name = "Shopping"))
        db.caldavDao().insert(CaldavCalendar(uuid = "b", name = "Chores"))

        val shopping = db.caldavDao().getCalendar("a")!!.id
        assertEquals(setOf(shopping), searchDao.matches("SHOP").lists)
    }

    @Test
    fun findsSavedFiltersByTitle() = runBlocking {
        val urgent = db.filterDao().insert(Filter(title = "Urgent stuff", sql = "WHERE 1"))
        db.filterDao().insert(Filter(title = "Someday", sql = "WHERE 1"))

        assertEquals(setOf(urgent), searchDao.matches("gent").filters)
    }

    @Test
    fun followsListRenamesThroughInsertOrReplace() = runBlocking {
        db.caldavDao().insert(CaldavCalendar(uuid = "a", name = "Shopping"))
        val list = db.caldavDao().getCalendar("a")!!

        db.caldavDao().insertOrReplace(list.copy(name = "Chores"))

        assertEquals(emptySet<Long>(), searchDao.matches("shop").lists)
        assertEquals(setOf(list.id), searchDao.matches("chor").lists)
    }

    @Test
    fun followsRenames() = runBlocking {
        val id = db.tagDataDao().insert(TagData(name = "Groceries"))

        db.tagDataDao().update(TagData(id = id, name = "Errands"))

        assertEquals(emptySet<Long>(), searchDao.matches("groc").tags)
        assertEquals(setOf(id), searchDao.matches("rrand").tags)
    }

    @Test
    fun shortQueriesStillMatch() = runBlocking {
        val id = db.tagDataDao().insert(TagData(name = "Q4"))

        assertEquals(setOf(id), searchDao.matches("q4").tags)
    }

    @Test
    fun shortQueriesIgnoreAccents() = runBlocking {
        val tag = db.tagDataDao().insert(TagData(name = "\u00C9t\u00E9"))
        val place = db.locationDao().insert(Place(name = "Home", address = "1 rue de l'\u00C9toile"))
        db.caldavDao().insert(CaldavCalendar(uuid = "a", name = "\u00E9t\u00E9"))
        val filter = db.filterDao().insert(Filter(title = "e\u0301te\u0301", sql = "WHERE 1"))

        val matches = searchDao.matches("et")

        assertEquals(setOf(tag), matches.tags)
        assertEquals(setOf(place), matches.places)
        assertEquals(setOf(db.caldavDao().getCalendar("a")!!.id), matches.lists)
        assertEquals(setOf(filter), matches.filters)
    }

    @Test
    fun shortQueriesFoldTheSameLettersAsTheIndex() = runBlocking {
        (('\u00C0'..'\u024F') + ('\u1E00'..'\u1EFF')).forEach {
            db.filterDao().insert(Filter(title = "1${it}2", sql = "WHERE 1"))
        }

        (('a'..'z') + listOf('\u00DF', '\u00E6', '\u00F8', '\u0142', '\u0111')).forEach {
            assertEquals("$it", searchDao.matches("1${it}2").filters, searchDao.matches("1$it").filters)
        }
    }
}
