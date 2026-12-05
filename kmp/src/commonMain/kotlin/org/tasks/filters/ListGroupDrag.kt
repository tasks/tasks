package org.tasks.filters

/**
 * Drag and drop in "Customize drawer" for accounts that have list groups. [rows] are the screen's
 * rows: a [ListGroupHeader] followed by its lists, and lists without a group, per account.
 *
 * A group (with its lists) and a list without a group are each one "block": they move among the
 * account's blocks, which is the shared order ([AccountListGroups.order]). A list in a group
 * moves only among the lists of that group (the usual list order); it cannot be dragged into or
 * out of a group, the "Group" choice in the list settings does that.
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
        val sourceGroup = (source as? CaldavFilter)?.let { groupOf(rows, it) }
        if (sourceGroup != null) {
            return target is CaldavFilter && groupOf(rows, target)?.group?.id == sourceGroup.group.id
        }
        val sourceKey = blockKey(rows, source) ?: return false
        val targetKey = blockKey(rows, target) ?: return false
        return sourceKey != targetKey
    }

    /**
     * The rows after dropping [source] over [target]: a list in a group takes the target's place;
     * a block goes before the target's block when moving up, after it when moving down. Unchanged
     * if that drop is not allowed.
     */
    fun move(rows: List<FilterListItem>, source: FilterListItem, target: FilterListItem): List<FilterListItem> {
        if (!canDrop(rows, source, target)) return rows
        val from = rows.indexOfFirst { it === source }
        val to = rows.indexOfFirst { it === target }
        if (from < 0 || to < 0) return rows
        if (source is CaldavFilter && groupOf(rows, source) != null) {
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
