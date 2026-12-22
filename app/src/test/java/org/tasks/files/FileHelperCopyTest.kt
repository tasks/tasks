package org.tasks.files

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileHelperCopyTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun failedCopyLeavesNoFileBehind() = runTest {
        val destination = folder.newFolder("attachments")
        try {
            FileHelper.copyToUri(
                ApplicationProvider.getApplicationContext(),
                Uri.fromFile(destination),
                Uri.parse("content://unreadable.provider/image"),
            )
            fail("expected the copy to fail")
        } catch (_: Exception) {
        }
        assertEquals(emptyList<String>(), destination.list()!!.toList())
    }
}
