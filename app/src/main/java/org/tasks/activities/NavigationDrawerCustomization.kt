package org.tasks.activities

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import android.view.MenuItem
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG
import androidx.recyclerview.widget.ItemTouchHelper.Callback
import androidx.recyclerview.widget.ItemTouchHelper.Callback.makeMovementFlags
import androidx.recyclerview.widget.ItemTouchHelper.DOWN
import androidx.recyclerview.widget.ItemTouchHelper.UP
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import co.touchlab.kermit.Logger
import com.todoroo.astrid.adapter.FilterViewHolder
import com.todoroo.astrid.adapter.ListGroupViewHolder
import com.todoroo.astrid.adapter.NavigationDrawerAdapter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.tasks.LocalBroadcastManager
import org.tasks.R
import org.tasks.analytics.Firebase
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.FilterDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.listSettingsClass
import org.tasks.databinding.ActivityTagOrganizerBinding
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.FilterProvider
import org.tasks.filters.ListGroupDrag
import org.tasks.filters.ListGroupHeader
import org.tasks.filters.ListGroupStore
import org.tasks.filters.PlaceFilter
import org.tasks.filters.TagFilter
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import org.tasks.injection.ThemedInjectingAppCompatActivity
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import javax.inject.Inject

@AndroidEntryPoint
class NavigationDrawerCustomization : ThemedInjectingAppCompatActivity(), Toolbar.OnMenuItemClickListener {

    @Inject lateinit var filterProvider: FilterProvider
    @Inject lateinit var adapter: NavigationDrawerAdapter
    @Inject lateinit var localBroadcastManager: LocalBroadcastManager
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var tagDataDao: TagDataDao
    @Inject lateinit var filterDao: FilterDao
    @Inject lateinit var caldavDao: CaldavDao
    @Inject lateinit var locationDao: LocationDao
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var tagMetadataSync: TagMetadataSync
    @Inject lateinit var syncAdapters: SyncAdapters
    @Inject lateinit var tasksPreferences: TasksPreferences

    private lateinit var binding: ActivityTagOrganizerBinding
    private lateinit var toolbar: Toolbar
    private val refreshReceiver = RefreshReceiver()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityTagOrganizerBinding.inflate(layoutInflater)

        setContentView(binding.root)

