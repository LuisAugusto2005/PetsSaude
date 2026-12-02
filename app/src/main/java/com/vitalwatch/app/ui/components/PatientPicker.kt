package com.vitalwatch.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.data.BackendClient

/** Seletor do paciente ativo. Fica invisível (não desenha nada) quando há 0 ou 1 paciente. */
@Composable
fun PatientPicker(
    pacientes: List<BackendClient.PacienteBackend>,
    selecionadoId: String?,
    onSelecionar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pacientes.size <= 1) return
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        pacientes.forEach { p ->
            FilterChip(
                selected = selecionadoId == p.id,
                onClick = { onSelecionar(p.id) },
                label = { Text(p.nome) },
            )
        }
    }
}
