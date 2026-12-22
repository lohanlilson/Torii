package eu.kanade.presentation.more.onboarding

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.sync.ToriiDriveSync
import eu.kanade.tachiyomi.data.sync.ToriiProfile
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.presentation.core.components.material.padding

/** Torii: bring everything back from the Google account, or from a backup file. */
internal class GuidesStep(
    private val onRestoreFile: (Uri) -> Unit,
    private val onRestoreGoogle: (Uri) -> Unit,
) : OnboardingStep {

    override val isComplete: Boolean = true

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val profile by remember { ToriiProfile.flow(context) }.collectAsState()
        var backups by remember { mutableStateOf<List<ToriiDriveSync.DriveBackup>?>(null) }
        var failed by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }

        val googleScreen = rememberLauncherForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            scope.launch {
                val ok = runCatching { ToriiDriveSync.onSignInResult(context, result.data) }.getOrDefault(false)
                if (!ok) context.toast("Não foi possível entrar com o Google")
            }
        }

        val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                onRestoreFile(uri)
            }
        }

        LaunchedEffect(profile.online) {
            if (!profile.online) return@LaunchedEffect
            try {
                failed = false
                backups = ToriiDriveSync.backups(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
        }

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text("Já usa o Torii?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (!profile.online) {
                Text("Entre com o Google para trazer sua estante, os capítulos lidos e suas configurações.")
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                ToriiDriveSync.signIn(context)?.let {
                                    googleScreen.launch(IntentSenderRequest.Builder(it.intentSender).build())
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                context.toast("Não foi possível entrar com o Google")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text("Entrar com o Google")
                }
            } else {
                Text("Conectado: ${profile.email ?: "Conta Google"}")
                val list = backups
                when {
                    failed -> Text("Não foi possível ver os backups agora. Sua estante vem pela sincronização ao concluir.")
                    list == null -> Text("Procurando seus backups…")
                    list.isEmpty() -> Text("Nenhum backup nesta conta. Se houver uma estante sincronizada, ela vem ao concluir.")
                    else -> {
                        Text("Escolha o backup para restaurar, ou conclua para trazer só a estante sincronizada:")
                        list.take(6).forEachIndexed { index, backup ->
                            val click: () -> Unit = {
                                busy = true
                                scope.launch {
                                    try {
                                        onRestoreGoogle(ToriiDriveSync.downloadBackup(context, backup))
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        context.toast("Não foi possível baixar: ${e.message}")
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                            if (index == 0) {
                                Button(onClick = click, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text("Restaurar ${backup.label()}")
                                }
                            } else {
                                OutlinedButton(onClick = click, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(backup.label())
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Text("Tem um arquivo de backup, do Torii ou do Mihon?")
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = { pickFile.launch(arrayOf("*/*")) },
            ) {
                Text("Restaurar de um arquivo")
            }
        }
    }
}

const val GETTING_STARTED_URL = "https://github.com/lohanlilson/Torii/blob/main/AJUDA.md#primeiros-passos"
