package eu.kanade.tachiyomi.data.backup.cloud

import android.app.backup.BackupManager
import android.content.Context
import android.net.Uri
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import java.io.File

/**
 * Keeps a copy of the latest backup where Android's own backup can reach it, so it goes to the user's Google account
 * (Google Drive, under Google One backups) with the other apps and comes back when Torii is installed again after
 * formatting or on a new phone. Android backs it up about once a day, on Wi-Fi and charging, when the phone's backup
 * is on.
 *
 * Only this one file goes to the account, see `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml`.
 */
object CloudBackup {

    private const val DIR = "cloud_backup"
    private const val FILE = "torii.tachibk"

    fun file(context: Context): File = File(File(context.filesDir, DIR), FILE)

    /** Where automatic backups go when no storage folder was chosen, kept out of the account. */
    fun localBackupDir(context: Context): File = File(context.noBackupFilesDir, "auto_backups").apply { mkdirs() }

    /** Copies the backup at [source] as the one to send to the account. */
    fun store(context: Context, source: Uri) {
        try {
            val target = file(context)
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "$FILE.tmp")
            context.contentResolver.openInputStream(source)?.use { input ->
                temp.outputStream().use { input.copyTo(it) }
            } ?: return
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            // This copy is ours: only a copy brought back by Android should offer a restore
            context.appGraph.backupPreferences.cloudBackupHandled.set(target.lastModified())
            BackupManager(context).dataChanged()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        }
    }

    /** Name and folder of the copy anyone can see in the file manager. */
    const val PUBLIC_FOLDER = "Documents/Torii"
    const val PUBLIC_NAME = "Torii backup.tachibk"

    /**
     * Torii: also keeps the latest backup in Documentos/Torii, where the user sees it in any file manager and can
     * copy it to a computer or a cloud. Android 10 and newer only, where no permission is needed. Returns its uri.
     */
    fun storePublic(context: Context, source: Uri): Uri? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
        return try {
            val resolver = context.contentResolver
            val collection = android.provider.MediaStore.Files.getContentUri("external")
            val folder = "$PUBLIC_FOLDER/"
            val existing = resolver.query(
                collection,
                arrayOf(android.provider.MediaStore.MediaColumns._ID),
                "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH}=? AND " +
                    "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(folder, PUBLIC_NAME),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)) else null
            }
            val target = existing ?: resolver.insert(
                collection,
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, PUBLIC_NAME)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, folder)
                },
            ) ?: return null
            resolver.openInputStream(source)?.use { input ->
                resolver.openOutputStream(target, "wt")?.use { input.copyTo(it) }
            } ?: return null
            target
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            null
        }
    }

    /**
     * The copy brought back by Android after installing Torii again, or `null` when there is none or it was already
     * offered.
     */
    fun pendingRestore(context: Context): File? {
        val file = file(context)
        if (!file.isFile || file.length() == 0L) return null
        val handled = context.appGraph.backupPreferences.cloudBackupHandled.get()
        return file.takeIf { it.lastModified() != handled }
    }

    fun markHandled(context: Context) {
        context.appGraph.backupPreferences.cloudBackupHandled.set(file(context).lastModified())
    }
}
