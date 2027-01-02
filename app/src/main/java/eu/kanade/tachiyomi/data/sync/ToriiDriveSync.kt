package eu.kanade.tachiyomi.data.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.edit
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreWorker
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Torii: keeps the phone and the computer in step through a hidden folder of the app in the user's Google Drive
 * (drive.appdata: the app sees only its own folder). Each device puts its own copy there ("torii-<device>.tachibk")
 * and takes in the others' copies, merged like a restore: titles added on either side show on both, and a chapter
 * read on either side is read on both.
 */
object ToriiDriveSync {

    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val PREFS = "torii_sync"
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context) = prefs(context).getBoolean("on", false)
    fun account(context: Context) = prefs(context).getString("email", null)
    fun lastSync(context: Context) = prefs(context).getLong("last", 0L)
    fun photo(context: Context) = prefs(context).getString("photo", null)

    private fun request() = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(SCOPE)))
        .build()

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }

    /**
     * Starts signing in. Returns the screen Google needs to show (account and permission), or null when the
     * permission was already given and sync is now on.
     */
    suspend fun signIn(context: Context): PendingIntent? {
        val result = Identity.getAuthorizationClient(context).authorize(request()).awaitTask()
        if (result.hasResolution()) return result.pendingIntent
        finishSignIn(context, result)
        return null
    }

    /** After Google's screen: turns sync on. */
    suspend fun onSignInResult(context: Context, data: Intent?): Boolean {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        return finishSignIn(context, result)
    }

    private suspend fun finishSignIn(context: Context, result: AuthorizationResult): Boolean {
        val token = result.accessToken ?: return false
        val user = runCatching { user(context, token) }.getOrNull()
        prefs(context).edit {
            putBoolean("on", true)
            putString("email", user?.get("emailAddress"))
            putString("photo", user?.get("photoLink"))
        }
        ToriiProfile.adoptGoogle(context, user?.get("displayName"))
        ToriiProfile.refresh(context)
        ToriiSyncWorker.setupTask(context)
        ToriiSyncWorker.runNow(context)
        ToriiLiveSync.start(context)
        return true
    }

    fun signOut(context: Context) {
        ToriiLiveSync.stop()
        prefs(context).edit { clear() }
        ToriiSyncWorker.cancel(context)
        ToriiProfile.refresh(context)
    }

    /** A fresh access token without showing anything; null when the user has to sign in again. */
    private suspend fun token(context: Context): String? {
        val result = Identity.getAuthorizationClient(context).authorize(request()).awaitTask()
        return if (result.hasResolution()) null else result.accessToken
    }

    private fun graph(context: Context): AppGraph = context.metroGraph()

    private suspend fun call(context: Context, token: String, request: Request.Builder): String {
        val response = graph(context).networkHelper.client
            .newCall(request.header("Authorization", "Bearer $token").build())
            .await()
        response.use {
            if (!it.isSuccessful) throw IllegalStateException("Drive ${it.code}: ${it.body.string().take(200)}")
            return it.body.string()
        }
    }

    /** The account's e-mail, name and photo. */
    private suspend fun user(context: Context, token: String): Map<String, String> {
        val text = call(context, token, Request.Builder().url("$API/about?fields=user(emailAddress,displayName,photoLink)"))
        val user = graph(context).json.parseToJsonElement(text).jsonObject["user"] as? JsonObject ?: return emptyMap()
        return user.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap()
    }

    data class DriveFile(val id: String, val name: String, val modified: Long)

    private suspend fun list(context: Context, token: String): List<DriveFile> {
        val url = "$API/files?spaces=appDataFolder&pageSize=100&fields=files(id,name,modifiedTime)"
        val text = call(context, token, Request.Builder().url(url))
        val files = graph(context).json.parseToJsonElement(text).jsonObject["files"] as? JsonArray ?: return emptyList()
        return files.mapNotNull { node ->
            val file = node as? JsonObject ?: return@mapNotNull null
            DriveFile(
                id = (file["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null,
                name = (file["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null,
                modified = (file["modifiedTime"] as? JsonPrimitive)?.content
                    ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
            )
        }
    }

    private suspend fun download(context: Context, token: String, id: String, into: File) {
        val response = graph(context).networkHelper.client
            .newCall(GET("$API/files/$id?alt=media", Headers.headersOf("Authorization", "Bearer $token")))
            .await()
        response.use {
            if (!it.isSuccessful) throw IllegalStateException("Drive ${it.code}")
            into.outputStream().use { out -> it.body.byteStream().copyTo(out) }
        }
    }

    private suspend fun upload(context: Context, token: String, name: String, existing: String?, file: File) {
        val content = file.asRequestBody("application/octet-stream".toMediaType())
        if (existing != null) {
            call(
                context,
                token,
                Request.Builder().url("$UPLOAD/files/$existing?uploadType=media").patch(content),
            )
        } else {
            val metadata = """{"name":"$name","parents":["appDataFolder"]}"""
                .toRequestBody("application/json; charset=UTF-8".toMediaType())
            val body = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata)
                .addPart(content)
                .build()
            call(context, token, Request.Builder().url("$UPLOAD/files?uploadType=multipart").post(body))
        }
    }

    private fun deviceId(context: Context): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "android"
        return "android-$id"
    }

    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private fun stateFile(context: Context) = File(context.filesDir, "torii_sync_state.json")

    private fun readState(bytes: ByteArray): SyncState =
        json.decodeFromString(SyncState.serializer(), java.util.zip.GZIPInputStream(bytes.inputStream()).readBytes().decodeToString())

    private fun writeState(state: SyncState): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(out).use { it.write(json.encodeToString(SyncState.serializer(), state).encodeToByteArray()) }
        return out.toByteArray()
    }

    /** What this phone has right now. */
    private suspend fun currentState(context: Context, previous: SyncState): SyncState {
        val graph = graph(context)
        val manga = mutableMapOf<String, SyncManga>()
        val chapters = mutableMapOf<String, SyncChapter>()
        for (m in graph.getFavorites.await()) {
            val key = SyncKeys.manga(m.source, m.url)
            manga[key] = SyncManga(
                source = m.source.toString(),
                url = m.url,
                title = m.title,
                thumbnail = m.thumbnailUrl,
                sourceName = graph.sourceManager.getOrStub(m.source).name,
                inLibrary = true,
                categories = graph.getCategories.await(m.id).filter { it.id != 0L }.map { it.name },
            )
            for (c in graph.getChaptersByMangaId.await(m.id)) {
                chapters[SyncKeys.chapter(m.source, m.url, c.url)] = SyncChapter(
                    url = c.url,
                    name = c.name,
                    number = c.chapterNumber,
                    read = c.read,
                    bookmark = c.bookmark,
                    page = c.lastPageRead.toInt(),
                )
            }
        }
        // Left the shelf here since the last sync
        for ((key, old) in previous.manga) {
            if (key !in manga && old.inLibrary && !old.pending) manga[key] = old.copy(inLibrary = false)
        }
        val tabs = SyncTabs(graph.getCategories.await().filterNot { it.isSystemCategory }.map { it.name })
        return SyncState(
            device = deviceId(context),
            manga = manga,
            chapters = chapters,
            profile = ToriiProfile.toSync(context),
            tabs = tabs,
        )
    }

    /** Brings this phone to [merged]; what can't be done yet stays marked pending. */
    private suspend fun apply(context: Context, merged: SyncState, current: SyncState): SyncState {
        val graph = graph(context)
        val manga = merged.manga.toMutableMap()
        val chapters = merged.chapters.toMutableMap()
        val dbIds = mutableMapOf<String, Long>()
        val missingSources = mutableSetOf<Long>()
        var categories = graph.getCategories.await()

        for ((key, m) in merged.manga) {
            val here = current.manga[key]
            val source = m.source.toLongOrNull() ?: continue
            var db = graph.mangaRepository.getMangaByUrlAndSourceId(m.url, source)
            try {
                if (m.inLibrary && here?.inLibrary != true) {
                    if (db == null) {
                        if (graph.sourceManager.get(source) == null) {
                            missingSources += source
                            manga[key] = m.copy(pending = true)
                            continue
                        }
                        db = graph.networkToLocalManga(
                            tachiyomi.domain.manga.model.Manga.create()
                                .copy(url = m.url, title = m.title, source = source, thumbnailUrl = m.thumbnail),
                        )
                    }
                    graph.updateManga.awaitUpdateFavorite(db.id, true)
                    runCatching { graph.updateMangaFromRemote(db, fetchChapters = true) }
                } else if (!m.inLibrary && here?.inLibrary == true && db != null) {
                    graph.updateManga.awaitUpdateFavorite(db.id, false)
                }
                if (db != null && m.inLibrary && m.categories.sorted() != here?.categories?.sorted()) {
                    for (name in m.categories.filter { n -> categories.none { it.name == n } }) {
                        graph.createCategoryWithName.await(name)
                    }
                    categories = graph.getCategories.await()
                    graph.setMangaCategories.await(db.id, categories.filter { it.name in m.categories }.map { it.id })
                }
                if (db != null) dbIds[key] = db.id
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Torii sync: ${m.title}" }
                manga[key] = m.copy(pending = true)
            }
        }

        merged.tabs?.takeIf { it.at > 0 && it.names != current.tabs?.names }?.let { applyTabs(graph, merged, current, it) }

        // Chapters, title by title
        for ((mangaKey, entries) in merged.chapters.entries.groupBy { it.key.split("|", limit = 3).take(2).joinToString("|") }) {
            val mangaId = dbIds[mangaKey] ?: run {
                val m = merged.manga[mangaKey]
                val source = m?.source?.toLongOrNull()
                if (m != null && source != null) graph.mangaRepository.getMangaByUrlAndSourceId(m.url, source)?.id else null
            }
            if (mangaId == null) {
                entries.forEach { (k, c) -> if (current.chapters[k] == null) chapters[k] = c.copy(pending = true) }
                continue
            }
            val updates = mutableListOf<tachiyomi.domain.chapter.model.ChapterUpdate>()
            val byUrl = graph.getChaptersByMangaId.await(mangaId).associateBy { it.url }
            for ((k, c) in entries) {
                val local = byUrl[c.url]
                if (local == null) {
                    chapters[k] = c.copy(pending = true)
                    continue
                }
                // Read here while this pass talked to the Drive: that's newer than [merged], and goes out on the next one
                val before = current.chapters[k]
                if (before != null &&
                    (local.read != before.read || local.bookmark != before.bookmark || local.lastPageRead.toInt() != before.page)
                ) {
                    continue
                }
                if (local.read != c.read || local.bookmark != c.bookmark || local.lastPageRead.toInt() != c.page) {
                    updates += tachiyomi.domain.chapter.model.ChapterUpdate(local.id) {
                        read = c.read
                        bookmark = c.bookmark
                        lastPageRead = c.page
                    }
                }
            }
            updates.chunked(500).forEach { graph.updateChapter.awaitAll(it) }
        }
        ToriiProfile.fromSync(context, merged.profile)

        if (missingSources.isNotEmpty()) {
            runCatching { graph.toriiBackupExtras.installExtensions(missingSources) }
        }
        return merged.copy(manga = manga, chapters = chapters)
    }

    /** Creates, removes and orders the shelf's tabs; one that still has titles in it stays. */
    private suspend fun applyTabs(graph: AppGraph, merged: SyncState, current: SyncState, tabs: SyncTabs) {
        val used = merged.manga.values.filter { it.inLibrary }.flatMapTo(HashSet()) { it.categories }
        val before = graph.getCategories.await().filterNot { it.isSystemCategory }
        tabs.names.filter { name -> before.none { it.name == name } }.forEach { graph.createCategoryWithName.await(it) }
        before
            .filter { it.name in current.tabs?.names.orEmpty() && it.name !in tabs.names && it.name !in used }
            .forEach { graph.deleteCategory.await(it.id) }
        val order = graph.getCategories.await().filterNot { it.isSystemCategory }
            .sortedBy { c -> tabs.names.indexOf(c.name).let { if (it < 0) Int.MAX_VALUE else it } }
        graph.categoryRepository.updateAllOrders(order.map { it.id })
    }

    private val running = kotlinx.coroutines.sync.Mutex()

    /** One pass: what changed here and on the other devices, merged item by item by the time of each change. */
    suspend fun sync(context: Context): Boolean {
        if (!isOn(context)) return false
        // Not in the middle of the first run or of a restore: a half-restored shelf would go out as the user's changes
        if (!graph(context).basePreferences.shownOnboardingFlow.get()) return false
        if (BackupRestoreWorker.isRunning(context.workManager)) return false
        // One pass at a time: two at once would send the day's backup twice
        if (!running.tryLock()) return false
        try {
            return syncOnce(context)
        } finally {
            running.unlock()
        }
    }

    private suspend fun syncOnce(context: Context): Boolean {
        val token = token(context) ?: run {
            logcat(LogPriority.WARN) { "Torii sync: sign-in needed" }
            return false
        }
        val prefs = prefs(context)
        // Signed in before the profile existed: take the account's name and photo once
        if (!prefs.contains("photo")) {
            runCatching { user(context, token) }.getOrNull()?.let { user ->
                prefs.edit { putString("photo", user["photoLink"] ?: "") }
                ToriiProfile.adoptGoogle(context, user["displayName"])
            }
        }
        val device = deviceId(context)
        val now = System.currentTimeMillis()
        val fresh = !stateFile(context).exists()
        val previous = runCatching {
            json.decodeFromString(SyncState.serializer(), stateFile(context).readText())
        }.getOrDefault(SyncState(device = device))

        val current = currentState(context, previous)
        val local = SyncMerge.local(current, previous, now)

        val files = list(context, token)
        val seen = fingerprint(files, device)
        val dir = File(context.cacheDir, "torii_sync").apply { mkdirs() }
        val remotes = files
            // Reinstalled: this phone's own old copy counts too
            .filter { it.name.startsWith("torii-state-") && (fresh || it.name != "torii-state-$device.json.gz") }
            .mapNotNull { file ->
                runCatching {
                    val tmp = File(dir, "state.gz")
                    download(context, token, file.id, tmp)
                    readState(tmp.readBytes()).also { tmp.delete() }
                }.getOrNull()
            }

        val merged = SyncMerge.merge(listOf(local) + remotes, device, now)
        val applied = apply(context, merged, current)
        stateFile(context).writeText(json.encodeToString(SyncState.serializer(), applied))

        // Sent only when something changed, so the devices don't keep waking each other up
        val name = "torii-state-$device.json.gz"
        val own = files.firstOrNull { it.name == name }
        val digest = digest(applied)
        if (own == null || prefs.getString("sent", null) != digest) {
            val out = File(dir, "state-out.gz").apply { writeBytes(writeState(applied.copy(device = device))) }
            upload(context, token, name, own?.id, out)
            out.delete()
            prefs.edit { putString("sent", digest) }
        }
        prefs.edit { putString("seen", seen) }

        // Never an empty backup from a phone just set up
        if (!fresh && current.manga.values.any { it.inLibrary }) dailyBackup(context, token, files, device, dir)
        prefs.edit { putLong("last", System.currentTimeMillis()) }
        ToriiProfile.refresh(context)
        return true
    }

    /** The other devices' copies and when each last changed. */
    private fun fingerprint(files: List<DriveFile>, device: String) = files
        .filter { it.name.startsWith("torii-state-") && it.name != "torii-state-$device.json.gz" }
        .sortedBy { it.name }
        .joinToString(";") { "${it.name}=${it.modified}" }

    /** The content of a state, without the time it was made. */
    private fun digest(state: SyncState): String {
        val text = json.encodeToString(
            SyncState.serializer(),
            state.copy(device = "", updatedAt = 0, manga = state.manga.toSortedMap(), chapters = state.chapters.toSortedMap()),
        )
        return java.security.MessageDigest.getInstance("SHA-1").digest(text.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    /** A light look at the Drive: did another device change something since the last pass? */
    suspend fun othersChanged(context: Context): Boolean {
        if (!isOn(context)) return false
        val token = token(context) ?: return false
        return fingerprint(list(context, token), deviceId(context)) != prefs(context).getString("seen", null)
    }

    private val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)

    /** A full backup a day in the Drive, the last 3 days kept, to go back to if something goes wrong. */
    private suspend fun dailyBackup(context: Context, token: String, files: List<DriveFile>, device: String, dir: File) {
        val today = day.format(java.util.Date())
        val name = "torii-backup-$today-$device.tachibk"
        if (files.none { it.name == name }) {
            val out = File(dir, "backup.tachibk").apply {
                delete()
                createNewFile()
            }
            graph(context).backupCreatorFactory.create(isAutoBackup = false).backup(
                Uri.fromFile(out),
                BackupOptions(appSettings = true, sourceSettings = true, privateSettings = false),
            )
            upload(context, token, name, null, out)
            out.delete()
        }
        files.filter { it.name.startsWith("torii-backup-") }.groupBy { it.name }.values
            .flatMap { same -> same.sortedByDescending { it.modified }.drop(1) }
            .forEach { runCatching { delete(context, token, it.id) } }
        val oldest = day.format(java.util.Date(System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000))
        for (file in files.filter { it.name.startsWith("torii-backup-") }) {
            val date = file.name.removePrefix("torii-backup-").take(10)
            if (date < oldest) runCatching { delete(context, token, file.id) }
        }
    }

    private suspend fun delete(context: Context, token: String, id: String) {
        call(context, token, Request.Builder().url("$API/files/$id").delete())
    }

    data class DriveBackup(val id: String, val name: String, val date: String, val device: String, val modified: Long) {
        fun label(): String {
            val time = java.text.SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", java.util.Locale("pt", "BR"))
                .format(java.util.Date(modified))
            return "$time · ${if (device.startsWith("android")) "celular" else "computador"}"
        }
    }

    /** The backups kept in the Drive, newest first. */
    suspend fun backups(context: Context): List<DriveBackup> {
        val token = token(context) ?: return emptyList()
        return list(context, token)
            .filter { it.name.startsWith("torii-backup-") }
            .groupBy { it.name }.map { (_, same) -> same.maxBy { it.modified } }
            .map {
                val rest = it.name.removePrefix("torii-backup-").removeSuffix(".tachibk")
                DriveBackup(it.id, it.name, rest.take(10), rest.drop(11), it.modified)
            }
            .sortedByDescending { it.modified }
    }

    /** Downloads one of [backups] to a file the restore screen can open. */
    suspend fun downloadBackup(context: Context, backup: DriveBackup): Uri {
        val token = token(context) ?: throw IllegalStateException("Entre com o Google de novo")
        val file = File(context.cacheDir, "torii_restore.tachibk")
        download(context, token, backup.id, file)
        return Uri.fromFile(file)
    }
}
