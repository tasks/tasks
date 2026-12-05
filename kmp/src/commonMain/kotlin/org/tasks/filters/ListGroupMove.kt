package org.tasks.filters

/**
 * One account's place in the drawer as "blocks", in the shared order: a group with its lists (in
 * the usual list order), or a list without a group. Moves by drag and drop work on this; the result
 * is stored as the shared order and group membership ([AccountListGroups.withLayout]) plus the
 * usual list order field ([lists]). Both the drawer and Customize drawer use it.
 */
data class DrawerLayout(val blocks: List<DrawerBlock>) {

    sealed interface DrawerBlock {
        val key: String
    }

    data class GroupBlock(val groupId: String, val lists: List<String>) : DrawerBlock {
        override val key get() = AccountListGroups.groupKey(groupId)
    }

    data class ListBlock(val calendar: String) : DrawerBlock {
        override val key get() = AccountListGroups.listKey(calendar)
    }

    /** All calendar uuids in the order shown (group lists inside their group). */
    val lists: List<String>
        get() = blocks.flatMap {
            when (it) {
                is GroupBlock -> it.lists
                is ListBlock -> listOf(it.calendar)
            }
        }

    val order: List<String> get() = blocks.map { it.key }

    fun groupOf(calendar: String): String? =
        blocks.firstOrNull { it is GroupBlock && calendar in it.lists }?.let { (it as GroupBlock).groupId }

    /** Where a dragged list goes. */
    sealed interface ListDrop {
        /** Into group [groupId], before [before] (one of its lists), or at the end if null. */
        data class InGroup(val groupId: String, val before: String? = null) : ListDrop

        /** Out of any group, before block [before] ([DrawerBlock.key]), or at the end if null. */
        data class Ungrouped(val before: String? = null) : ListDrop
    }

    /** With list [calendar] moved to [drop]. Unchanged if the list or the target is unknown. */
    fun movedList(calendar: String, drop: ListDrop): DrawerLayout {
        if (calendar !in lists) return this
        if (drop is ListDrop.InGroup && blocks.none { it is GroupBlock && it.groupId == drop.groupId }) return this
        if (drop is ListDrop.InGroup && drop.before == calendar) return this
        if (drop is ListDrop.Ungrouped && drop.before == AccountListGroups.listKey(calendar)) return this
        // Take it out first.
        val without = blocks.mapNotNull { block ->
            when (block) {
                is GroupBlock -> block.copy(lists = block.lists - calendar)
                is ListBlock -> block.takeIf { it.calendar != calendar }
            }
        }
        val result = when (drop) {
            is ListDrop.InGroup -> without.map { block ->
                if (block is GroupBlock && block.groupId == drop.groupId) {
                    val index = drop.before?.let { block.lists.indexOf(it) }?.takeIf { it >= 0 } ?: block.lists.size
                    block.copy(lists = block.lists.toMutableList().apply { add(index, calendar) })
                } else {
                    block
                }
            }
            is ListDrop.Ungrouped -> {
                val index = drop.before?.let { key -> without.indexOfFirst { it.key == key } }
                    ?.takeIf { it >= 0 } ?: without.size
                without.toMutableList().apply { add(index, ListBlock(calendar)) }
            }
        }
        return DrawerLayout(result)
    }

    /** With block [key] (a group or a list without a group) moved before block [before], or to the end. */
    fun movedBlock(key: String, before: String?): DrawerLayout {
        if (key == before) return this
        val block = blocks.firstOrNull { it.key == key } ?: return this
        val rest = blocks - block
        val index = before?.let { b -> rest.indexOfFirst { it.key == b } }?.takeIf { it >= 0 } ?: rest.size
        return DrawerLayout(rest.toMutableList().apply { add(index, block) })
    }

    companion object {
        /**
         * The layout the drawer shows for [groups], given the account's lists ([calendars], uuids)
         * in their usual drawer order. Same as [withListGroups], with collapsed groups' lists too.
         */
        fun of(groups: AccountListGroups, calendars: List<String>): DrawerLayout {
            val value = groups.inManualOrder()
            val groupIds = value.groups.mapTo(HashSet()) { it.id }
            val ungrouped = calendars.filter { value.groupOf(it) == null }
            return DrawerLayout(
                value.blockOrder(ungrouped).mapNotNull { key ->
                    AccountListGroups.groupOfKey(key)?.takeIf { it in groupIds }?.let { id ->
                        GroupBlock(id, calendars.filter { value.lists[it] == id })
                    } ?: AccountListGroups.listOfKey(key)?.takeIf { it in calendars }?.let { ListBlock(it) }
                }
            )
        }
    }
}

/**
 * With the group membership and shared order of [layout]. Groups and list entries not in it are
 * kept as they are (e.g. lists the screen did not show). No groups: unchanged.
 */
fun AccountListGroups.withLayout(layout: DrawerLayout): AccountListGroups {
    if (groups.isEmpty()) return this
    val shown = layout.lists.toSet()
    val membership = layout.blocks
        .filterIsInstance<DrawerLayout.GroupBlock>()
        .flatMap { block -> block.lists.map { it to block.groupId } }
        .toMap()
    return copy(lists = lists.filterKeys { it !in shown } + membership)
        .withBlockOrder(layout.order)
}
