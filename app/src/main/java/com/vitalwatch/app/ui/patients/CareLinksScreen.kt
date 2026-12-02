package com.vitalwatch.app.ui.patients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel

@Composable
fun CareLinksScreen(vm: VitalWatchViewModel, patientId: String) {
    LaunchedEffect(patientId) { vm.carregarCareLinks(patientId) }

    var email by rememberSaveable { mutableStateOf("") }
    var relacao by rememberSaveable { mutableStateOf("responsavel") }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Cuidadores vinculados", style = MaterialTheme.typography.headlineSmall)

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("E-mail do cuidador a convidar") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = relacao == "responsavel", onClick = { relacao = "responsavel" }, label = { Text("Cuidador/família") })
                FilterChip(selected = relacao == "enfermagem", onClick = { relacao = "enfermagem" }, label = { Text("Enfermagem") })
            }
            Button(
                onClick = { vm.convidarCuidador(patientId, email.trim(), relacao); email = "" },
                enabled = email.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Convidar") }
            vm.mensagemCareLinks?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (vm.carregandoCareLinks) LinearProgressIndicator(Modifier.fillMaxWidth())

        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(vm.careLinks, key = { it.id }) { link ->
                ListItem(
                    headlineContent = { Text(link.cuidador.nome.ifBlank { link.cuidador.email }) },
                    supportingContent = {
                        Text("${link.relacao}${if (link.isOwner) " · responsável principal" else ""} · ${link.status}")
                    },
                    trailingContent = {
                        if (!link.isOwner && link.status == "active") {
                            TextButton(onClick = { vm.revogarCuidador(patientId, link.id) }) { Text("Revogar") }
                        }
                    },
                )
            }
        }
    }
}
