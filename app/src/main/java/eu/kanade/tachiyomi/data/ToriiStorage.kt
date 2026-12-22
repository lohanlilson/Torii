package eu.kanade.tachiyomi.data

import android.content.Context
import androidx.core.net.toUri
import mihon.app.di.appGraph
import java.io.File

/**
 * Torii: the app makes its own folder (Android/media/<app>/Torii), which needs no permission and shows in file
 * managers, instead of asking for one on the first run. Another one can still be picked in the settings.
 */
object ToriiStorage {

    fun ensure(context: Context) {
        val pref = context.appGraph.storagePreferences.baseStorageDirectory
        if (pref.isSet()) return
        @Suppress("DEPRECATION")
        val roots = context.externalMediaDirs.toList() + context.getExternalFilesDir(null) + context.filesDir
        for (root in roots.filterNotNull()) {
            val dir = File(root, "Torii")
            val ready = runCatching {
                listOf("autobackup", "downloads", "local").forEach { File(dir, it).mkdirs() }
                // Keeps the pages out of the gallery
                File(dir, ".nomedia").createNewFile()
                File(dir, "downloads").isDirectory
            }.getOrDefault(false)
            if (ready) {
                pref.set(dir.toUri().toString())
                return
            }
        }
    }
}
