package org.tasks.compose.drawer

import org.tasks.filters.AccountListGroups
import org.tasks.filters.CaldavFilter
import org.tasks.filters.DrawerLayout

/**
 * Drag and drop in the navigation drawer, for accounts that have list groups. [items] are the
 * drawer rows as shown: a [DrawerItem.Group] followed by its lists (indented) unless collapsed, and
 * lists without a group. Rows of accounts without groups are never dragged (stock drawer).
 *
 * The drop is worked out from the row under the finger ([over]) and where on that row it is
 * ([fraction], 0 = top, 1 = bottom). The result is a [DrawerLayout] move; nothing here is stored.
 */
object DrawerDrag {

    sealed interface Move {
        data class List(val calendar: String, val drop: DrawerLayout.ListDrop) : Move
        data class Block(val key: String, val before: String?) : Move
    }

    /** An insert line at the top ([below] false) or the bottom of row [index]. */
    data class Line(val index: Int, val below: Boolean)

    data class Drop(
        val move: Move,
        /** The group the list would go into: shown highlighted. */
        val highlightGroup: String? = null,
        val line: Line? = null,
    )

    /** Account uuid of [item] if it is a group row or a list of an account that has groups. */
    fun groupedAccount(items: List<DrawerItem>, item: DrawerItem): String? = when (item) {
        is DrawerItem.Group -> item.accountUuid
        is DrawerItem.Filter -> (item.filter as? CaldavFilter)
            ?.takeIf { it.calendar.uuid != null }
            ?.account?.uuid
            ?.takeIf { uuid -> items.any { it is DrawerItem.Group && it.accountUuid == uuid } }
        else -> null
    }

    /** Whether a long press on row [index] starts a drag. */
    fun canDrag(items: List<DrawerItem>, index: Int): Boolean =
        items.getOrNull(index)?.let { groupedAccount(items, it) } != null

    /** The account's blocks as the drawer shows them (collapsed groups with all their lists). */
    fun layout(items: List<DrawerItem>, account: String): DrawerLayout =
        DrawerLayout(
            items.mapIndexedNotNull { index, item ->
                when {
                    groupedAccount(items, item) != account -> null
                    item is DrawerItem.Group -> DrawerLayout.GroupBlock(item.groupId, item.lists)
                    item is DrawerItem.Filter && groupAt(items, index) == null ->
                        DrawerLayout.ListBlock(calendarOf(item)!!)
                    else -> null
                }
            }
        )

    /** The layout after [move]. */
    fun apply(items: List<DrawerItem>, account: String, move: Move): DrawerLayout =
        layout(items, account).let { layout ->
            when (move) {
                is Move.List -> layout.movedList(move.calendar, move.drop)
                is Move.Block -> layout.movedBlock(move.key, move.before)
            }
        }

    /**
     * Where row [dragged] lands when the finger is over row [over] ([items].size: below the last
     * row) at [fraction] of its height. Null: no drop there.
     */
    fun target(items: List<DrawerItem>, dragged: Int, over: Int, fraction: Float): Drop? {
        val source = items.getOrNull(dragged) ?: return null
        val account = groupedAccount(items, source) ?: return null
        if (over == dragged) return null
        val item = items.getOrNull(over)
        val layout = layout(items, account)
        if (item == null || groupedAccount(items, item) != account) {
            // The top half of the first row after the account's last row: the end of the account,
            // outside any group.
            val previous = items.getOrNull(over - 1)
            if ((item == null || fraction < 0.5f) && previous != null && groupedAccount(items, previous) == account) {
                return Drop(move(source, layout, ungroupedBefore = null), line = Line(over - 1, below = true))
            }
            return null
        }
        return if (source is DrawerItem.Group) {
            blockTarget(items, layout, source, over, fraction)
        } else {
            listTarget(items, layout, calendarOf(source)!!, over, fraction)
        }
    }

    private fun move(source: DrawerItem, layout: DrawerLayout, ungroupedBefore: String?): Move =
        when (source) {
            is DrawerItem.Group -> Move.Block(AccountListGroups.groupKey(source.groupId), ungroupedBefore)
            else -> Move.List(calendarOf(source)!!, DrawerLayout.ListDrop.Ungrouped(ungroupedBefore))
        }

