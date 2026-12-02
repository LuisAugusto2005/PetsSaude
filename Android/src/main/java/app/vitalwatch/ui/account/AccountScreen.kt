package app.vitalwatch.ui.account

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.vitalwatch.container
import app.vitalwatch.data.ApiException
import app.vitalwatch.notifications.AlertListenerService
import app.vitalwatch.notifications.Notifier
import app.vitalwatch.ui.Labels
import app.vitalwatch.ui.components.SectionTitle
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(contentPadding: PaddingValues, onMessage: (String) -> Unit, onServer: () -> Unit) {
    val context = LocalContext.current
    val repo = context.container.repository
    val store = context.container.store
    val user = store.session.value?.user ?: return
    val scope = rememberCoroutineScope()

    var name by rememberSaveable { mutableStateOf(user.name) }
    var phone by rememberSaveable { mutableStateOf(user.phone.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var canNotify by remember { mutableStateOf(Notifier.canNotify(context)) }
    val topics by produceState(emptyList<String>()) { value = store.alertTopics() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        if (granted) scope.launch { AlertListenerService.sync(context, store.alertTopics()) }
    }
    LaunchedEffect(Unit) { canNotify = Notifier.canNotify(context) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Conta", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Text(
                "${user.email} · ${user.roles.joinToString { if (it == "admin") "Administração" else Labels.relation(it) }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }

        item { SectionTitle("Notificações") }
        item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val text = when {
                        !canNotify -> "As notificações estão bloqueadas. Sem elas você não é avisado de quedas e do botão de pânico."
                        topics.isEmpty() -> "Nenhum paciente seu tem alertas no celular configurados ainda. Quem cadastrou o paciente define isso na aba Cuidadores."
                        else -> "Ouvindo alertas de ${topics.size} ${if (topics.size == 1) "paciente" else "pacientes"}, mesmo com o app fechado."
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                    if (!canNotify) {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            }
                        }) { Text("Permitir notificações") }
                    }
                }
            }
        }

        item { SectionTitle("Perfil") }
        item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Celular") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = !busy && name.trim().length >= 2 && (name != user.name || phone != user.phone.orEmpty()),
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    repo.updateMe(name, phone)
                                    onMessage("Perfil atualizado")
                                } catch (e: ApiException) {
                                    onMessage(e.message)
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    ) { Text("Salvar") }
                }
            }
        }

        item { SectionTitle("Sessão") }
        item {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        AlertListenerService.sync(context, emptyList())
                        repo.logout()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Sair") }
        }
        item {
            TextButton(onClick = onServer, modifier = Modifier.fillMaxWidth()) {
                Text("Endereço do servidor", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