        toolbar = binding.toolbar.toolbar

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val toolbarParams = toolbar.layoutParams as ViewGroup.MarginLayoutParams
            toolbarParams.topMargin = systemBars.top
            binding.recyclerView.setPadding(0, 0, 0, systemBars.bottom)
            insets
        }

        with(toolbar) {
            title = getString(R.string.customize_drawer)
            navigationIcon = getDrawable(R.drawable.ic_outline_arrow_back_24px)
            setNavigationOnClickListener { finish() }
            setOnMenuItemClickListener(this@NavigationDrawerCustomization)
            inflateMenu(R.menu.menu_nav_drawer_customization)
        }

        themeColor.applyToNavigationBar(this)

        adapter.setOnClick(this::onClick)
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
        binding.recyclerView.clipToPadding = false

        val itemTouchHelper = ItemTouchHelper(ItemTouchHelperCallback())
        itemTouchHelper.attachToRecyclerView(binding.recyclerView)
    }

    override fun onPause() {
        super.onPause()
        localBroadcastManager.unregisterReceiver(refreshReceiver)
    }

    override fun onResume() {
        super.onResume()
        localBroadcastManager.registerRefreshListReceiver(refreshReceiver)
        updateFilters()
    }

    private fun updateFilters() = lifecycleScope.launch {
        filterProvider
                .drawerCustomizationItems()
                .let { adapter.submitList(ArrayList(it)) }
    }

    private fun pushTagOrder() {
        lifecycleScope.launch {
            try {
                tagMetadataSync.markOrderDirty()
                syncAdapters.sync(SyncSource.METADATA_CHANGE)
            } catch (e: Exception) {
                Logger.e(e) { "failed to queue tag order push" }
            }
        }
    }

    private fun onClick(item: FilterListItem?) {
        when (item) {
            is CaldavFilter ->
                Intent(this@NavigationDrawerCustomization, item.account.listSettingsClass())
                        .putExtra(BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_CALENDAR, item.calendar)
                        .putExtra(BaseCaldavCalendarSettingsActivity.EXTRA_CALDAV_ACCOUNT, item.account)
                        .apply { startActivity(this) }
            is CustomFilter ->
                Intent(this, FilterSettingsActivity::class.java)
                        .putExtra(FilterSettingsActivity.TOKEN_FILTER, item)
                        .apply(this::startActivity)
            is TagFilter ->
                Intent(this, TagSettingsActivity::class.java)
                        .putExtra(TagSettingsActivity.EXTRA_TAG_DATA, item.tagData)
                        .apply(this::startActivity)
            is PlaceFilter ->
                Intent(this, PlaceSettingsActivity::class.java)
                        .putExtra(PlaceSettingsActivity.EXTRA_PLACE, item.place as Parcelable)
                        .apply(this::startActivity)
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        return if (item.itemId == R.id.reset_sort) {
            firebase.logEvent(R.string.event_settings_click, R.string.param_type to "drawer_reset")
            lifecycleScope.launch {
                filterDao.resetOrders()
                caldavDao.resetOrders()
                tagDataDao.resetOrders()
                locationDao.resetOrders()
                pushTagOrder()
                updateFilters()
            }
            true
        } else {
            false
        }
    }

    private inner class RefreshReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action
            if (LocalBroadcastManager.REFRESH == action) {
                updateFilters()
            }
        }
    }

    private inner class ItemTouchHelperCallback : Callback() {
        private var from = -1
        private var to = -1
        /** Account uuid while a group row or a list of an account with groups is dragged. */
        private var groupedAccount: String? = null
        private var groupedMoved = false
        /** The row being dragged, while [groupedAccount] is set. */
        private var groupedSource: FilterListItem? = null

        private fun RecyclerView.ViewHolder.item(): FilterListItem? = when (this) {
            is FilterViewHolder -> filter
            is ListGroupViewHolder -> group
            else -> null
        }

        /**
         * The row at this holder's position. Not the holder's own item: after a refresh the rows
         * are new (equal) objects, and unchanged rows are not bound again.
         */
        private fun RecyclerView.ViewHolder.row(): FilterListItem? =
            bindingAdapterPosition.takeIf { it in adapter.items.indices }?.let { adapter.items[it] }

        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) =
                when (viewHolder.itemViewType) {
                    0 -> {
                        val item = viewHolder.item()
                        // A list without a uuid has no place in an account's shared order.
                        if (item is CaldavFilter && item.calendar.uuid == null && ListGroupDrag.handles(adapter.items, item)) {
                            NO_MOVEMENT
                        } else {
                            ALLOW_DRAGGING
                        }
                    }
                    NavigationDrawerAdapter.GROUP_VIEW_TYPE -> ALLOW_DRAGGING
                    else -> NO_MOVEMENT
                }

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ACTION_STATE_DRAG) {
                adapter.dragging = true
                when (viewHolder) {
                    is FilterViewHolder -> viewHolder.setMoving(true)
                    is ListGroupViewHolder -> viewHolder.setMoving(true)
                }
                groupedAccount = viewHolder?.item()?.let { ListGroupDrag.groupedAccount(adapter.items, it) }
                groupedSource = viewHolder?.row()
                groupedMoved = false
            }
        }

        override fun canDropOver(
            recyclerView: RecyclerView,
            current: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean {
            if (groupedAccount == null) return true
            val source = current.row() ?: return false
            val over = target.row() ?: return false
            return ListGroupDrag.canDrop(adapter.items, source, over)
        }

        /**
         * Groups and lists of an account with groups: the rows themselves move (a group with its
         * lists), see [ListGroupDrag.move]; the result is stored when the row is dropped.
         */
        private fun moveGrouped(viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val source = viewHolder.row() ?: return false
            val over = target.row() ?: return false
            val rows = adapter.items
            val next = ListGroupDrag.move(rows, source, over)
            if (next === rows) return false
            // Turn the new row order into single moves, so the dragged row keeps its view.
            for (index in next.indices) {
                val at = rows.indexOfFirst { it === next[index] }
                if (at != index) {
                    rows.add(index, rows.removeAt(at))
                    adapter.notifyItemMoved(at, index)
                }
            }
            groupedMoved = true
            return true
        }

        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            if (groupedAccount != null) {
                return moveGrouped(viewHolder, target)
            }
            if (target !is FilterViewHolder) {
                return false
            }
            val sourceFilter = (viewHolder as FilterViewHolder).filter
            val targetFilter = target.filter
            if (sourceFilter::class.java != targetFilter::class.java) {
                return false
            }
            if (sourceFilter is CaldavFilter && targetFilter is CaldavFilter) {
                if (sourceFilter.account != targetFilter.account) {
                    return false
                }
            }
            val sourcePosition = viewHolder.adapterPosition
            if (from == -1) {
                from = sourcePosition
            }
            to = target.adapterPosition

            adapter.notifyItemMoved(sourcePosition, to)
            return true
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)

            when (viewHolder) {
                is FilterViewHolder -> viewHolder.setMoving(false)
                is ListGroupViewHolder -> viewHolder.setMoving(false)
            }

            val account = groupedAccount
            if (account != null) {
                groupedAccount = null
                if (groupedMoved) {
                    firebase.logEvent(R.string.event_settings_click, R.string.param_type to "drawer_reorder")
                    val rows = ArrayList(adapter.items)
                    val layout = ListGroupDrag.layout(rows, account, groupedSource as? CaldavFilter)
                    lifecycleScope.launch {
                        // One source of truth with the drawer: the shared order for the blocks and
                        // the groups' lists, the usual list order (as shown) inside the groups.
                        ListGroupStore(tasksPreferences).setLayout(account, layout)
                        val ids = ListGroupDrag.lists(rows, account).associate { it.calendar.uuid to it.calendar.id }
                        layout.lists.forEachIndexed { order, uuid ->
                            ids[uuid]?.let { caldavDao.setOrder(it, order) }
                        }
                        updateFilters()
                    }
                }
                groupedMoved = false
                groupedSource = null
                adapter.dragging = false
                from = -1
                to = -1
                return
            }

            if (from != to && viewHolder is FilterViewHolder) {
                firebase.logEvent(R.string.event_settings_click, R.string.param_type to "drawer_reorder")
                lifecycleScope.launch {
                    adapter.items
                            .apply {
                                removeAt(from)
                                add(to, viewHolder.filter)
                            }
                            .filter(getPredicate(viewHolder.filter))
                            // TODO: use transaction, or shift positions with a single query
                            .forEachIndexed { order, filter ->
                                if (filter is Filter) {
                                    setOrder(order, filter)
                                }
                            }
                    if (viewHolder.filter is TagFilter) {
                        pushTagOrder()
                    }
                    updateFilters()
                }
            }

            adapter.dragging = false
            from = -1
            to = -1
        }

        private fun getPredicate(item: FilterListItem): (FilterListItem) -> Boolean = { f ->
            item::class.java == f::class.java && when (item) {
                is CaldavFilter -> item.account == (f as CaldavFilter).account
                else -> true
            }
        }

        private suspend fun setOrder(order: Int, filter: Filter) {
            when (filter) {
                is CaldavFilter -> caldavDao.setOrder(filter.calendar.id, order)
                is TagFilter -> tagDataDao.setOrder(filter.tagData.id!!, order)
                is CustomFilter -> filterDao.setOrder(filter.id, order)
                is PlaceFilter -> locationDao.setOrder(filter.place.id, order)
            }
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
    }

    companion object {
        private val NO_MOVEMENT = makeMovementFlags(0, 0)
        private val ALLOW_DRAGGING = makeMovementFlags(UP or DOWN, 0)
    }
}
