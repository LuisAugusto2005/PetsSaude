package app.vitalwatch.ui

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Labels {
    fun posture(id: String?) = when (id) {
        "standing" -> "Em pé"
        "sitting" -> "Sentado(a)"
        "lying" -> "Deitado(a)"
        "moving" -> "Em movimento"
        else -> "Postura desconhecida"
    }

    fun movement(id: String?) = when (id) {
        "rest" -> "em repouso"
        "light" -> "movimento leve"
        "walking" -> "andando"
        "tremor" -> "com tremor"
        "agitated" -> "agitado(a)"
        else -> "movimento desconhecido"
    }

    fun alert(key: String) = when (key) {
        "panic" -> "Botão de pânico"
        "fall" -> "Queda detectada"
        "tremor" -> "Tremor"
        "odd_motion" -> "Movimento atípico"
        else -> key
    }

    fun alertStatus(status: String) = when (status) {
        "active" -> "Em andamento"
        "normalized" -> "Passou"
        "acknowledged" -> "Atendido"
        else -> status
    }

    fun relation(r: String?) = when (r) {
        "enfermagem" -> "Enfermagem"
        "responsavel" -> "Família"
        else -> "Administração"
    }

    fun history(type: String) = when (type) {
        "patient_created" -> "Paciente cadastrado"
        "caregiver_linked" -> "Cuidador vinculado"
        "caregiver_revoked" -> "Cuidador removido"
        "device_assigned" -> "Pulseira colocada"
        "device_released" -> "Pulseira retirada"
        "alert_acknowledged" -> "Alerta atendido"
        else -> type
    }
}

object Time {
    private val dateTime = DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale("pt", "BR")).withZone(ZoneId.systemDefault())

    fun parse(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** "agora", "há 5 min", "há 2 h", senao data e hora. */
    fun ago(iso: String?, now: Instant = Instant.now()): String {
        val t = parse(iso) ?: return "—"
        val d = Duration.between(t, now)
        return when {
            d.seconds < 45 -> "agora"
            d.toMinutes() < 60 -> "há ${d.toMinutes().coerceAtLeast(1)} min"
            d.toHours() < 24 -> "há ${d.toHours()} h"
            else -> dateTime.format(t)
        }
    }

    fun format(iso: String?): String = parse(iso)?.let(dateTime::format) ?: "—"
}
