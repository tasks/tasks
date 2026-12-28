package org.tasks.logging

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.todoroo.astrid.utility.Constants
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tasks.TasksUrls
import org.tasks.preferences.DiagnosticInfo
import javax.inject.Inject

class AndroidLogExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileLogger: FileLogger,
    private val diagnosticInfo: DiagnosticInfo,
) : LogExporter {
    suspend fun intent(): Intent {
        val file = FileProvider.getUriForFile(
            context,
            Constants.FILE_PROVIDER_AUTHORITY,
            fileLogger.getZipFile()
        )
        return Intent(Intent.ACTION_SEND)
            .setType("message/rfc822")
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(TasksUrls.SUPPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, "Tasks logs")
            .putExtra(Intent.EXTRA_TEXT, diagnosticInfo.debugInfo)
            .putExtra(Intent.EXTRA_STREAM, file)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override suspend fun export() {
        context.startActivity(intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
