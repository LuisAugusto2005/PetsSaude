package app.vitalwatch.two.feature.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.vitalwatch.two.core.app
import app.vitalwatch.two.core.design.Busy
import app.vitalwatch.two.core.design.Calm
import app.vitalwatch.two.core.design.LocalFlash
import app.vitalwatch.two.core.design.Oops
import app.vitalwatch.two.core.design.PillSegments
import app.vitalwatch.two.core.design.ScreenTitle
import app.vitalwatch.two.core.design.SectionLabel
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.breathingHalo
import app.vitalwatch.two.core.design.rememberBreath
import app.vitalwatch.two.core.design.softShadow
import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.domain.AlarmOf
import app.vitalwatch.two.domain.Words
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun AlertsScreen(bottomGap: PaddingValues, onOpen: (String) -> Unit) {
    val app = app()
    val board by app.board.state.collectAsState()
    val scope = rememberCoroutineScope()
    val flash = LocalFlash.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var past by remember { mutableStateOf<List<AlarmOf>?>(null) }
    var pastError by remember { mutableStateOf<String?>(null) }

    // "Antes": o historico de alertas de cada pessoa que a conta pode ver.
    suspend fun loadPast() {
        pastError = null
        try {
            past = coroutineScope {
                board.people.filter { it.grants.viewHistory }.map { person ->
                    async { runCatching { app.api.alarms(person.id) }.getOrDefault(emptyList()).map { AlarmOf(it, person) } }
                }.awaitAll().flatten().filterNot { it.alarm.isActive }.sortedByDescending { it.alarm.firstSeenAt }
            }
        } catch (e: ApiError) {
            pastError = e.message
        }
    }
    LaunchedEffect(tab, board.people) { if (tab == 1) loadPast() }

    val attend: (AlarmOf) -> Unit = { a ->
        scope.launch {
            try {
                app.api.attend(a.alarm.id)
                app.board.dropAlarm(a.alarm.id)
                flash("Pronto, marcado como atendido")
                past = null
            } catch (e: ApiError) {
                flash(e.message)
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottomGap.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding()) {
                ScreenTitle("Alertas", subtitle = if (board.activeAlarms.isEmpty()) "Nada pedindo atenção" else "${board.activeAlarms.size} pedindo atenção")
                Spacer(Modifier.height(8.dp))
                PillSegments(listOf("Agora", "Antes"), tab, { tab = it })
                Spacer(Modifier.height(6.dp))
            }
        }
        if (tab == 0) {
            val now = board.activeAlarms
            if (!board.loaded) item { Busy() }
            else if (now.isEmpty()) item { Calm("Tudo tranquilo", "Quando algo acontecer, aparece aqui e o celular avisa.") }
            else items(now, key = { it.alarm.id }) { a ->
                AlarmCard(a, prominent = a.alarm.isCritical, onOpen = { onOpen(a.person.id) }, onAttend = if (a.person.grants.acknowledgeAlerts) ({ attend(a) }) else null)
            }
        } else {
            val list = past
            when {
                pastError != null -> item { Oops(pastError!!) { scope.launch { loadPast() } } }
                list == null -> item { Busy() }
                list.isEmpty() -> item { Calm("Nada para lembrar", "Os alertas resolvidos ficam guardados aqui por dia.") }
                else -> list.groupBy { Words.day(it.alarm.firstSeenAt) }.forEach { (day, group) ->
                    item(key = "d$day") { SectionLabel(day) }
                    items(group, key = { "p" + it.alarm.id }) { a -> PastRow(a) { onOpen(a.person.id) } }
                }
            }
        }
    }
}

/**
 * Cartao de alerta ativo. Em destaque (critico), fica vermelho e respira; o resto
 * fica em ambar suave.
 */
@Composable
fun AlarmCard(a: AlarmOf, prominent: Boolean, onOpen: () -> Unit, onAttend: (() -> Unit)?) {
    val p = Soft.colors
    val tone = if (a.alarm.isCritical) p.emergency else p.attention
    val solid = prominent && a.alarm.isCritical
    val breath = if (solid) rememberBreath() else 0f
    val ink = if (solid) tone.onInk else p.text
    val sub = if (solid) tone.onInk.copy(alpha = 0.85f) else p.muted
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = if (solid) 6.dp else 0.dp)
            .then(if (solid) Modifier.breathingHalo(tone.ink, breath) else Modifier)
            .softShadow(color = p.shadow, elevation = if (solid || p.dark) 0.dp else 8.dp)
            .clip(Soft.card)
            .background(if (solid) tone.ink else tone.wash)
            .clickable(onClick = onOpen)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (solid) tone.onInk.copy(alpha = 0.2f) else tone.ink.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Warning, null, tint = if (solid) tone.onInk else tone.ink, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("${Words.alarm(a.alarm.alertKey)} — ${a.person.name}", style = MaterialTheme.typography.titleLarge, color = ink)
                Text("Começou ${Words.ago(a.alarm.firstSeenAt)} · ${Words.clock(a.alarm.firstSeenAt)}", style = MaterialTheme.typography.bodyMedium, color = sub)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onAttend != null) {
                Row(
                    Modifier.weight(1f).height(52.dp).clip(Soft.button)
                        .background(if (solid) tone.onInk else tone.ink)
                        .clickable(onClick = onAttend),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Check, null, tint = if (solid) tone.ink else tone.onInk, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Atendi", style = MaterialTheme.typography.labelLarge, color = if (solid) tone.ink else tone.onInk)
                }
            }
            Box(
                Modifier.then(if (onAttend == null) Modifier.weight(1f) else Modifier).height(52.dp).clip(Soft.button)
                    .background(if (solid) tone.onInk.copy(alpha = 0.18f) else p.surface.copy(alpha = 0.7f))
                    .clickable(onClick = onOpen).padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Ver", style = MaterialTheme.typography.labelLarge, color = ink) }
        }
    }
}

@Composable
private fun PastRow(a: AlarmOf, onClick: () -> Unit) {
    val p = Soft.colors
    val tone = if (a.alarm.isCritical) p.emergency else p.attention
    Row(
        Modifier.fillMaxWidth().clip(Soft.button).background(p.surface).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(tone.ink.copy(alpha = 0.7f)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("${Words.alarm(a.alarm.alertKey)} — ${a.person.name}", style = MaterialTheme.typography.titleSmall, color = p.text)
            val how = when (a.alarm.status) {
                "acknowledged" -> listOfNotNull("Atendido", Words.via(a.alarm.acknowledgedVia), a.alarm.acknowledgedAt?.let { "às " + Words.clock(it) }).joinToString(" ")
                else -> "Passou sozinho"
            }
            Text(how, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
        Text(Words.clock(a.alarm.firstSeenAt), style = MaterialTheme.typography.labelMedium, color = p.muted)
    }
}
