package com.vitalwatch.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.vitalwatch.app.data.BackendClient
import com.vitalwatch.app.data.NtfyMessage
import com.vitalwatch.app.data.Telemetria

/** Severidade visual de um alerta, única fonte de verdade de cor seja a leitura do gateway ou do backend. */
enum class Severidade { CRITICA, ALERTA, INFO, NORMALIZADA, OK }

data class SeveridadeCores(val fundo: Color, val conteudo: Color)

@Composable
fun severidadeCores(s: Severidade): SeveridadeCores = when (s) {
    Severidade.CRITICA -> SeveridadeCores(AlertCriticalBg, AlertCriticalOn)
    Severidade.ALERTA -> SeveridadeCores(AlertWarnBg, AlertWarnOn)
    Severidade.INFO -> SeveridadeCores(AlertInfoBg, AlertInfoOn)
    Severidade.NORMALIZADA -> SeveridadeCores(AlertNormalizedBg, OnSurfaceLight)
    Severidade.OK -> SeveridadeCores(MintSuccess, Color.White)
}

fun Telemetria.Alerta.severidade(): Severidade = when {
    !ativo -> Severidade.NORMALIZADA
    nivel == "critical" -> Severidade.CRITICA
    nivel == "warn" -> Severidade.ALERTA
    else -> Severidade.INFO
}

fun BackendClient.AlertaBackend.severidade(): Severidade = when {
    reconhecido || status == "normalized" -> Severidade.NORMALIZADA
    nivel == "critical" -> Severidade.CRITICA
    nivel == "warn" -> Severidade.ALERTA
    else -> Severidade.INFO
}

// O gateway usa prioridade 5 para alerta crítico e 3 para os demais (ver AlertsScreen original).
fun NtfyMessage.severidade(): Severidade = if (priority >= 5) Severidade.CRITICA else Severidade.INFO
