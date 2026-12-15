package eu.kanade.tachiyomi.data.sync

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.util.system.logcat

/**
 * Torii: while the app is open, keeps the devices in step within seconds. Every few seconds it takes a light look
 * at the Drive for changes made on another device, and anything changed here (shelf, chapters, reading progress)
 * goes out on the next tick.
 */
object ToriiLiveSync {

    private const val TICK = 12_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var dirty = false

    fun start(context: Context) {
        val app = context.applicationContext
        if (!ToriiDriveSync.isOn(app) || job?.isActive == true) return
        job = scope.launch {
            launch {
                val graph: AppGraph = app.metroGraph()
                graph.getLibraryManga.subscribe().drop(1).collect { dirty = true }
            }
            while (isActive) {
                delay(TICK)
                try {
                    if (!ToriiDriveSync.isOn(app)) break
                    val local = dirty
                    if (local || ToriiDriveSync.othersChanged(app)) {
                        dirty = false
                        if (!ToriiDriveSync.sync(app) && local) dirty = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Torii live sync" }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
