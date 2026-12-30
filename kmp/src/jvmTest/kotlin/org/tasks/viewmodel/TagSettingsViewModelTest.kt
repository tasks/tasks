package org.tasks.viewmodel

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.tasks.DatabaseTest
import org.tasks.InMemoryDataStore
import org.tasks.MainDispatcherRule
import org.tasks.analytics.Reporting
import org.tasks.billing.PurchaseState
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.TagData
import org.tasks.preferences.TasksPreferences
import org.tasks.sync.SyncAdapters

class TagSettingsViewModelTest : DatabaseTest() {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tagDataDao = db.tagDataDao()
    private val caldavDao = db.caldavDao()
    private val preferences = TasksPreferences(InMemoryDataStore())
    private val tagMetadataSync =
        TagMetadataSync(caldavDao, tagDataDao, mock(), mock(), preferences)

    private fun viewModel(
        tagData: TagData,
        purchaseState: PurchaseState = mock<PurchaseState>(),
        savedStateHandle: SavedStateHandle? = null,
    ) = TagSettingsViewModel(
        tagDataDao = tagDataDao,
        refreshBroadcaster = mock<RefreshBroadcaster>(),
        reporting = mock<Reporting>(),
        purchaseState = purchaseState,
        tagMetadataSync = tagMetadataSync,
        syncAdapters = mock<SyncAdapters>(),
        isDark = false,
        tagData = tagData,
        savedStateHandle = savedStateHandle,
    )

    private suspend fun TagSettingsViewModel.saveAndAwait(onComplete: (TagData) -> Unit = {}) {
        save(onComplete = onComplete)
        withTimeout(5_000) { viewState.first { !it.isLoading } }
    }

    private suspend fun makeMetadataPrimary() {
        val account = caldavDao.getAccount(caldavDao.insert(CaldavAccount()))!!
        preferences.set(TasksPreferences.metadataPrimaryAccount, account.id!!)
        preferences.set(TasksPreferences.metadataStoreAccount, account.id!!)
    }

    @Test
    fun `unsaved edits come back after the process is recreated`() {
        val saved = SavedStateHandle()
        val tag = TagData(name = "Work", color = 1, icon = "label")
        viewModel(tag, savedStateHandle = saved).apply {
            setName("Home")
            selectColor(2)
            selectIcon("home")
        }

        val restored = viewModel(tag, savedStateHandle = saved).viewState.value

        assertEquals("Home", restored.name)
        assertEquals(2, restored.color)
        assertEquals("home", restored.icon)
        assertTrue(restored.hasChanges)
    }

    @Test
    fun `nothing saved starts from the tag`() {
        val state = viewModel(
            TagData(name = "Work", color = 1, icon = "label"),
            savedStateHandle = SavedStateHandle(),
        ).viewState.value

        assertEquals("Work", state.name)
        assertEquals(1, state.color)
        assertEquals("label", state.icon)
    }

    @Test
    fun `a purchase made behind the dialog unlocks it when refreshed`() {
        val purchases = FakePurchaseState()
        val vm = viewModel(TagData(), purchases)
        vm.openIconPicker()

        purchases.hasPro = true
        vm.refreshPro()

        assertTrue(vm.viewState.value.hasPro)
        assertTrue(vm.viewState.value.showIconPicker)
    }

    @Test
    fun `create uses a fresh identity, not the dialog placeholder`() = runBlocking {
        val placeholder = TagData()
        val vm = viewModel(placeholder)

        var created: TagData? = null
        vm.setName("Work")
        vm.saveAndAwait { created = it }

        assertNotNull(created)
        assertNotEquals(placeholder.remoteId, created!!.remoteId)
        assertEquals(listOf("Work"), tagDataDao.getAll().map { it.name })
        assertFalse(vm.viewState.value.isNew)
    }

    @Test
    fun `rename after create in the same instance renames in place, no duplicate`() = runBlocking {
        makeMetadataPrimary()
        val vm = viewModel(TagData())

        vm.setName("Work")
        vm.saveAndAwait()
        val createdUuid = tagDataDao.getAll().single().remoteId

        vm.setName("Job")
        vm.saveAndAwait()

        val all = tagDataDao.getAll()
        assertEquals(listOf("Job"), all.map { it.name })
        assertEquals(createdUuid, all.single().remoteId)
        assertEquals(listOf("work"), tagDataDao.getTombstoneKeys())
    }

    @Test
    fun `a tag that was not edited saves nothing`() {
        val saved = SavedStateHandle()
        viewModel(TagData(name = "Work", color = 1, icon = "label"), savedStateHandle = saved).apply {
            openColorPicker()
            closeColorPicker()
        }

        assertTrue(saved.keys().isEmpty())
    }
}
