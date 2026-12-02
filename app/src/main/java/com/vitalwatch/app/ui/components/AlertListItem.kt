package com.vitalwatch.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.vitalwatch.app.ui.theme.Severidade
import com.vitalwatch.app.ui.theme.severidadeCores

/** Item de alerta unificado: usado tanto para avisos ao vivo (gateway/ntfy) quanto para os persistidos no backend. */
@Composable
fun AlertListItem(
    titulo: String,
    horario: String,
    severidade: Severidade,
    detalhe: String? = null,
    rotuloSeveridade: String? = null,
    acaoTexto: String? = null,
    onAcao: (() -> Unit)? = null,
    ativo: Boolean = true,
) {
    val cores = severidadeCores(severidade)
    Card(
        Modifier
            .fillMaxWidth()
            .alpha(if (ativo) 1f else 0.6f),
        colors = CardDefaults.cardColors(containerColor = cores.fundo, contentColor = cores.conteudo),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            Text(horario + (rotuloSeveridade?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall)
            if (detalhe != null) Text(detalhe, style = MaterialTheme.typography.bodyMedium)
            if (acaoTexto != null && onAcao != null) {
                TextButton(onClick = onAcao) { Text(acaoTexto) }
            }
        }
    }
}
