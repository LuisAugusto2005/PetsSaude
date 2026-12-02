package com.vitalwatch.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.Sessao

@Composable
fun PendingApprovalScreen(vm: VitalWatchViewModel, pendente: Sessao.PendenteAprovacao, voltarAoLogin: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Default.Warning,
            contentDescription = null,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.tertiary,
        )
        Text(
            "Conta em análise",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Sua conta de enfermagem" +
                (pendente.nome.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
                " está em análise. Um administrador precisa aprovar seu acesso antes de você " +
                "ver pacientes vinculados.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = voltarAoLogin, modifier = Modifier.fillMaxWidth()) {
            Text("Tentar entrar de novo")
        }
        Text(
            "Toque para voltar à tela de login e digitar sua senha outra vez — é assim que você " +
                "confere se a aprovação já aconteceu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
        OutlinedButton(onClick = voltarAoLogin, modifier = Modifier.fillMaxWidth()) {
            Text("Usar outra conta")
        }
    }
}
