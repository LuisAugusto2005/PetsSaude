package app.vitalwatch.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.vitalwatch.data.CareLink
import app.vitalwatch.ui.Labels
import app.vitalwatch.ui.Time
import app.vitalwatch.ui.components.AlertCard
import app.vitalwatch.ui.components.EmptyState
import app.vitalwatch.ui.components.ErrorState
import app.vitalwatch.ui.components.Loading
import app.vitalwatch.ui.components.SectionTitle
import app.vitalwatch.ui.home.PatientStatusCard

private val TABS = listOf("Agora", "Histórico", "Cuidadores", "Pulseira")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PatientDetailScreen(vm: PatientViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollStatus() } }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(vm.patient?.name ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                vm.error != null && vm.patient == null -> ErrorState(vm.error!!, onRetry = vm::retry)
                vm.patient == null -> Loading()
                else -> {
                    TabRow(selectedTabIndex = tab) {
                        TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        when (tab) {
                            0 -> nowTab(vm)
                            1 -> historyTab(vm)
                            2 -> caregiversTab(vm)
                            else -> deviceTab(vm)
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.nowTab(vm: PatientViewModel) {
    item { PatientStatusCard(vm.patient!!, vm.status, onClick = {}) }
    val active = vm.status?.activeAlerts.orEmpty()
    if (active.isNotEmpty()) {
        item { SectionTitle("Em andamento") }
        items(active, key = { it.id }) { a ->
            AlertCard(a, null, vm.permissions.acknowledgeAlerts, vm.busy, onAcknowledge = { vm.acknowledge(a) })
        }
    }
    val sample = vm.status?.device?.lastSample
    if (sample != null) {
        item { SectionTitle("Último registro") }
        item {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoRow("Postura", Labels.posture(sample.posture))
                    InfoRow("Movimento", Labels.movement(sample.movement).replaceFirstChar { it.uppercase() })
                    InfoRow("Registrado", Time.ago(sample.at))
                }
            }
        }
    }
    item {
        Text(
            "O VitalWatch sinaliza o que merece atenção. Quem interpreta e decide é a equipe de saúde.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

private fun LazyListScope.historyTab(vm: PatientViewModel) {
    if (!vm.permissions.viewHistory) {
        item { EmptyState("Sem acesso ao histórico", "O responsável pelo cadastro não liberou o histórico para você.") }
        return
    }
    item { SectionTitle("Alertas") }
    if (vm.alerts.isEmpty()) item { Text("Nenhum alerta registrado.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    items(vm.alerts, key = { it.id }) { a ->
        AlertCard(a, null, vm.permissions.acknowledgeAlerts, vm.busy, onAcknowledge = { vm.acknowledge(a) })
    }
    item { SectionTitle("Quem fez o quê") }
    items(vm.history) { e ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("${Labels.history(e.type)}: ${e.detail}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "${Time.format(e.at)}${e.by?.let { " · ${it.name}" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
    }
}

private fun LazyListScope.caregiversTab(vm: PatientViewModel) {
    items(vm.careLinks, key = { it.id }) { link -> CareLinkCard(vm, link) }
    if (vm.canManageFamily) item { InviteForm(vm) }
    if (vm.isOwner) item { TopicForm(vm) }
}

@Composable
private fun CareLinkCard(vm: PatientViewModel, link: CareLink) {
    val isMe = link.caregiver.id == vm.me?.id
    var confirm by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(link.caregiver.name + if (isMe) " (você)" else "", style = MaterialTheme.typography.titleMedium)
                    val extra = listOfNotNull(link.caregiver.email, link.caregiver.phone).joinToString(" · ")
                    Text(
                        Labels.relation(link.relation) + if (link.isOwner) " · responsável pelo cadastro" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (extra.isNotEmpty()) Text(extra, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!link.isOwner && (isMe || vm.isOwner)) {
                    TextButton(onClick = { confirm = true }, enabled = !vm.busy) { Text(if (isMe) "Sair" else "Remover") }
                }
            }
            if (vm.isOwner && !link.isOwner && !isMe) {
                Spacer(Modifier.height(8.dp))
                PermissionSwitch("Recebe alertas", link.permissions.receiveAlerts, vm.busy) { vm.setPermission(link, link.permissions.copy(receiveAlerts = it)) }
                PermissionSwitch("Vê o histórico", link.permissions.viewHistory, vm.busy) { vm.setPermission(link, link.permissions.copy(viewHistory = it)) }
                PermissionSwitch("Pode marcar alerta como atendido", link.permissions.acknowledgeAlerts, vm.busy) {
                    vm.setPermission(link, link.permissions.copy(acknowledgeAlerts = it))
                }
                PermissionSwitch("Gerencia a pulseira", link.permissions.manageDevice, vm.busy) { vm.setPermission(link, link.permissions.copy(manageDevice = it)) }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (isMe) "Deixar de acompanhar?" else "Remover ${link.caregiver.name}?") },
            text = { Text(if (isMe) "Você não verá mais este paciente nem receberá alertas." else "A pessoa perde o acesso a este paciente.") },
            confirmButton = { TextButton(onClick = { confirm = false; vm.revoke(link) }) { Text("Confirmar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PermissionSwitch(label: String, checked: Boolean, busy: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = !busy)
    }
}

@Composable
private fun InviteForm(vm: PatientViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var relation by rememberSaveable { mutableStateOf("responsavel") }
    SectionTitle("Vincular alguém")
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (vm.isOwner) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(relation == "responsavel", { relation = "responsavel" }, label = { Text("Família") })
                    FilterChip(relation == "enfermagem", { relation = "enfermagem" }, label = { Text("Enfermagem") })
                }
            }
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("E-mail da conta da pessoa") }, singleLine = true)
            Text(
                "A pessoa precisa ter criado a conta no app antes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            Button(onClick = { vm.invite(email, relation) { email = "" } }, enabled = !vm.busy && email.contains('@')) { Text("Vincular") }
        }
    }
}

@Composable
private fun TopicForm(vm: PatientViewModel) {
    var topic by rememberSaveable(vm.patient?.ntfyTopic) { mutableStateOf(vm.patient?.ntfyTopic.orEmpty()) }
    SectionTitle("Alertas no celular")
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Tópico ntfy configurado no gateway deste paciente. Quem recebe alertas passa a ser avisado no celular.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(topic, { topic = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), label = { Text("Tópico") }, singleLine = true)
            Button(onClick = { vm.saveTopic(topic) }, enabled = !vm.busy && topic != vm.patient?.ntfyTopic.orEmpty()) { Text("Salvar") }
        }
    }
}

private fun LazyListScope.deviceTab(vm: PatientViewModel) {
    val device = vm.status?.device
    if (device == null) {
        item { EmptyState("Sem pulseira", "Este paciente ainda não está com uma pulseira.") }
        if (vm.freeDevices.isNotEmpty()) {
            item { SectionTitle("Pulseiras livres") }
            items(vm.freeDevices, key = { it.id }) { d ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Pulseira ${d.bandNumber}" + (d.deviceName?.let { " · $it" } ?: ""), Modifier.weight(1f))
                        Button(onClick = { vm.assign(d) }, enabled = !vm.busy) { Text("Colocar") }
                    }
                }
            }
        }
        return
    }
    item {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pulseira ${device.bandNumber}", style = MaterialTheme.typography.titleLarge)
                InfoRow("Situação", if (device.online) "Enviando dados" else "Sem sinal")
                InfoRow("Último sinal", Time.ago(device.lastSeenAt))
                InfoRow("Bateria", device.batteryPct?.let { "${it.toInt()}%" } ?: "—")
                InfoRow("Sinal do gateway", device.rssi?.let { "${it.toInt()} dBm" } ?: "—")
                InfoRow("Firmware", device.firmware ?: "—")
                InfoRow("Com o paciente desde", Time.format(device.assignedAt))
            }
        }
    }
    if (vm.permissions.manageDevice) {
        item { ReleaseActions(vm) }
    }
}

@Composable
private fun ReleaseActions(vm: PatientViewModel) {
    var confirm by remember { mutableStateOf(false) }
    var revokeFamily by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        OutlinedButton(onClick = vm::beep, enabled = !vm.busy) { Text("Bipar para achar") }
        OutlinedButton(onClick = { confirm = true }, enabled = !vm.busy) { Text("Retirar pulseira") }
    }
    if (confirm) {
        val nurse = vm.me?.isNurse == true || vm.me?.isAdmin == true
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Retirar a pulseira?") },
            text = {
                Column {
                    Text("Os dados deixam de chegar para este paciente. O histórico continua guardado.")
                    if (nurse) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Checkbox(revokeFamily, { revokeFamily = it })
                            Spacer(Modifier.width(4.dp))
                            Text("Encerrar também o acesso da família (alta)")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { confirm = false; vm.release(revokeFamily) }) { Text("Retirar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
