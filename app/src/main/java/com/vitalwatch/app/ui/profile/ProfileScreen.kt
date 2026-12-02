package com.vitalwatch.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.Sessao

@Composable
fun ProfileScreen(vm: VitalWatchViewModel, abrirAvancado: () -> Unit) {
    val sessao = vm.sessao

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Perfil", style = MaterialTheme.typography.headlineMedium)

        if (sessao is Sessao.Ativa) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(sessao.nome.ifBlank { sessao.email }, style = MaterialTheme.typography.titleLarge)
                    Text(sessao.email, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        sessao.papeis.joinToString(", ").ifBlank { "sem papel" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            TextButton(onClick = vm::sair, modifier = Modifier.fillMaxWidth()) { Text("Sair da conta") }
        }

        OutlinedButton(onClick = abrirAvancado, modifier = Modifier.fillMaxWidth()) {
            Text("Avançado (gateway, servidor, diagnóstico)")
        }

        Text(
            "Protótipo em desenvolvimento. Não substitui avaliação clínica.",
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
