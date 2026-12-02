package app.vitalwatch.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vitalwatch.data.LEVEL_CRITICAL
import app.vitalwatch.data.Patient
import app.vitalwatch.data.PatientStatus
import app.vitalwatch.ui.Labels
import app.vitalwatch.ui.MainViewModel
import app.vitalwatch.ui.Time
import app.vitalwatch.ui.components.Dot
import app.vitalwatch.ui.components.EmptyState
import app.vitalwatch.ui.components.ErrorState
import app.vitalwatch.ui.components.Loading
import app.vitalwatch.ui.theme.Severity

@Composable
fun HomeScreen(vm: MainViewModel, contentPadding: PaddingValues, onOpenPatient: (String) -> Unit, onCreatePatient: () -> Unit) {
    when {
        !vm.loaded -> Loading()
        vm.error != null && vm.patients.isEmpty() -> ErrorState(vm.error!!, onRetry = { vm.retry() })
        else -> LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val first = vm.user?.name?.substringBefore(' ').orEmpty()
                Text("Olá, $first", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
                Text(
                    summary(vm),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
            if (vm.patients.isEmpty()) {
                item {
                    if (vm.user?.isNurse == true || vm.user?.isAdmin == true) {
                        EmptyState("Nenhum paciente ainda", "Cadastre o primeiro paciente para colocar uma pulseira e acompanhar.") {
                            Button(onClick = onCreatePatient) { Text("Cadastrar paciente") }
                        }
                    } else {
                        EmptyState(
                            "Você ainda não acompanha ninguém",
                            "Peça à enfermagem responsável para vincular sua conta (${vm.user?.email}) ao paciente.",
                        )
                    }
                }
            }
            items(sortedByUrgency(vm.patients, vm), key = { it.id }) { p ->
                PatientStatusCard(p, vm.statuses[p.id], onClick = { onOpenPatient(p.id) })
            }
        }
    }
}

private fun summary(vm: MainViewModel): String {
    val alerting = vm.patients.count { vm.statuses[it.id]?.activeAlerts?.isNotEmpty() == true }
    return when {
        vm.patients.isEmpty() -> ""
        alerting == 1 -> "1 paciente precisa de atenção agora."
        alerting > 1 -> "$alerting pacientes precisam de atenção agora."
        else -> "Tudo tranquilo com ${if (vm.patients.size == 1) "quem você acompanha" else "seus ${vm.patients.size} pacientes"}."
    }
}

/** Quem tem alerta critico primeiro, depois aviso, depois o resto por nome. */
private fun sortedByUrgency(list: List<Patient>, vm: MainViewModel) = list.sortedWith(
    compareByDescending<Patient> { p ->
        val alerts = vm.statuses[p.id]?.activeAlerts.orEmpty()
        when {
            alerts.any { it.level == LEVEL_CRITICAL } -> 2
            alerts.isNotEmpty() -> 1
            else -> 0
        }
    }.thenBy { it.name },
)

@Composable
fun PatientStatusCard(patient: Patient, status: PatientStatus?, onClick: () -> Unit) {
    val s = Severity.colors
    val alerts = status?.activeAlerts.orEmpty()
    val critical = alerts.any { it.level == LEVEL_CRITICAL }
    val device = status?.device
    val (bannerColor, bannerSoft, bannerText) = when {
        critical -> Triple(s.critical, s.criticalSoft, Labels.alert(alerts.first { it.level == LEVEL_CRITICAL }.alertKey))
        alerts.isNotEmpty() -> Triple(s.warn, s.warnSoft, Labels.alert(alerts.first().alertKey))
        status == null -> Triple(s.muted, s.mutedSoft, "Carregando…")
        device == null -> Triple(s.muted, s.mutedSoft, "Sem pulseira")
        !device.online -> Triple(s.muted, s.mutedSoft, "Pulseira sem sinal")
        else -> Triple(s.ok, s.okSoft, "Tudo bem")
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Surface(color = bannerSoft, contentColor = bannerColor, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(bannerColor)
                Spacer(Modifier.width(10.dp))
                Text(bannerText, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (alerts.isNotEmpty()) Text(Time.ago(alerts.first().firstSeenAt), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.padding(16.dp)) {
            Text(patient.name, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            val sample = device?.lastSample
            val line = when {
                device == null -> "Nenhuma pulseira atribuída a este paciente."
                sample == null -> "A pulseira ${device.bandNumber} ainda não enviou dados."
                else -> "${Labels.posture(sample.posture)}, ${Labels.movement(sample.movement)}"
            }
            Text(line, style = MaterialTheme.typography.bodyLarge)
            if (device != null) {
                Spacer(Modifier.height(8.dp))
                val battery = device.batteryPct?.let { "Bateria ${it.toInt()}% · " } ?: ""
                Text(
                    "${battery}Pulseira ${device.bandNumber} · último sinal ${Time.ago(device.lastSeenAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
