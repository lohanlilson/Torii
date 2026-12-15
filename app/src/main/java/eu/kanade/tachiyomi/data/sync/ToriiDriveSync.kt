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
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.await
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
        val email = runCatching { email(context, token) }.getOrNull()
        prefs(context).edit {
            putBoolean("on", true)
            putString("email", email)
        }
        ToriiSyncWorker.setupTask(context)
        ToriiSyncWorker.runNow(context)
        return true
    }

    fun signOut(context: Context) {
        prefs(context).edit { clear() }
        ToriiSyncWorker.cancel(context)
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

    private suspend fun email(context: Context, token: String): String? {
        val text = call(context, token, Request.Builder().url("$API/about?fields=user(emailAddress)"))
        val user = graph(context).json.parseToJsonElement(text).jsonObject["user"] as? JsonObject
        return (user?.get("emailAddress") as? JsonPrimitive)?.content
    }

    private data class DriveFile(val id: String, val name: String, val modified: Long)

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

    private fun deviceName(context: Context): String {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "android"
        return "torii-android-$id.tachibk"
    }

    /** One pass: take in the other devices' changes, then share this one's. */
    suspend fun sync(context: Context): Boolean {
        if (!isOn(context)) return false
        val token = token(context) ?: run {
            logcat(LogPriority.WARN) { "Torii sync: sign-in needed" }
            return false
        }
        val prefs = prefs(context)
        val own = deviceName(context)
        val graph = graph(context)
        val dir = File(context.cacheDir, "torii_sync").apply { mkdirs() }

        val files = list(context, token)
        // Others first, so what this device shares already has their changes
        for (file in files.filter { it.name != own && it.name.endsWith(".tachibk") }) {
            val key = "seen_${file.name}"
            if (file.modified <= prefs.getLong(key, 0L)) continue
            val local = File(dir, "in.tachibk")
            download(context, token, file.id, local)
            graph.backupRestorerFactory.create(notifier = graph.backupNotifier, isSync = true).restore(
                Uri.fromFile(local),
                RestoreOptions(
                    libraryEntries = true,
                    categories = true,
                    appSettings = false,
                    extensionStores = true,
                    sourceSettings = false,
                ),
            )
            prefs.edit { putLong(key, file.modified) }
            local.delete()
        }

        val out = File(dir, "out.tachibk").apply {
            delete()
            createNewFile()
        }
        graph.backupCreatorFactory.create(isAutoBackup = false).backup(
            Uri.fromFile(out),
            BackupOptions(
                appSettings = false,
                sourceSettings = false,
                privateSettings = false,
            ),
        )
        upload(context, token, own, files.firstOrNull { it.name == own }?.id, out)
        out.delete()
        prefs.edit { putLong("last", System.currentTimeMillis()) }
        return true
    }
}
