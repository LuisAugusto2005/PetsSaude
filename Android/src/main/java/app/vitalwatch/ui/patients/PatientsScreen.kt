package app.vitalwatch.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vitalwatch.ui.Labels
import app.vitalwatch.ui.MainViewModel
import app.vitalwatch.ui.components.Dot
import app.vitalwatch.ui.components.EmptyState
import app.vitalwatch.ui.components.Loading
import app.vitalwatch.ui.theme.Severity

@Composable
fun PatientsScreen(vm: MainViewModel, contentPadding: PaddingValues, onOpen: (String) -> Unit, onCreate: () -> Unit) {
    if (!vm.loaded) return Loading()
    val canCreate = vm.user?.isNurse == true || vm.user?.isAdmin == true
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pacientes", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (canCreate) Button(onClick = onCreate) { Text("Novo paciente") }
            }
        }
        if (vm.patients.isEmpty()) {
            item {
                EmptyState(
                    "Nenhum paciente",
                    if (canCreate) "Cadastre um paciente para atribuir uma pulseira." else "Quando a enfermagem vincular você a alguém, aparece aqui.",
                )
            }
        }
        items(vm.patients, key = { it.id }) { p ->
            val st = vm.statuses[p.id]
            val s = Severity.colors
            val color = when {
                st?.activeAlerts?.any { it.level == "critical" } == true -> s.critical
                st?.activeAlerts?.isNotEmpty() == true -> s.warn
                st?.device?.online == true -> s.ok
                else -> s.muted
            }
            OutlinedCard(onClick = { onOpen(p.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(color)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        val role = Labels.relation(p.myAccess.relation) + if (p.myAccess.isOwner) " · responsável pelo cadastro" else ""
                        Text(role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    st?.device?.let {
                        Text("Pulseira ${it.bandNumber}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun CreatePatientDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo paciente") },
        text = {
            Column {
                Text(
                    "Só o nome. O VitalWatch não é prontuário: dados clínicos ficam fora daqui.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Nome") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim()) }, enabled = name.trim().length >= 2) { Text("Cadastrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
