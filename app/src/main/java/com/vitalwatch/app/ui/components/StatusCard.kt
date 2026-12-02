package com.vitalwatch.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.ui.theme.Severidade
import com.vitalwatch.app.ui.theme.severidadeCores

/** Card genérico de métrica (título + valor + detalhe), opcionalmente realçado por severidade. */
@Composable
fun StatusCard(
    titulo: String,
    valor: String,
    detalhe: String? = null,
    severidade: Severidade? = null,
    modifier: Modifier = Modifier,
) {
    val cores: CardColors = if (severidade != null) {
        val c = severidadeCores(severidade)
        CardDefaults.cardColors(containerColor = c.fundo, contentColor = c.conteudo)
    } else {
        CardDefaults.cardColors()
    }
    Card(modifier, colors = cores) {
        Column(Modifier.padding(12.dp)) {
            Text(titulo, style = MaterialTheme.typography.labelMedium)
            Text(valor, style = MaterialTheme.typography.titleLarge)
            if (detalhe != null) Text(detalhe, style = MaterialTheme.typography.bodySmall)
        }
    }
}
