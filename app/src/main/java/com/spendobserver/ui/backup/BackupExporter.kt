package com.spendobserver.ui.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.spendobserver.data.repository.BackupRepository
import com.spendobserver.domain.backup.MAX_BACKUP_BYTES
import com.spendobserver.domain.backup.buildBackup
import com.spendobserver.domain.backup.encodeBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import java.io.File
import kotlin.time.Clock

/** Which trackers an export covers. */
sealed interface ExportScope {
    data class One(val trackerId: Long, val title: String) : ExportScope
    data object All : ExportScope
}

/** `домашний_2026-10-13.json`, or `spendobserver_2026-10-13.json` for all trackers. */
fun exportFileName(scope: ExportScope): String {
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    val base = when (scope) {
        is ExportScope.One -> scope.title.replace(UnsafeFileNameChars, "_").takeUtf8Bytes(MAX_TITLE_BYTES)
        ExportScope.All -> "spendobserver"
    }
    return "${base}_$today.json"
}

/** Characters at least one common file system refuses in a name. */
private val UnsafeFileNameChars = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

/** File systems allow a name 255 bytes; the date, the extension and a "(1)" for a duplicate need some of them. */
private const val MAX_TITLE_BYTES = 200

/** The longest beginning that fits [maxBytes] in UTF-8, where a Cyrillic letter takes two and an emoji four. */
private fun String.takeUtf8Bytes(maxBytes: Int): String {
    var end = 0
    var bytes = 0
    while (end < length) {
        val next = end + Character.charCount(codePointAt(end))
        bytes += substring(end, next).toByteArray().size
        if (bytes > maxBytes) break
        end = next
    }
    return substring(0, end)
}

/** A share-sheet [intent], and whether the app could import its file back. */
class SharedExport(val intent: Intent, val importable: Boolean)

/**
 * Turns trackers into a file: written where the user picked (Storage Access
 * Framework) or into the cache for the share sheet. Either way, the
 * exported trackers get their `backupAt` stamped.
 *
 * Everything is written whatever its size; a file over [maxBytes], which an
 * import would refuse, is reported as not importable for the UI to warn about.
 */
class BackupExporter(
    private val context: Context,
    private val backupRepository: BackupRepository,
    private val maxBytes: Int = MAX_BACKUP_BYTES,
) {
    /**
     * Writes the export into [uri] (from `ActivityResultContracts.CreateDocument`).
     * Returns whether the app could import the file back.
     */
    suspend fun saveTo(uri: Uri, scope: ExportScope): Boolean {
        val (bytes, ids) = export(scope)
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open $uri for writing")
            stream.use { it.write(bytes) }
        }
        backupRepository.markBackedUp(ids)
        return bytes.size <= maxBytes
    }

    /**
     * A ready-to-start share-sheet intent for the export. Android doesn't
     * report whether the user then actually sent it, so `backupAt` is
     * stamped as soon as the file is handed over.
     */
    suspend fun shareIntent(scope: ExportScope): SharedExport {
        val (bytes, ids) = export(scope)
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            // One file at a time: drop earlier exports so the cache doesn't pile up.
            dir.listFiles()?.forEach { it.delete() }
            File(dir, exportFileName(scope)).apply { writeBytes(bytes) }
        }
        backupRepository.markBackedUp(ids)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return SharedExport(Intent.createChooser(send, null), importable = bytes.size <= maxBytes)
    }

    private suspend fun export(scope: ExportScope): Pair<ByteArray, List<Long>> {
        val snapshots = when (scope) {
            is ExportScope.One -> listOfNotNull(backupRepository.snapshot(scope.trackerId))
            ExportScope.All -> backupRepository.snapshotAll()
        }
        check(snapshots.isNotEmpty()) { "Nothing to export" }
        val bytes = withContext(Dispatchers.Default) {
            encodeBackup(buildBackup(snapshots, System.currentTimeMillis(), TimeZone.currentSystemDefault()), maxBytes)
        }
        return bytes to snapshots.map { it.tracker.id }
    }
}
