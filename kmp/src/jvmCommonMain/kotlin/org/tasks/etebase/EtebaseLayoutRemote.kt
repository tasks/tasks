package org.tasks.etebase

import com.etebase.client.Collection
import com.etebase.client.CollectionManager
import com.etebase.client.FetchOptions
import com.etebase.client.Item
import com.etebase.client.ItemManager
import com.etebase.client.ItemMetadata
import com.etebase.client.exceptions.ConflictException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tasks.filters.LayoutConflict
import org.tasks.filters.LayoutRemote
import org.tasks.filters.LayoutRemote.Fetch
import org.tasks.time.DateTimeUtils2.currentTimeMillis

/**
 * The drawer layout in one private collection of type [TYPE] per account, with one item [ITEM_NAME].
 * EteSync clients list collections by type (tasks: `etebase.vtodo`), so no other app or list shows
 * it. It is never put in the local collection cache, which holds the task lists.
 */
class EtebaseLayoutRemote(private val collectionManager: CollectionManager) : LayoutRemote {

    /** The item of the last [fetch], with its etag, for [update]. */
    private var fetched: Pair<Collection, Item?>? = null

    // Held so that they stay reachable during native calls on them.
    private val itemManagers = HashMap<String, ItemManager>()

    private fun itemManager(collection: Collection): ItemManager =
        itemManagers.getOrPut(collection.uid) { collectionManager.getItemManager(collection) }

    override suspend fun fetch(stoken: String?): Fetch = withContext(Dispatchers.IO) {
        if (stoken != null) {
            val changes = collectionManager.list(TYPE, FetchOptions().stoken(stoken).limit(LIMIT))
            if (changes.data.isEmpty() && changes.removedMemberships.isEmpty() && changes.isDone) {
                return@withContext Fetch.Unchanged(changes.stoken ?: stoken)
            }
        }
        val collections = ArrayList<Collection>()
        var token: String? = null
        do {
            val page = collectionManager.list(TYPE, FetchOptions().stoken(token).limit(LIMIT))
            collections += page.data.filter { !it.isDeleted && it.collectionType == TYPE }
            token = page.stoken
        } while (!page.isDone)
        // Two devices that created one at the same time: all take the same one.
        val collection = collections.minByOrNull { it.uid }
            ?: return@withContext Fetch.Missing(token).also { fetched = null }
        val itemManager = itemManager(collection)
        val item = itemManager.list(FetchOptions().limit(LIMIT)).data
            .filter { !it.isDeleted && runCatching { it.meta.name }.getOrNull() == ITEM_NAME }
            .minByOrNull { it.uid }
        fetched = collection to item
        Fetch.Found(
            collection = collection.uid,
            content = item?.let { synchronized(it) { it.content.decodeToString() } },
            stoken = token,
        )
    }

    override suspend fun create(content: String): String = withContext(Dispatchers.IO) {
        val collection = collectionManager.create(
            TYPE,
            ItemMetadata().apply {
                name = COLLECTION_NAME
                mtime = currentTimeMillis()
            },
            "",
        )
        collectionManager.upload(collection)
        val itemManager = itemManager(collection)
        val item = itemManager.create(newMeta(), content.encodeToByteArray())
        itemManager.transaction(arrayOf(item))
        fetched = collection to item
        collection.uid
    }

    override suspend fun update(found: Fetch.Found, content: String) = withContext(Dispatchers.IO) {
        val (collection, existing) = fetched?.takeIf { it.first.uid == found.collection }
            ?: throw LayoutConflict()
        val itemManager = itemManager(collection)
        val item = existing?.apply {
            meta = meta.also { it.mtime = currentTimeMillis() }
            this.content = content.encodeToByteArray()
        } ?: itemManager.create(newMeta(), content.encodeToByteArray())
        try {
            // with the etag of the fetched revision: never over a change made meanwhile
            itemManager.transaction(arrayOf(item))
        } catch (e: ConflictException) {
            throw LayoutConflict(e)
        }
        Unit
    }

    private fun newMeta() = ItemMetadata().apply {
        name = ITEM_NAME
        mtime = currentTimeMillis()
    }

    companion object {
        const val TYPE = "org.tasks.settings"
        const val ITEM_NAME = "drawer-layout"
        private const val COLLECTION_NAME = "Tasks.org settings"
        private const val LIMIT = 30L
    }
}
