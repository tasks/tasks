package org.tasks.compose.drawer

import org.tasks.data.OpenTaskApp
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.key

sealed class DrawerItem {
    data class Filter(
        val title: String,
        val icon: String?,
        val color: Int = 0,
        val adjustColor: Boolean = false,
        val count: Int = 0,
        val shareCount: Int = 0,
        val selected: Boolean = false,
        val indented: Boolean = false,
        val filter: org.tasks.filters.Filter,
    ) : DrawerItem() {
        override fun key() = filter.key()
    }

    data class Header(
        val title: String,
        val collapsed: Boolean,
        val hasError: Boolean = false,
        val canAdd: Boolean = false,
        val hasChildren: Boolean = true,
        val openTaskApp: OpenTaskApp? = null,
        val header: NavigationDrawerSubheader,
    ) : DrawerItem() {
        override fun key() = "header_${header.subheaderType}_${header.id}"
    }

    /** A folder of lists inside an account; on this device only. */
    data class Group(
        val title: String,
        val collapsed: Boolean,
        val count: Int = 0,
        val accountUuid: String,
        val groupId: String,
        val canMoveUp: Boolean = false,
        val canMoveDown: Boolean = false,
        /** Calendar uuids of its lists, in drawer order. */
        val lists: List<String> = emptyList(),
    ) : DrawerItem() {
        override fun key() = "group_${accountUuid}_$groupId"
    }

    data object SignIn : DrawerItem() {
        override fun key() = "sign_in"
    }

    abstract fun key(): String
}
