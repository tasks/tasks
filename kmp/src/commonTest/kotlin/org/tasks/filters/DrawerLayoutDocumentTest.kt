package org.tasks.filters

import org.tasks.data.NO_ORDER
import org.tasks.filters.AccountListGroups.Companion.groupKey
import org.tasks.filters.AccountListGroups.Companion.listKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrawerLayoutDocumentTest {

    private val work = ListGroup("g-work", "Work")
    private val home = ListGroup("g-home", "Home", collapsed = true)

    private fun cal(uuid: String, uid: String, order: Int = NO_ORDER, name: String = uid) =
        LayoutCalendar(uuid = uuid, uid = uid, order = order, name = name)

    private val calendars = listOf(cal("u1", "c1"), cal("u2", "c2"), cal("u3", "c3"))

    private val local = LocalLayout(
        groups = AccountListGroups(
            groups = listOf(work, home),
            lists = mapOf("u1" to work.id, "u2" to home.id),
            ordered = true,
            order = listOf(groupKey(home.id), listKey("u3"), groupKey(work.id)),
        ),
        calendars = calendars,
    )

    @Test
    fun keyedByCollectionUid() {
        val doc = local.toDocument(base = null, known = null)
        assertEquals(listOf(LayoutGroup(home.id, "Home"), LayoutGroup(work.id, "Work")), doc.groups)
        assertEquals(mapOf("c1" to work.id, "c2" to home.id), doc.lists)
        assertEquals(listOf(groupKey(home.id), listKey("c3"), groupKey(work.id)), doc.order)
        assertNull(doc.listOrder)
    }

    @Test
    fun collapsedStateIsNotSynced() {
        val doc = local.toDocument(null, null)
        assertTrue(doc.groups.all { it.collapsed == null })
        assertFalse(doc.encode().contains("collapsed\":true"))
    }

    @Test
    fun serializationRoundTrip() {
        val doc = local.toDocument(null, null).copy(listOrder = listOf("c2", "c1"), mtime = 42)
        val json = doc.encode()
        assertTrue(json.contains("\"v\":1"))
        assertTrue(json.contains("\"mtime\":42"))
        assertEquals(DrawerLayoutDocument.Decoded.Ok(doc.normalized()), DrawerLayoutDocument.decode(json))
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val decoded = DrawerLayoutDocument.decode("""{"v":1,"groups":[{"id":"a","name":"A","icon":"x"}],"future":true}""")
        assertEquals(listOf(LayoutGroup("a", "A")), assertIs<DrawerLayoutDocument.Decoded.Ok>(decoded).document.groups)
    }

    @Test
    fun newerVersionIsNotRead() {
        assertEquals(DrawerLayoutDocument.Decoded.Newer(2), DrawerLayoutDocument.decode("""{"v":2,"groups":"other"}"""))
    }

    @Test
    fun unreadable() {
        assertEquals(DrawerLayoutDocument.Decoded.Unreadable, DrawerLayoutDocument.decode("not json"))
        assertEquals(DrawerLayoutDocument.Decoded.Unreadable, DrawerLayoutDocument.decode("""{"groups":[]}"""))
        assertEquals(DrawerLayoutDocument.Decoded.Unreadable, DrawerLayoutDocument.decode(null))
    }

    @Test
    fun emptyWithoutGroupsAndOrder() {
        val none = LocalLayout(AccountListGroups(), calendars).toDocument(null, null)
        assertTrue(none.isEmpty)
        val ordered = LocalLayout(AccountListGroups(), listOf(cal("u1", "c1", 1), cal("u2", "c2", 0))).toDocument(null, null)
        assertFalse(ordered.isEmpty)
        assertEquals(listOf("c2", "c1"), ordered.listOrder)
        assertNull(ordered.order)
    }

    @Test
    fun listsNotHereAreKept() {
        val base = DrawerLayoutDocument(
            groups = listOf(LayoutGroup(work.id, "Work"), LayoutGroup(home.id, "Home")),
            lists = mapOf("c1" to work.id, "c2" to home.id, "elsewhere" to work.id),
            order = listOf(groupKey(home.id), listKey("other"), listKey("c3"), groupKey(work.id)),
            listOrder = listOf("c1", "elsewhere", "c2"),
        )
        val withOrder = local.copy(calendars = listOf(cal("u1", "c1", 0), cal("u2", "c2", 1), cal("u3", "c3")))
        val doc = withOrder.toDocument(base, known = setOf("c1", "c2", "c3"))
        assertEquals(work.id, doc.lists["elsewhere"])
        assertEquals(listOf(groupKey(home.id), listKey("other"), listKey("c3"), groupKey(work.id)), doc.order)
        assertEquals(listOf("c1", "elsewhere", "c2"), doc.listOrder)
        assertTrue(doc.sameLayout(base))
    }

    @Test
    fun listsThatLeftAreDropped() {
        val base = local.toDocument(null, null)
        val gone = local.copy(calendars = calendars.filter { it.uid != "c1" })
        val doc = gone.toDocument(base, known = setOf("c1", "c2", "c3"))
        assertFalse("c1" in doc.lists)
    }

    @Test
    fun arrivedListTakesItsPlaceFromTheDocument() {
        val base = DrawerLayoutDocument(
            groups = listOf(LayoutGroup(work.id, "Work")),
            lists = mapOf("c1" to work.id, "new" to work.id),
            order = listOf(groupKey(work.id), listKey("c2")),
            listOrder = listOf("new", "c1"),
        )
        // "new" arrived since the last sync; this device put it nowhere yet
        val here = LocalLayout(
            groups = AccountListGroups(listOf(work), mapOf("u1" to work.id), ordered = true, order = listOf(groupKey(work.id), listKey("u2"))),
            calendars = listOf(cal("u1", "c1", 0), cal("u2", "c2"), cal("un", "new")),
        )
        val doc = here.toDocument(base, known = setOf("c1", "c2"))
        assertTrue(doc.sameLayout(base))
        val applied = here.apply(doc)
        assertEquals(work.id, applied.groups.lists["un"])
        assertEquals(mapOf("un" to 0, "u1" to 1), applied.orders)
    }

    @Test
    fun applyThenExportIsTheSame() {
        val doc = DrawerLayoutDocument(
            groups = listOf(LayoutGroup("b", "B"), LayoutGroup("a", "A")),
            lists = mapOf("c1" to "a", "away" to "b"),
            order = listOf(listKey("c3"), groupKey("b"), listKey("c2"), groupKey("a")),
            listOrder = listOf("c3", "away", "c1", "c2"),
        )
        val here = LocalLayout(AccountListGroups(), calendars)
        val applied = here.apply(doc)
        assertEquals(mapOf("u3" to 0, "u1" to 1, "u2" to 2), applied.orders)
        val after = here.copy(
            groups = ListGroupStore.decode(ListGroupStore.encode(applied.groups)),
            calendars = calendars.map { it.copy(order = applied.orders[it.uuid] ?: it.order) },
        )
        assertTrue(after.toDocument(doc, known = calendars.map { it.uid }.toSet()).sameLayout(doc))
    }

    @Test
    fun applyKeepsFoldedStateHere() {
        val doc = local.toDocument(null, null).copy(groups = listOf(LayoutGroup(home.id, "Home!"), LayoutGroup("new", "New")))
        val applied = local.apply(doc)
        assertEquals(listOf(ListGroup(home.id, "Home!", collapsed = true), ListGroup("new", "New")), applied.groups.groups)
    }

    @Test
    fun applyWithoutGroupsHasNoBlockOrder() {
        val applied = local.apply(DrawerLayoutDocument(listOrder = listOf("c2")))
        assertTrue(applied.groups.groups.isEmpty())
        assertNull(applied.groups.order)
        assertEquals(mapOf("u2" to 0), applied.orders)
    }

    // merge

    private val base = DrawerLayoutDocument(
        groups = listOf(LayoutGroup("a", "A"), LayoutGroup("b", "B")),
        lists = mapOf("c1" to "a", "c2" to "b"),
        order = listOf(groupKey("a"), groupKey("b"), listKey("c3")),
        listOrder = listOf("c1", "c2", "c3"),
    ).normalized()

    private fun merge(local: DrawerLayoutDocument, remote: DrawerLayoutDocument?, base: DrawerLayoutDocument? = this.base) =
        mergeLayouts(base, local, remote).document

    @Test
    fun onlyRemoteChanged() {
        val remote = base.copy(groups = listOf(LayoutGroup("a", "A2"), LayoutGroup("b", "B")), listOrder = listOf("c3", "c1", "c2"))
        assertTrue(merge(base, remote).sameLayout(remote))
    }

    @Test
    fun onlyLocalChanged() {
        val local = base.copy(lists = mapOf("c1" to "b", "c2" to "b"))
        assertTrue(merge(local, base).sameLayout(local))
    }

    @Test
    fun renamesOnBothSidesLocalWins() {
        val local = base.copy(groups = listOf(LayoutGroup("a", "Mine"), LayoutGroup("b", "B")))
        val remote = base.copy(groups = listOf(LayoutGroup("a", "Theirs"), LayoutGroup("b", "B2")))
        val merged = merge(local, remote)
        assertEquals(listOf("Mine", "B2"), merged.groups.map { it.name })
    }

    @Test
    fun groupsAddedOnBothSidesAndDeletedOnOne() {
        val local = base.copy(
            groups = listOf(LayoutGroup("a", "A"), LayoutGroup("b", "B"), LayoutGroup("x", "X")),
            order = listOf(groupKey("x"), groupKey("a"), groupKey("b"), listKey("c3")),
        )
        val remote = base.copy(
            groups = listOf(LayoutGroup("a", "A"), LayoutGroup("y", "Y")),
            lists = mapOf("c1" to "a", "c2" to "y"),
            order = listOf(groupKey("a"), groupKey("y"), listKey("c3")),
        )
        val merged = merge(local, remote)
        assertEquals(listOf("x", "a", "y"), merged.groups.map { it.id })
        assertEquals(mapOf("c1" to "a", "c2" to "y"), merged.lists)
        assertEquals(listOf(groupKey("x"), groupKey("a"), listKey("c3"), groupKey("y")), merged.order)
    }

    @Test
    fun entriesOfADeletedGroupAreDropped() {
        // remote deleted b; local put c3 into b meanwhile
        val local = base.copy(lists = mapOf("c1" to "a", "c2" to "b", "c3" to "b"))
        val remote = base.copy(groups = listOf(LayoutGroup("a", "A")), lists = mapOf("c1" to "a"))
        val merged = merge(local, remote)
        assertEquals(listOf("a"), merged.groups.map { it.id })
        assertEquals(mapOf("c1" to "a"), merged.lists)
    }

    @Test
    fun membershipPerList() {
        val local = base.copy(lists = mapOf("c1" to "b", "c2" to "b"))      // c1 moved here
        val remote = base.copy(lists = mapOf("c1" to "a", "c3" to "a"))     // c2 out, c3 in there
        assertEquals(mapOf("c1" to "b", "c3" to "a"), merge(local, remote).lists)
    }

    @Test
    fun membershipChangedOnBothSidesLocalWins() {
        val local = base.copy(lists = mapOf("c1" to "b", "c2" to "b"))
        val remote = base.copy(lists = mapOf("c2" to "b"))
        assertEquals("b", merge(local, remote).lists["c1"])
    }

    @Test
    fun orderLocalWinsThenRemoteAdditions() {
        val local = base.copy(listOrder = listOf("c3", "c2", "c1"))
        val remote = base.copy(listOrder = listOf("c1", "c4", "c2", "c3", "c5"))
        assertEquals(listOf("c3", "c2", "c1", "c4", "c5"), merge(local, remote).listOrder)
    }

    @Test
    fun orderWithoutWhatTheServerRemoved() {
        assertEquals(listOf("c3", "c1"), mergeKeys(listOf("c1", "c2", "c3"), listOf("c3", "c2", "c1"), listOf("c1", "c3")))
        assertEquals(listOf("c2", "c1"), mergeKeys(listOf("c1", "c2", "c3"), listOf("c2", "c1"), listOf("c3", "c1", "c2")))
    }

    @Test
    fun neverSyncedSameNameIsSameGroup() {
        val local = DrawerLayoutDocument(
            groups = listOf(LayoutGroup("mine", "work "), LayoutGroup("solo", "Solo")),
            lists = mapOf("c1" to "mine"),
        )
        val remote = DrawerLayoutDocument(groups = listOf(LayoutGroup("theirs", "Work")), lists = mapOf("c2" to "theirs"))
        val merged = mergeLayouts(null, local, remote)
        assertEquals(mapOf("mine" to "theirs"), merged.idMap)
        assertEquals(setOf("theirs", "solo"), merged.document.groups.map { it.id }.toSet())
        assertEquals(mapOf("c1" to "theirs", "c2" to "theirs"), merged.document.lists)
    }

    @Test
    fun newInstallTakesTheServer() {
        val empty = LocalLayout(AccountListGroups(), calendars).toDocument(null, null)
        assertTrue(mergeLayouts(null, empty, base).document.sameLayout(base))
    }

    @Test
    fun noRemoteDocument() {
        val local = base.copy(listOrder = listOf("c2"))
        assertTrue(merge(local, null).sameLayout(local))
    }

    @Test
    fun interleaveKeepsPositions() {
        assertEquals(listOf("x", "a", "y", "b", "z"), interleave(listOf("a", "b"), listOf("x", "a", "y", "b", "z")) { true })
        assertEquals(listOf("b", "a", "y"), interleave(listOf("b", "a"), listOf("a", "y", "b")) { it == "y" })
        assertEquals(listOf("a"), interleave(listOf("a"), null) { true })
    }
}
