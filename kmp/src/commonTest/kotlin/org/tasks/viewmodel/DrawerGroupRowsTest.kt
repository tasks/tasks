package org.tasks.viewmodel

import kotlinx.coroutines.test.runTest
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.AccountListGroups
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.ListGroup
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.withListGroups
import kotlin.test.Test
import kotlin.test.assertEquals

class DrawerGroupRowsTest {
    private val account = CaldavAccount(uuid = "acc")

    private fun list(uuid: String, count: Int) = CaldavFilter(
        calendar = CaldavCalendar(uuid = uuid, name = uuid, account = "acc"),
        account = account,
        count = count,
    )

    private val a = list("a", 3)
    private val b = list("b", 4)
    private val c = list("c", 5)

    private val header = NavigationDrawerSubheader(
        "Account", false, false, NavigationDrawerSubheader.SubheaderType.CALDAV, "1", 0,
    )

    private suspend fun rows(items: List<FilterListItem>): List<DrawerItem> =
        items.withGroupRows(
            toDrawerItem = { item ->
                when (item) {
                    is Filter -> DrawerItem.Filter(title = item.title, icon = null, count = item.count, filter = item)
                    is NavigationDrawerSubheader -> DrawerItem.Header(
                        title = item.title ?: "",
                        collapsed = item.isCollapsed,
                        hasError = false,
                        canAdd = false,
                        hasChildren = true,
                        header = item,
                    )
                    else -> throw IllegalArgumentException()
                }
            },
            count = { it.count },
        )

    @Test
    fun listsInAnOpenGroupAreIndentedAndTheGroupHasNoCount() = runTest {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g", "Home")),
            lists = mapOf("a" to "g", "b" to "g"),
        )
        val rows = rows(listOf(header) + listOf(a, b, c).withListGroups("acc", groups))

        assertEquals(
            listOf("Account", "Home", "a", "b", "c"),
            rows.map { it.title() },
        )
        assertEquals(DrawerItem.Group("Home", collapsed = false, count = 0, accountUuid = "acc", groupId = "g", canMoveDown = true, lists = listOf("a", "b")), rows[1])
        assertEquals(listOf(true, true, false), rows.drop(2).map { (it as DrawerItem.Filter).indented })
    }

    @Test
    fun aCollapsedGroupShowsTheSumOfItsLists() = runTest {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g", "Home", collapsed = true)),
            lists = mapOf("a" to "g", "b" to "g"),
        )
        val rows = rows(listOf(header) + listOf(a, b, c).withListGroups("acc", groups))

        assertEquals(listOf("Account", "Home", "c"), rows.map { it.title() })
        assertEquals(7, (rows[1] as DrawerItem.Group).count)
        assertEquals(false, (rows[2] as DrawerItem.Filter).indented)
    }

    @Test
    fun withoutGroupsNothingIsIndented() = runTest {
        val rows = rows(listOf(header, a, b))
        assertEquals(listOf(false, false), rows.drop(1).map { (it as DrawerItem.Filter).indented })
    }

    private fun DrawerItem.title() = when (this) {
        is DrawerItem.Filter -> title
        is DrawerItem.Header -> title
        is DrawerItem.Group -> title
        DrawerItem.SignIn -> "sign in"
    }
}
