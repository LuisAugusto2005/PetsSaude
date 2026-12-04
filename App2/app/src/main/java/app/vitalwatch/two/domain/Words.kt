package app.vitalwatch.two.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Como a pessoa esta, em uma palavra que vira cor. */
enum class Mood { Fine, Attention, Emergency, Quiet, NoBand }

/** Leitura humana do estado ao vivo de uma pessoa. */
data class Reading(val mood: Mood, val headline: String, val alarm: Alarm? = null)

object Words {
    private val br = Locale("pt", "BR")

    fun posture(p: String?): String? = when (p) {
        "standing" -> "em pé"
        "sitting" -> "sentado"
        "lying" -> "deitado"
        "moving" -> "em movimento"
        else -> null
    }

    fun movement(m: String?): String? = when (m) {
        "rest" -> "parado"
        "light" -> "mexendo-se pouco"
        "walking" -> "andando"
        "tremor" -> "com tremor"
        "agitated" -> "agitado"
        else -> null
    }

    fun alarm(key: String): String = when (key) {
        "panic" -> "Botão de pânico"
        "fall" -> "Queda"
        "tremor" -> "Tremor"
        "odd_motion" -> "Movimento estranho"
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    fun via(v: String?): String? = when (v) {
        "app" -> "pelo app"
        "device" -> "na pulseira"
        null -> null
        else -> v
    }

    fun relation(r: String?): String = when (r) {
        "responsavel" -> "Família"
        "enfermagem" -> "Enfermagem"
        else -> r ?: "—"
    }

    fun role(r: String): String = when (r) {
        "admin" -> "Administração"
        "responsavel" -> "Família"
        "enfermagem" -> "Enfermagem"
        else -> r
    }

    fun happening(h: Happening): String = when (h.type) {
        "patient_created" -> "Cadastro criado"
        "caregiver_linked" -> "${h.detail} passou a acompanhar"
        "caregiver_revoked" -> "${h.detail} deixou de acompanhar"
        "device_assigned" -> "Recebeu a pulseira ${h.detail}"
        "device_released" -> "Devolveu a pulseira ${h.detail}"
        "alert_acknowledged" -> "${alarm(h.detail)} atendida"
        else -> h.detail
    }

    /** O estado do momento, do mais grave para o mais calmo. */
    fun read(live: Live?, now: Instant = Instant.now()): Reading {
        if (live == null) return Reading(Mood.Quiet, "Carregando…")
        val worst = live.activeAlerts.sortedWith(compareByDescending<Alarm> { it.isCritical }.thenByDescending { it.firstSeenAt }).firstOrNull()
        if (worst != null) {
            val mood = if (worst.isCritical) Mood.Emergency else Mood.Attention
            return Reading(mood, "${alarm(worst.alertKey)} · ${ago(worst.firstSeenAt, now)}", worst)
        }
        val band = live.device ?: return Reading(Mood.NoBand, "Sem pulseira no momento")
        if (!band.online) {
            val seen = band.lastSeenAt ?: return Reading(Mood.Quiet, "A pulseira ainda não deu notícias")
            return Reading(Mood.Quiet, "Sem notícias ${ago(seen, now)}")
        }
        val s = band.lastSample
        val doing = listOfNotNull(movement(s?.movement) ?: posture(s?.posture)).firstOrNull()
        return Reading(Mood.Fine, if (doing != null) "Está bem · $doing" else "Está bem")
    }

    fun ago(iso: String?, now: Instant = Instant.now()): String {
        val t = parse(iso) ?: return "—"
        val d = Duration.between(t, now)
        val zone = ZoneId.systemDefault()
        return when {
            d.seconds < 45 -> "agora"
            d.toMinutes() < 60 -> "há ${d.toMinutes().coerceAtLeast(1)} min"
            d.toHours() < 24 && t.atZone(zone).toLocalDate() == LocalDate.now(zone) -> "há ${d.toHours()} h"
            t.atZone(zone).toLocalDate() == LocalDate.now(zone).minusDays(1) -> "ontem, ${clock(iso)}"
            else -> DateTimeFormatter.ofPattern("d 'de' MMM", br).format(t.atZone(zone))
        }
    }

    fun clock(iso: String?): String {
        val t = parse(iso) ?: return ""
        return DateTimeFormatter.ofPattern("HH:mm").format(t.atZone(ZoneId.systemDefault()))
    }

    /** Rotulo do dia para agrupar listas: Hoje, Ontem, 2 de dez. */
    fun day(iso: String?): String {
        val t = parse(iso) ?: return "Sem data"
        val zone = ZoneId.systemDefault()
        val d = t.atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (d) {
            today -> "Hoje"
            today.minusDays(1) -> "Ontem"
            else -> DateTimeFormatter.ofPattern(if (d.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", br).format(d)
        }
    }

    fun greeting(now: LocalTime = LocalTime.now()): String = when (now.hour) {
        in 5..11 -> "Bom dia"
        in 12..17 -> "Boa tarde"
        else -> "Boa noite"
    }

    fun today(): String =
        DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", br).format(LocalDate.now()).replaceFirstChar { it.uppercase() }

    fun battery(pct: Double?): String = pct?.let { "${it.toInt()}%" } ?: "—"

    fun parse(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }
}
