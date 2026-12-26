package org.tasks.etebase

import co.touchlab.kermit.Logger
import com.etebase.client.Account
import com.etebase.client.Collection
import com.etebase.client.FetchOptions
import com.etebase.client.Item
import com.etebase.client.ItemMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.http.translateExceptions
import org.tasks.time.DateTimeUtils2.currentTimeMillis

class EtebaseClient(
        private val filesDir: String,
        private val username: String,
        private val etebase: Account,
        private val caldavDao: CaldavDao
) : EtebaseAccountClient {
    private val cache = EtebaseLocalCache.getInstance(filesDir, username)

    override fun getSession(): String = etebase.save(null)

    /** Where this account's drawer layout is kept on the server. */
    fun layoutRemote(): org.tasks.filters.LayoutRemote = EtebaseLayoutRemote(etebase.collectionManager)

    suspend fun getCollections(): List<Collection> {
        val collectionManager = etebase.collectionManager
        var stoken: String? = cache.loadStoken()
        do {
            val response = withContext(Dispatchers.IO) {
                collectionManager.list(
                        TYPE_TASKS,
                        FetchOptions().stoken(stoken).limit(MAX_FETCH)
                )
            }
            stoken = response.stoken
            response.data
                    .filter { it.collectionType == TYPE_TASKS }
                    .forEach { cache.collectionSet(collectionManager, it) }
            response.removedMemberships.forEach {
                cache.collectionUnset(collectionManager, it)
            }
        } while (!response.isDone)
        stoken?.let { cache.saveStoken(it) }
        return cache.collectionList(collectionManager)
    }

    suspend fun fetchItems(
        collection: Collection,
        calendar: CaldavCalendar,
        callback: suspend (Pair<String?, List<Item>>) -> Unit
    ) {
        val itemManager = etebase.collectionManager.getItemManager(collection)
        var stoken = calendar.ctag
        do {
            val items = withContext(Dispatchers.IO) {
                itemManager.list(FetchOptions().stoken(stoken).limit(MAX_FETCH))
            }
            stoken = items.stoken
            callback(Pair(stoken, items.data.toList()))
        } while (!items.isDone)
    }

    suspend fun updateItem(collection: Collection, task: CaldavTask, content: ByteArray): Item {
        val itemManager = etebase.collectionManager.getItemManager(collection)
        val obj = task.obj
            ?: run {
                Logger.e("EtebaseClient") { "null obj for caldavTask.id=${task.id}" }
                task.obj = task.remoteId
                task.obj
            }
            ?: throw IllegalStateException("Update failed - missing UUID")
        val item = cache.itemGet(itemManager, collection.uid, obj)
                ?: itemManager
                        .create(ItemMetadata().apply { name = task.remoteId!! }, "")
                        .apply {
                            task.obj = uid
                            caldavDao.update(task)
                        }
        item.meta = updateMtime(item.meta, currentTimeMillis())
        item.content = content
        return item
    }

    suspend fun deleteItem(collection: Collection, task: CaldavTask): Item? {
        val itemManager = etebase.collectionManager.getItemManager(collection)
        val objId = task.obj
            ?: run {
                Logger.e("EtebaseClient") { "null obj for caldavTask.id=${task.id}" }
                task.obj = task.remoteId
                task.obj
            }
            ?: return null
        return cache.itemGet(itemManager, collection.uid, objId)
                ?.takeIf { !it.isDeleted }
                ?.apply {
                    meta = updateMtime(meta)
                    delete()
                }
    }

    private fun updateMtime(meta: ItemMetadata, mtime: Long = currentTimeMillis()): ItemMetadata =
            meta.also {
                it.mtime = mtime
            }

    suspend fun updateCache(collection: Collection, items: List<Item>) {
        val itemManager = etebase.collectionManager.getItemManager(collection)
        items.forEach { cache.itemSet(itemManager, collection.uid, it) }
    }

    suspend fun uploadChanges(collection: Collection, items: List<Item>) {
        val itemManager = etebase.collectionManager.getItemManager(collection)
        withContext(Dispatchers.IO) {
            itemManager.batch(items.toTypedArray())
        }
    }

    override suspend fun logout() {
        try {
            EtebaseLocalCache.clear(filesDir, username)
            withContext(Dispatchers.IO) {
                etebase.logout()
            }
        } catch (e: Exception) {
            Logger.e("EtebaseClient", e) { "logout failed" }
        }
    }

    override suspend fun makeCollection(name: String, color: Int) = translateExceptions {
        etebase
                .collectionManager
                .create(TYPE_TASKS, ItemMetadata(), "")
                .let { setAndUpload(it, name, color) }
    }

    override suspend fun updateCollection(calendar: CaldavCalendar, name: String, color: Int) = translateExceptions {
        cache
                .collectionGet(etebase.collectionManager, calendar.url!!)
                .let { setAndUpload(it, name, color) }
    }

    override suspend fun deleteCollection(calendar: CaldavCalendar) = translateExceptions {
        cache
                .collectionGet(etebase.collectionManager, calendar.url!!)
                .apply { delete() }
                .let { setAndUpload(it) }
    }

    private suspend fun setAndUpload(
            collection: Collection,
            name: String? = null,
            color: Int? = null
    ): String {
        collection.meta = collection.meta.let { meta ->
            name?.let { meta.name = it }
            color?.let { meta.color = it.toHexColor() }
            meta.mtime = currentTimeMillis()
            meta
        }
        val collectionManager = etebase.collectionManager
        withContext(Dispatchers.IO) {
            collectionManager.upload(collection)
        }
        cache.collectionSet(collectionManager, collection)
        return collection.uid
    }

    companion object {
        private const val TYPE_TASKS = "etebase.vtodo"
        private const val MAX_FETCH = 30L

        private fun Int.toHexColor(): String? = takeIf { this != 0 }?.let {
            java.lang.String.format("#%06X", 0xFFFFFF and it)
        }
    }
}
