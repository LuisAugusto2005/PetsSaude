package com.vitalwatch.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.AppSettings

@Composable
fun ServerConfigScreen(vm: VitalWatchViewModel) {
    val s = vm.settings
    var backend by rememberSaveable(s) { mutableStateOf(s.backendUrl) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Configurar servidor", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Para entrar com uma conta, o app precisa saber o endereço do servidor VitalWatch. " +
                "Sem isso, só o acompanhamento ao vivo pela rede local funciona.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = backend,
            onValueChange = { backend = it },
            label = { Text("Endereço do servidor") },
            placeholder = { Text("ex.: vitalwatchserver.onrender.com") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { backend = "https://vitalwatchserver.onrender.com" }) {
                Text("Usar servidor padrão")
            }
        }
        Button(
            onClick = { vm.salvar(s.copy(backendUrl = backend.trim())) },
            enabled = backend.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Salvar e continuar") }
        vm.mensagemConfig?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
