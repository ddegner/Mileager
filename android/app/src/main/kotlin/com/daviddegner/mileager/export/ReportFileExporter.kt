package com.daviddegner.mileager.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Writes export files into a private cache folder and shares them through a
 * FileProvider, so no storage permission is needed and nothing lands in shared
 * storage unless the user chooses to save it.
 */
class ReportFileExporter @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun writeCsv(baseFilename: String, csv: String): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Old exports are disposable; keep the folder from growing.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "$baseFilename.csv")
        // Plain UTF-8 without a byte-order mark, matching iOS; the QuickBooks importer expects it.
        file.writeText(csv, Charsets.UTF_8)
        FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
    }

    fun shareIntent(uri: Uri, title: String): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        title,
    )
}
