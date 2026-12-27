package org.tasks.filters

/**
 * Drag and drop in "Customize drawer" for accounts that have list groups. [rows] are the screen's
 * rows: a [ListGroupHeader] followed by its lists, and lists without a group, per account.
 *
 * A group (with its lists) is one "block": it moves among the account's blocks, which is the
 * shared order ([AccountListGroups.order]). A list moves row by row anywhere in its account; where
 * it is dropped decides its group ([layout]): right under a group row, or between two lists of a
 * group, it is in that group; elsewhere it has no group. The same [DrawerLayout] as the drawer.
 *
 * Rows of accounts without groups, and all other rows, are not handled here (stock behaviour).
 */
object ListGroupDrag {

    /** Whether [item] is a group row or a list of an account that has groups. */
    fun handles(rows: List<FilterListItem>, item: FilterListItem): Boolean = groupedAccount(rows, item) != null

    /** Whether [source] may be dropped over [target]. */
    fun canDrop(rows: List<FilterListItem>, source: FilterListItem, target: FilterListItem): Boolean {
        if (source === target) return false
        val account = groupedAccount(rows, source) ?: return false
        if (groupedAccount(rows, target) != account) return false
        if (source is CaldavFilter) {
            return target is ListGroupHeader || (target is CaldavFilter && target.calendar.uuid != null)
        }
        val sourceKey = blockKey(rows, source) ?: return false
        val targetKey = blockKey(rows, target) ?: return false
        return sourceKey != targetKey
    }

    /**
     * The rows after dropping [source] over [target]: a list takes the target's place; a group goes before the target's block when moving up, after it when moving down. Unchanged
     * if that drop is not allowed.
     */
    fun move(rows: List<FilterListItem>, source: FilterListItem, target: FilterListItem): List<FilterListItem> {
        if (!canDrop(rows, source, target)) return rows
        val from = rows.indexOfFirst { it === source }
        val to = rows.indexOfFirst { it === target }
        if (from < 0 || to < 0) return rows
        if (source is CaldavFilter) {
            return rows.toMutableList().apply { add(to, removeAt(from)) }
        }
        val block = span(rows, from)
        val targetBlock = span(rows, to)
        val moving = rows.subList(block.first, block.last + 1)
        val rest = rows.filterIndexed { index, _ -> index !in block }
        val anchor = if (to > from) {
            rest.indexOfFirst { it === rows[targetBlock.last] } + 1
        } else {
            rest.indexOfFirst { it === rows[targetBlock.first] }
        }
        return rest.toMutableList().apply { addAll(anchor, moving) }
    }

    /** The account's shared order as shown in [rows]: group and ungrouped list keys. */
    fun blockOrder(rows: List<FilterListItem>, accountUuid: String): List<String> =
        rows
            .filter { groupedAccount(rows, it) == accountUuid }
            .mapNotNull { blockKey(rows, it) }
            .distinct()

    /**
     * The account's blocks as shown in [rows], after list [moved] (if any) was dragged there. The
     * other lists keep their group. [moved] is in a group when the row above it is that group's
     * row, or when the rows above and below it are lists of that group; at the end of a group
     * (a list of it above, something else below) it stays in the group only if it was in it.
     */
    fun layout(rows: List<FilterListItem>, accountUuid: String, moved: CaldavFilter? = null): DrawerLayout {
        val own = rows.filter { groupedAccount(rows, it) == accountUuid }
        val movedGroup = moved?.let { movedGroup(rows, own, it) }
        fun groupIdOf(row: CaldavFilter): String? =
            if (row === moved) movedGroup else groupOf(rows, row)?.group?.id
        return DrawerLayout(
            own.mapNotNull { row ->
                when (row) {
                    is ListGroupHeader -> DrawerLayout.GroupBlock(
                        row.group.id,
                        own.filterIsInstance<CaldavFilter>()
                            .filter { groupIdOf(it) == row.group.id }
                            .mapNotNull { it.calendar.uuid },
                    )
                    is CaldavFilter -> row.calendar.uuid
                        ?.takeIf { groupIdOf(row) == null }
                        ?.let { DrawerLayout.ListBlock(it) }
                    else -> null
                }
            }
        )
    }

    private fun movedGroup(rows: List<FilterListItem>, own: List<FilterListItem>, moved: CaldavFilter): String? {
        val index = own.indexOfFirst { it === moved }
        if (index < 0) return groupOf(rows, moved)?.group?.id
        val above = own.getOrNull(index - 1)
        val below = own.getOrNull(index + 1)
        val original = groupOf(rows, moved)?.group?.id
        return when (above) {
            is ListGroupHeader -> above.group.id
            is CaldavFilter -> groupOf(rows, above)?.group?.id?.takeIf { group ->
                (below is CaldavFilter && below !== moved && groupOf(rows, below)?.group?.id == group) ||
                    original == group
            }
            else -> null
        }
    }

    /** The account's lists in the order of [rows]. */
    fun lists(rows: List<FilterListItem>, accountUuid: String): List<CaldavFilter> =
        rows.filterIsInstance<CaldavFilter>().filter { it.account.uuid == accountUuid }

    /** Account uuid of [item] if it is a group row or a list of an account that has groups. */
    fun groupedAccount(rows: List<FilterListItem>, item: FilterListItem): String? = when (item) {
        is ListGroupHeader -> item.accountUuid
        is CaldavFilter -> item.account.uuid?.takeIf { uuid ->
            rows.any { it is ListGroupHeader && it.accountUuid == uuid }
        }
        else -> null
    }

    /** The group row whose group [filter] is in, if any. */
    fun groupOf(rows: List<FilterListItem>, filter: CaldavFilter): ListGroupHeader? {
        val uuid = filter.calendar.uuid ?: return null
        return rows.firstOrNull { row ->
            row is ListGroupHeader &&
                row.accountUuid == filter.account.uuid &&
                row.children.any { (it as? CaldavFilter)?.calendar?.uuid == uuid }
        } as ListGroupHeader?
    }

    private fun blockKey(rows: List<FilterListItem>, item: FilterListItem): String? = when (item) {
        is ListGroupHeader -> AccountListGroups.groupKey(item.group.id)
        is CaldavFilter -> item.calendar.uuid?.let { uuid ->
            groupOf(rows, item)?.let { AccountListGroups.groupKey(it.group.id) }
                ?: AccountListGroups.listKey(uuid)
        }
        else -> null
    }

    /** The rows of the block that row [index] is in. */
    private fun span(rows: List<FilterListItem>, index: Int): IntRange {
        val key = blockKey(rows, rows[index])
        var start = index
        while (start > 0 && blockKey(rows, rows[start - 1]) == key) start--
        var end = index
        while (end < rows.lastIndex && blockKey(rows, rows[end + 1]) == key) end++
        return start..end
    }
}
