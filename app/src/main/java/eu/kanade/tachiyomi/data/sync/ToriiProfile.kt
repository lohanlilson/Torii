package eu.kanade.tachiyomi.data.sync

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Torii: the user's profile, a name and an avatar. Offline it stays on this device; signed in with Google it is the
 * same on the phone and on the computer (it goes with the sync, the newest edit wins).
 */
object ToriiProfile {

    data class Avatar(val id: String, val label: String)

    /** Built-in avatars: illustrations of Japanese culture, the same on the phone and on Windows. */
    val AVATARS = listOf(
        Avatar("fox", "Máscara de kitsune"),
        Avatar("cat", "Maneki-neko"),
        Avatar("dragon", "Máscara de oni"),
        Avatar("sakura", "Sakura"),
        Avatar("moon", "Torii sob a lua"),
        Avatar("star", "Lanterna de papel"),
        Avatar("fire", "Daruma"),
        Avatar("wave", "Koi"),
        Avatar("mountain", "Monte Fuji"),
        Avatar("snow", "Onigiri"),
        Avatar("bird", "Tsuru de origami"),
        Avatar("sword", "Katana"),
    )

    /** The avatar id that shows the Google account's photo. */
    const val GOOGLE = "google"

    data class Profile(
        val name: String = "",
        val avatar: String = "fox",
        val at: Long = 0,
        val online: Boolean = false,
        val email: String? = null,
        val photo: String? = null,
        val lastSync: Long = 0,
    ) {
        val displayName get() = name.ifBlank { "Leitor" }
        val builtIn get() = AVATARS.firstOrNull { it.id == avatar } ?: AVATARS.first()
        /** The Google photo, when chosen and signed in. */
        val photoUrl get() = if (avatar == GOOGLE && online) photo else null
    }

    private const val PREFS = "torii_profile"
    private val state = MutableStateFlow(Profile())
    private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun flow(context: Context): StateFlow<Profile> {
        if (!loaded) refresh(context)
        return state.asStateFlow()
    }

    fun get(context: Context): Profile {
        if (!loaded) refresh(context)
        return state.value
    }

    /** Reads the profile and the account again (after signing in or out, or a sync). */
    fun refresh(context: Context) {
        val p = prefs(context)
        loaded = true
        state.value = Profile(
            name = p.getString("name", "") ?: "",
            avatar = p.getString("avatar", "fox") ?: "fox",
            at = p.getLong("at", 0L),
            online = ToriiDriveSync.isOn(context),
            email = ToriiDriveSync.account(context),
            photo = ToriiDriveSync.photo(context),
            lastSync = ToriiDriveSync.lastSync(context),
        )
    }

    /** An edit made here: goes to the other devices on the next sync. */
    fun edit(context: Context, name: String = get(context).name, avatar: String = get(context).avatar) {
        store(context, name.trim().take(40), avatar, System.currentTimeMillis())
        ToriiSyncWorker.runNow(context)
    }

    /** First sign-in: takes the Google name and photo when the profile was never set. */
    fun adoptGoogle(context: Context, name: String?) {
        val now = get(context)
        if (now.at != 0L) return
        store(context, name.orEmpty().ifBlank { now.name }, GOOGLE, 1L) // any edit made on a device wins over this
    }

    internal fun toSync(context: Context): SyncProfile? = get(context).let {
        if (it.at == 0L) null else SyncProfile(it.name, it.avatar, it.at)
    }

    /** A newer profile from another device. */
    internal fun fromSync(context: Context, remote: SyncProfile?) {
        if (remote == null || remote.at <= get(context).at) return
        store(context, remote.name, remote.avatar, remote.at)
    }

    private fun store(context: Context, name: String, avatar: String, at: Long) {
        prefs(context).edit {
            putString("name", name)
            putString("avatar", avatar)
            putLong("at", at)
        }
        refresh(context)
    }
}
