package app.vitalwatch.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vitalwatch.ui.MainViewModel
import app.vitalwatch.ui.components.AlertCard
import app.vitalwatch.ui.components.EmptyState
import app.vitalwatch.ui.components.Loading
import app.vitalwatch.ui.components.SectionTitle

@Composable
fun AlertsScreen(vm: MainViewModel, contentPadding: PaddingValues) {
    var loading by remember { mutableStateOf(vm.alerts.isEmpty()) }
    LaunchedEffect(vm.patients) {
        vm.refreshAlerts()
        loading = false
    }
    if (loading && vm.alerts.isEmpty()) return Loading()

    // Ativos: o que ainda precisa de alguem. Inclui travados ja "passados" e nao atendidos.
    val active = vm.alerts.filter { it.status == "active" || (it.isLatched && it.status == "normalized") }
    val recent = vm.alerts - active.toSet()

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Alertas", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
        }
        if (vm.alerts.isEmpty()) {
            item { EmptyState("Nenhum alerta", "Quando a pulseira detectar uma queda, o botão de pânico ou tremor, aparece aqui.") }
        }
        if (active.isNotEmpty()) {
            item { SectionTitle("Precisam de atenção") }
            items(active, key = { it.id }) { a ->
                AlertCard(a, vm.patientName(a.patientId), vm.canAcknowledge(a), a.id in vm.acknowledging, onAcknowledge = { vm.acknowledge(a) })
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Recentes") }
            items(recent, key = { it.id }) { a ->
                AlertCard(a, vm.patientName(a.patientId), vm.canAcknowledge(a), a.id in vm.acknowledging, onAcknowledge = { vm.acknowledge(a) })
            }
        }
    }
}
