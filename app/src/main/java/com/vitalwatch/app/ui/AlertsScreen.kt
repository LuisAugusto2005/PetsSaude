package com.vitalwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.BackendClient
import com.vitalwatch.app.data.NtfyMessage
import com.vitalwatch.app.data.Sessao
import com.vitalwatch.app.ui.components.AlertListItem
import com.vitalwatch.app.ui.components.PatientPicker
import com.vitalwatch.app.ui.theme.severidade
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val formatoHora = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())

/** Uma entrada unificada da lista, seja ela um aviso ao vivo (ntfy) ou um alerta persistido no backend. */
private sealed interface Entrada {
    val emMs: Long
    data class DoNtfy(val msg: NtfyMessage) : Entrada { override val emMs get() = msg.time * 1000 }
    data class DoBackend(val a: BackendClient.AlertaBackend) : Entrada { override val emMs get() = a.primeiroEmMs }
}

@Composable
fun AlertsScreen(vm: VitalWatchViewModel) {
    LaunchedEffect(vm.alertas.size) { vm.marcarAlertasLidos() }

    val entradas = (vm.alertas.map { Entrada.DoNtfy(it) } + vm.alertasDoBackend.map { Entrada.DoBackend(it) })
        .sortedByDescending { it.emMs }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Alertas", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Ao vivo e registrados no servidor, do mais recente ao mais antigo.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (vm.alertas.isNotEmpty()) {
                TextButton(onClick = vm::limparAlertas) { Text("Limpar avisos") }
            }
        }

        if (vm.sessao is Sessao.Ativa) {
            PatientPicker(vm.pacientes, vm.pacienteDoBackend?.id, vm::selecionarPaciente)
        }

        if (entradas.isEmpty()) {
            Text(
                "Nenhum alerta por aqui. Ótimo sinal.",
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(entradas, key = { it.emMs.toString() + it.hashCode() }) { entrada ->
                    when (entrada) {
                        is Entrada.DoNtfy -> {
                            val msg = entrada.msg
                            AlertListItem(
                                titulo = msg.title ?: "Aviso",
                                horario = formatoHora.format(Date(msg.time * 1000)),
                                severidade = msg.severidade(),
                                detalhe = msg.message,
                            )
                        }
                        is Entrada.DoBackend -> {
                            val a = entrada.a
                            AlertListItem(
                                titulo = tituloDoAlerta(a),
                                horario = formatoHora.format(Date(a.primeiroEmMs)),
                                severidade = a.severidade(),
                                detalhe = a.detalhe,
                                rotuloSeveridade = situacao(a),
                                ativo = !a.reconhecido,
                                acaoTexto = if (!a.reconhecido) "Atendi" else null,
                                onAcao = if (!a.reconhecido) ({ vm.reconhecerNoBackend(a.id) }) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tituloDoAlerta(a: BackendClient.AlertaBackend) = when (a.chave) {
    "panic" -> "Pedido de ajuda (botão)"
    "fall" -> "Queda detectada"
    "tremor" -> "Tremor"
    "odd_motion" -> "Movimento atípico"
    else -> a.chave
}

private fun situacao(a: BackendClient.AlertaBackend) = when {
    a.reconhecido -> "atendido"
    a.status == "normalized" -> "normalizou"
    a.travado -> "ativo, aguardando atendimento"
    else -> "ativo"
}
