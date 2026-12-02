package com.vitalwatch.app.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel

@Composable
fun PatientDetailScreen(
    vm: VitalWatchViewModel,
    patientId: String,
    abrirCareLinks: () -> Unit,
    abrirDispositivo: () -> Unit,
) {
    val paciente = vm.pacientes.firstOrNull { it.id == patientId }

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(paciente?.nome ?: "Paciente", style = MaterialTheme.typography.headlineMedium)

        OutlinedButton(onClick = abrirCareLinks, modifier = Modifier.fillMaxWidth()) {
            Text("Cuidadores vinculados")
        }
        OutlinedButton(onClick = abrirDispositivo, modifier = Modifier.fillMaxWidth()) {
            Text("Dispositivo (pulseira)")
        }
    }
}
