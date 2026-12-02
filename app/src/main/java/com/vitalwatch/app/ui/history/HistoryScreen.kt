package com.vitalwatch.app.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.Sessao
import com.vitalwatch.app.ui.components.PatientPicker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val formatoHora = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

@Composable
fun HistoryScreen(vm: VitalWatchViewModel) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Text("Histórico", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Quem foi vinculado, quando a pulseira foi colocada e retirada, quem reconheceu " +
                    "cada alerta. Fica no servidor e não se perde ao fechar o app.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (vm.sessao is Sessao.Ativa) {
            PatientPicker(vm.pacientes, vm.pacienteDoBackend?.id, vm::selecionarPaciente)
        }
        if (vm.historicoDoBackend.isEmpty()) {
            Text(
                "Sem eventos registrados para este paciente.",
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(vm.historicoDoBackend) { e ->
                    ListItem(
                        headlineContent = { Text(tituloDoEvento(e.tipo)) },
                        supportingContent = {
                            Text(formatoHora.format(Date(e.emMs)) + " · " + e.detalhe + (e.por?.let { " · por $it" } ?: ""))
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/** Os mesmos tipos de evento que o backend produz em history.service.ts. */
private fun tituloDoEvento(tipo: String) = when (tipo) {
    "paciente_cadastrado" -> "Paciente cadastrado"
    "cuidador_vinculado" -> "Cuidador vinculado"
    "cuidador_revogado" -> "Cuidador removido"
    "pulseira_atribuida" -> "Pulseira colocada"
    "pulseira_liberada" -> "Pulseira retirada"
    "alerta_reconhecido" -> "Alerta atendido"
    else -> tipo
}
