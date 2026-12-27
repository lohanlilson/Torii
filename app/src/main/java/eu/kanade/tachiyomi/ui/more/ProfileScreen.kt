package eu.kanade.tachiyomi.ui.more

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.sync.ToriiDriveSync
import eu.kanade.tachiyomi.data.sync.ToriiProfile
import eu.kanade.tachiyomi.data.sync.ToriiSyncWorker
import eu.kanade.presentation.more.settings.screen.data.RestoreBackupScreen
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.ToriiButton

/** Torii: the profile (name and avatar) and the Google account that keeps it, and the reading, on every device. */
class ProfileScreen : Screen() {

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val profile by remember { ToriiProfile.flow(context) }.collectAsState()
        var name by remember(profile.name) { mutableStateOf(profile.name) }

        val googleScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            scope.launch {
                val ok = runCatching { ToriiDriveSync.onSignInResult(context, result.data) }.getOrDefault(false)
                context.toast(if (ok) "Conta Google conectada" else "Não foi possível entrar com o Google")
            }
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(title = "Perfil", navigateUp = navigator::pop, scrollBehavior = scrollBehavior)
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ToriiAvatar(profile, 112.dp)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Seu nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (name.trim() != profile.name) {
                    TextButton(onClick = { ToriiProfile.edit(context, name = name) }) { Text("Salvar nome") }
                }

                Spacer(Modifier.height(20.dp))
                Text("Avatar", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (profile.online && !profile.photo.isNullOrBlank()) {
                        AvatarChoice(selected = profile.avatar == ToriiProfile.GOOGLE, onClick = {
                            ToriiProfile.edit(context, avatar = ToriiProfile.GOOGLE)
                        }) {
                            AsyncImage(
                                model = profile.photo,
                                contentDescription = "Foto do Google",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(CircleShape),
                            )
                        }
                    }
                    ToriiProfile.AVATARS.forEach { avatar ->
                        AvatarChoice(selected = profile.avatar == avatar.id, onClick = {
                            ToriiProfile.edit(context, avatar = avatar.id)
                        }) {
                            Glyph(avatar, 56.dp)
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Text("Conta", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                if (!profile.online) {
                    Text(
                        "Perfil offline: fica só neste aparelho. Entre com o Google para ter o mesmo perfil, a mesma estante " +
                            "e os mesmos capítulos lidos no celular e no Torii do computador, em poucos segundos. " +
                            "O Torii usa só uma pasta oculta dele no seu Google Drive.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    ToriiButton(
                        text = "Entrar com o Google",
                        onClick = { signIn(context, scope) { googleScreen.launch(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    val last = if (profile.lastSync == 0L) {
                        "ainda não sincronizou"
                    } else {
                        "sincronizado " + java.text.SimpleDateFormat("dd/MM 'às' HH:mm", java.util.Locale("pt", "BR"))
                            .format(java.util.Date(profile.lastSync))
                    }
                    Text(profile.email ?: "Conta Google", fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Perfil online · $last",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    ToriiButton(
                        text = "Sincronizar agora",
                        onClick = {
                            ToriiSyncWorker.runNow(context)
                            context.toast("Sincronizando…")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    ToriiButton(
                        text = "Restaurar um backup do Google",
                        onClick = { restore(context, scope, navigator) },
                        filled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { ToriiDriveSync.signOut(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Sair da conta Google")
                    }
                    Text(
                        "Ao sair, o perfil fica offline neste aparelho. Nada é apagado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    private fun signIn(context: Context, scope: CoroutineScope, show: (IntentSenderRequest) -> Unit) {
        scope.launch {
            try {
                val screen = ToriiDriveSync.signIn(context)
                if (screen != null) {
                    show(IntentSenderRequest.Builder(screen.intentSender).build())
                } else {
                    context.toast("Conta Google conectada")
                }
            } catch (e: Exception) {
                context.toast("Não foi possível entrar com o Google")
            }
        }
    }

    private fun restore(context: Context, scope: CoroutineScope, navigator: Navigator) {
        scope.launch {
            val list = runCatching { ToriiDriveSync.backups(context) }.getOrDefault(emptyList())
            if (list.isEmpty()) {
                context.toast("Nenhum backup no Google ainda")
                return@launch
            }
            val labels = list.map {
                val device = if (it.device.startsWith("android")) "celular" else "computador"
                val whenText = java.text.SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", java.util.Locale("pt", "BR"))
                    .format(java.util.Date(it.modified))
                "$whenText · $device"
            }.toTypedArray()
            android.app.AlertDialog.Builder(context)
                .setTitle("Restaurar backup")
                .setItems(labels) { _, which ->
                    scope.launch {
                        try {
                            context.toast("Baixando o backup…")
                            val uri = ToriiDriveSync.downloadBackup(context, list[which])
                            navigator.push(RestoreBackupScreen(uri.toString()))
                        } catch (e: Exception) {
                            context.toast("Não foi possível baixar: ${e.message}")
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}

@Composable
private fun AvatarChoice(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.border(BorderStroke(3.dp, MaterialTheme.colorScheme.tertiary), CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) { content() }
}

@Composable
private fun Glyph(avatar: ToriiProfile.Avatar, size: Dp) {
    val res = when (avatar.id) {
        "cat" -> R.drawable.torii_avatar_cat
        "dragon" -> R.drawable.torii_avatar_dragon
        "sakura" -> R.drawable.torii_avatar_sakura
        "moon" -> R.drawable.torii_avatar_moon
        "star" -> R.drawable.torii_avatar_star
        "fire" -> R.drawable.torii_avatar_fire
        "wave" -> R.drawable.torii_avatar_wave
        "mountain" -> R.drawable.torii_avatar_mountain
        "snow" -> R.drawable.torii_avatar_snow
        "bird" -> R.drawable.torii_avatar_bird
        "sword" -> R.drawable.torii_avatar_sword
        else -> R.drawable.torii_avatar_fox
    }
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(res),
        contentDescription = avatar.label,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape),
    )
}

/** The profile's picture: the Google photo when chosen, otherwise the built-in avatar. */
@Composable
fun ToriiAvatar(profile: ToriiProfile.Profile, size: Dp) {
    val photo = profile.photoUrl
    if (!photo.isNullOrBlank()) {
        AsyncImage(
            model = photo,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape).border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape),
        )
    } else {
        Box(Modifier.border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape)) { Glyph(profile.builtIn, size) }
    }
}
