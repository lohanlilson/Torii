package eu.kanade.tachiyomi.data.backup.cloud

import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreWorker
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.workManager
import java.text.DateFormat
import java.util.Date

/**
 * Offers to restore the backup Android brought back from the Google account, after Torii is installed again.
 */
@Composable
fun CloudBackupRestorePrompt() {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(CloudBackup.pendingRestore(context)) }
    val file = pending ?: return

    val date = remember(file) {
        DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(file.lastModified()))
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(text = "Backup encontrado") },
        text = {
            Text(
                text = "Achamos um backup do Torii na sua conta Google, de $date. " +
                    "Quer restaurar sua estante, histórico e configurações?",
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    BackupRestoreWorker.start(context.workManager, Uri.fromFile(file), RestoreOptions())
                    CloudBackup.markHandled(context)
                    context.toast("Restaurando o backup…")
                    pending = null
                },
            ) {
                Text(text = "Restaurar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    CloudBackup.markHandled(context)
                    pending = null
                },
            ) {
                Text(text = "Agora não")
            }
        },
    )
}
