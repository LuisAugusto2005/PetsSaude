package com.vitalwatch.app.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel

@Composable
fun PatientsScreen(vm: VitalWatchViewModel, abrirPaciente: (String) -> Unit) {
    val multiplos = vm.pacientes.size > 1

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp)) {
            Text(if (multiplos) "Pacientes" else "Paciente", style = MaterialTheme.typography.headlineSmall)
            if (vm.pacientes.isEmpty()) {
                Text(
                    "Nenhum paciente vinculado a esta conta. Quem dá acesso a um paciente é quem o " +
                        "cadastrou — o papel sozinho não dá acesso a ninguém.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.pacientes, key = { it.id }) { p ->
                Card(
                    onClick = { abrirPaciente(p.id) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(p.nome, style = MaterialTheme.typography.titleLarge)
                        Text("Ver ficha, dispositivo e cuidadores", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