    private fun listTarget(
        items: List<DrawerItem>,
        layout: DrawerLayout,
        calendar: String,
        over: Int,
        fraction: Float,
    ): Drop? {
        val item = items[over]
        if (item is DrawerItem.Group) {
            // The top edge of a group row: just above the group, outside it.
            if (fraction < 0.25f) {
                return Drop(
                    Move.List(calendar, DrawerLayout.ListDrop.Ungrouped(AccountListGroups.groupKey(item.groupId))),
                    line = Line(over, below = false),
                )
            }
            // On the group row: into the group, first in it; at the end if it is folded.
            val members = layout.groupMembers(item.groupId)
            return if (item.collapsed || members.isEmpty()) {
                Drop(Move.List(calendar, DrawerLayout.ListDrop.InGroup(item.groupId)), highlightGroup = item.groupId)
            } else {
                Drop(
                    Move.List(calendar, DrawerLayout.ListDrop.InGroup(item.groupId, members.first())),
                    highlightGroup = item.groupId,
                    line = Line(over, below = true),
                )
            }
        }
        val target = calendarOf(item) ?: return null
        val group = groupAt(items, over)
        return if (group != null) {
            val members = layout.groupMembers(group.groupId)
            val before = if (fraction < 0.5f) target else members.getOrNull(members.indexOf(target) + 1)
            Drop(
                Move.List(calendar, DrawerLayout.ListDrop.InGroup(group.groupId, before)),
                highlightGroup = group.groupId,
                line = Line(over, below = fraction >= 0.5f),
            )
        } else {
            val key = AccountListGroups.listKey(target)
            val before = if (fraction < 0.5f) key else layout.keyAfter(key)
            Drop(
                Move.List(calendar, DrawerLayout.ListDrop.Ungrouped(before)),
                line = Line(over, below = fraction >= 0.5f),
            )
        }
    }

    private fun blockTarget(
        items: List<DrawerItem>,
        layout: DrawerLayout,
        source: DrawerItem.Group,
        over: Int,
        fraction: Float,
    ): Drop? {
        val key = AccountListGroups.groupKey(source.groupId)
        val range = blockRange(items, over)
        val target = blockKey(items, over) ?: return null
        if (target == key) return null
        // Over the upper half of the block (all its rows): before it, otherwise after it.
        val upper = (over - range.first + fraction) < (range.last - range.first + 1) / 2f
        return if (upper) {
            Drop(Move.Block(key, target), line = Line(range.first, below = false))
        } else {
            Drop(Move.Block(key, layout.keyAfter(target)), line = Line(range.last, below = true))
        }
    }

    private fun DrawerLayout.groupMembers(groupId: String): List<String> =
        blocks.filterIsInstance<DrawerLayout.GroupBlock>().firstOrNull { it.groupId == groupId }?.lists.orEmpty()

    private fun DrawerLayout.keyAfter(key: String): String? =
        order.indexOf(key).takeIf { it >= 0 }?.let { order.getOrNull(it + 1) }

    /** The group a list row is shown in (an indented row under a group row), if any. */
    fun groupAt(items: List<DrawerItem>, index: Int): DrawerItem.Group? {
        val item = items.getOrNull(index) as? DrawerItem.Filter ?: return null
        if (!item.indented) return null
        for (i in index - 1 downTo 0) {
            when (val row = items[i]) {
                is DrawerItem.Group -> return row
                is DrawerItem.Filter -> if (!row.indented) return null
                else -> return null
            }
        }
        return null
    }

    /** The shared order key of the block row [index] belongs to. */
    fun blockKey(items: List<DrawerItem>, index: Int): String? = when (val item = items.getOrNull(index)) {
        is DrawerItem.Group -> AccountListGroups.groupKey(item.groupId)
        is DrawerItem.Filter -> groupAt(items, index)?.let { AccountListGroups.groupKey(it.groupId) }
            ?: calendarOf(item)?.let { AccountListGroups.listKey(it) }
        else -> null
    }

    /** The rows of the block row [index] is in: a group row and its shown lists, or one list. */
    fun blockRange(items: List<DrawerItem>, index: Int): IntRange {
        val key = blockKey(items, index) ?: return index..index
        var start = index
        while (start > 0 && blockKey(items, start - 1) == key) start--
        var end = index
        while (end < items.lastIndex && blockKey(items, end + 1) == key) end++
        return start..end
    }

    private fun calendarOf(item: DrawerItem): String? =
        ((item as? DrawerItem.Filter)?.filter as? CaldavFilter)?.calendar?.uuid
}
