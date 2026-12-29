package com.todoroo.astrid.activity

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import org.tasks.filters.Filter

class TaskListViewModelStore : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private var filter: Filter? = null
    private var holder: Any? = null

    fun ownerFor(filter: Filter): ViewModelStoreOwner {
        if (filter != this.filter) {
            viewModelStore.clear()
            this.filter = filter
        }
        return this
    }

    fun attach(holder: Any) {
        this.holder = holder
    }

    fun release(holder: Any) {
        if (this.holder === holder) {
            clear()
        }
    }

    fun clear() {
        viewModelStore.clear()
        filter = null
    }
}
