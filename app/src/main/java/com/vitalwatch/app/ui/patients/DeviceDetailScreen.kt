package com.vitalwatch.app.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel

@Composable
fun DeviceDetailScreen(vm: VitalWatchViewModel) {
    val deviceId = vm.pulseiraNoBackend
    LaunchedEffect(deviceId) { deviceId?.let { vm.carregarDispositivo(it) } }
    val d = vm.dispositivoDoPaciente

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Dispositivo", style = MaterialTheme.typography.headlineSmall)
        if (vm.carregandoDispositivo) LinearProgressIndicator(Modifier)
        if (deviceId == null) {
            Text(
                "Ainda não sabemos qual é a pulseira deste paciente no servidor — isso é " +
                    "aprendido no primeiro repasse de telemetria.",
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }
        if (d == null) {
            Text("Carregando dados do dispositivo…", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Linha("Nome", d.deviceName.ifBlank { "Pulseira nº ${d.bandNumber}" })
        Linha("Firmware", d.firmware)
        Linha("Status", d.status)
        Linha("Bateria", d.batteryPct?.let { "$it%" } ?: "—")
        Linha("Sinal (RSSI)", d.rssi?.let { "$it dBm" } ?: "—")
        Linha("Sensibilidade a queda", d.fallSensitivity?.toString() ?: "padrão")
        Linha("Sensibilidade a tremor", d.tremorSensitivity?.toString() ?: "padrão")
    }
}

@Composable
private fun Linha(titulo: String, valor: String) {
    Row {
        Text(titulo, modifier = Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Text(valor, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
    }
}
