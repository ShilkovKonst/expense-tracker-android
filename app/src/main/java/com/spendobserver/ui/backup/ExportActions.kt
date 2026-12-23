package com.spendobserver.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.spendobserver.R
import com.spendobserver.data.repository.BackupRepository
import com.spendobserver.domain.backup.MAX_BACKUP_BYTES
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** No value is saved for `null`; all trackers are an empty list, one is its id and title. */
private val PendingExportSaver = Saver<ExportScope?, ArrayList<Any>>(
    save = { target ->
        when (target) {
            null -> null
            ExportScope.All -> arrayListOf()
            is ExportScope.One -> arrayListOf(target.trackerId, target.title)
        }
    },
    restore = { saved ->
        if (saved.isEmpty()) ExportScope.All else ExportScope.One(saved[0] as Long, saved[1] as String)
    },
)

/** Starts an export; results (and failures) come back through the `onMessage` it was made with. */
class ExportActions internal constructor(
    val save: (ExportScope) -> Unit,
    val share: (ExportScope) -> Unit,
    private val oversizedState: MutableState<ExportScope?>,
) {
    /** The last export whose file is too large to import back, until the user has read the warning. */
    var oversized by oversizedState
        internal set
}

/**
 * "Save to a file" goes through the system's create-document screen: the
 * user picks folder and name, Android hands back a Uri, and only then is
 * the file written. "Share" writes to the cache and opens the share sheet.
 */
@Composable
fun rememberExportActions(
    backupRepository: BackupRepository,
    /** Overridable so a test needn't export megabytes. */
    maxBytes: Int = MAX_BACKUP_BYTES,
    onMessage: (String) -> Unit,
): ExportActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnMessage by rememberUpdatedState(onMessage)
    // Read when a result arrives, so a language change since then is respected.
    val resources by rememberUpdatedState(LocalResources.current)
    val exporter = remember(context, backupRepository, maxBytes) {
        BackupExporter(context.applicationContext, backupRepository, maxBytes)
    }
    val oversized = rememberSaveable(stateSaver = PendingExportSaver) { mutableStateOf<ExportScope?>(null) }

    // What the open create-document screen is for; the launcher result only carries the Uri.
    // Saveable: turning the phone on that screen recreates the activity beneath it, and
    // without this the document it creates would stay empty.
    var pending by rememberSaveable(stateSaver = PendingExportSaver) { mutableStateOf<ExportScope?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val target = pending
        pending = null
        if (uri != null && target != null) {
            // Detached from the composition: a turn of the phone mid-write must not cut the file short.
            scope.launch(NonCancellable) {
                runCatching { exporter.saveTo(uri, target) }
                    .onSuccess { importable ->
                        if (importable) currentOnMessage(resources.getString(R.string.export_saved)) else oversized.value = target
                    }
                    .onFailure { currentOnMessage(resources.getString(R.string.export_save_failed)) }
            }
        }
    }

    return remember(exporter, saveLauncher) {
        ExportActions(
            save = { target ->
                pending = target
                saveLauncher.launch(exportFileName(target))
            },
            share = { target ->
                scope.launch {
                    runCatching { exporter.shareIntent(target) }
                        .onSuccess { export ->
                            // Waits beneath the share sheet for the user to come back.
                            if (!export.importable) oversized.value = target
                            context.startActivity(export.intent)
                        }
                        .onFailure { currentOnMessage(resources.getString(R.string.export_prepare_failed)) }
                }
            },
            oversizedState = oversized,
        )
    }
}

/**
 * Warns that the file just exported holds everything but can't be imported back. A
 * dialog rather than a snackbar: missed, it would leave the user with a useless backup.
 */
@Composable
fun ExportWarningDialog(actions: ExportActions) {
    val scope = actions.oversized ?: return
    val close = { actions.oversized = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.export_oversized_title)) },
        text = {
            Text(
                when (scope) {
                    ExportScope.All -> stringResource(R.string.export_oversized_all, stringResource(R.string.menu_save_to_file))
                    is ExportScope.One -> stringResource(R.string.export_oversized_one)
                },
                modifier = Modifier.testTag("exportOversized"),
            )
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_ok)) } },
    )
}
