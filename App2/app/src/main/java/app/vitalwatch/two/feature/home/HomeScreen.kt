package app.vitalwatch.two.feature.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import app.vitalwatch.two.core.app
import app.vitalwatch.two.core.design.BatteryGlyph
import app.vitalwatch.two.core.design.BigButton
import app.vitalwatch.two.core.design.Busy
import app.vitalwatch.two.core.design.Calm
import app.vitalwatch.two.core.design.Chip
import app.vitalwatch.two.core.design.Initial
import app.vitalwatch.two.core.design.LocalFlash
import app.vitalwatch.two.core.design.MoodDot
import app.vitalwatch.two.core.design.Oops
import app.vitalwatch.two.core.design.RoundIcon
import app.vitalwatch.two.core.design.ScreenTitle
import app.vitalwatch.two.core.design.SectionLabel
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.SoftCard
import app.vitalwatch.two.core.design.SoftField
import app.vitalwatch.two.core.design.SoftSheet
import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Me
import app.vitalwatch.two.domain.Mood
import app.vitalwatch.two.domain.Person
import app.vitalwatch.two.domain.Words
import app.vitalwatch.two.feature.alerts.AlarmCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(me: Me, bottomGap: PaddingValues, onOpen: (String) -> Unit) {
    val app = app()
    val board by app.board.state.collectAsState()
    val scope = rememberCoroutineScope()
    val flash = LocalFlash.current
    var adding by remember { mutableStateOf(false) }

    val pull = rememberPullToRefreshState()
    if (pull.isRefreshing) {
        LaunchedEffect(Unit) {
            app.board.refresh()
            pull.endRefresh()
        }
    }

    val alarms = board.activeAlarms
    val people = board.people

    Box(Modifier.fillMaxSize().nestedScroll(pull.nestedScrollConnection)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 0.dp, bottom = bottomGap.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Box(Modifier.statusBarsPadding()) {
                    ScreenTitle("${Words.greeting()}, ${me.firstName}", subtitle = Words.today()) {
                        if (me.canCreatePatients) RoundIcon(Icons.Filled.Add, "Nova pessoa", { adding = true })
                    }
                }
            }

            board.error?.let { msg -> item { Oops(msg) { scope.launch { app.board.refresh() } } } }

            if (alarms.isNotEmpty()) {
                items(alarms, key = { "a" + it.alarm.id }) { a ->
                    AlarmCard(
                        a,
                        prominent = true,
                        onOpen = { onOpen(a.person.id) },
                        onAttend = if (a.person.grants.acknowledgeAlerts) {
                            {
                                scope.launch {
                                    try {
                                        app.api.attend(a.alarm.id)
                                        app.board.dropAlarm(a.alarm.id)
                                        flash("Pronto: ${Words.alarm(a.alarm.alertKey).lowercase()} marcada como atendida")
                                    } catch (e: ApiError) {
                                        flash(e.message)
                                    }
                                }
                            }
                        } else null,
                    )
                }
            }

            when {
                !board.loaded -> item { Busy() }
                people.isEmpty() -> item { EmptyHome(me) { adding = true } }
                people.size == 1 -> item(key = people[0].id) {
                    HeroCard(people[0], board.live[people[0].id]) { onOpen(people[0].id) }
                }
                else -> {
                    if (alarms.isNotEmpty()) item { SectionLabel("Todas as pessoas") }
                    items(people, key = { it.id }) { p -> PersonCard(p, board.live[p.id]) { onOpen(p.id) } }
                }
            }
        }
        PullToRefreshContainer(pull, Modifier.align(Alignment.TopCenter), containerColor = Soft.colors.surface, contentColor = Soft.colors.sage)
    }

    if (adding) {
        AddPersonSheet(onDismiss = { adding = false }, onAdded = { p ->
            adding = false
            scope.launch { app.board.refresh() }
            onOpen(p.id)
        })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonCard(person: Person, live: Live?, onClick: () -> Unit) {
    val p = Soft.colors
    val reading = Words.read(live)
    val tone = p.mood(reading.mood)
    SoftCard(onClick = onClick, modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Initial(person.initial, tone)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(person.name, style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodDot(tone, breathing = reading.mood == Mood.Emergency, size = 8.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(reading.headline, style = MaterialTheme.typography.bodyLarge, color = if (reading.mood == Mood.Fine) p.muted else tone.ink)
                }
            }
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = p.muted)
        }
        val band = live?.device
        if (band != null) {
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Words.posture(band.lastSample?.posture)?.let { Chip(it.replaceFirstChar(Char::uppercase)) }
                Chip(Words.battery(band.batteryPct), tone = if ((band.batteryPct ?: 100.0) < 20) p.attention else null) {
                    BatteryGlyph(band.batteryPct, if ((band.batteryPct ?: 100.0) < 20) p.attention.ink else p.text)
                }
                Chip("visto ${Words.ago(band.lastSeenAt)}")
            }
        }
    }
}

/** Uma pessoa so: o estado dela ocupa a tela, em letra grande. */
@Composable
private fun HeroCard(person: Person, live: Live?, onClick: () -> Unit) {
    val p = Soft.colors
    val reading = Words.read(live)
    val tone = p.mood(reading.mood)
    val band = live?.device
    SoftCard(onClick = onClick, padding = PaddingValues(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Initial(person.initial, tone, size = 72.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Acompanhando", style = MaterialTheme.typography.labelMedium, color = p.muted)
                Text(person.name, style = MaterialTheme.typography.headlineMedium, color = p.text)
            }
        }
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth().clip(Soft.card).background(tone.wash).padding(22.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodDot(tone, breathing = reading.mood == Mood.Emergency)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (reading.mood) {
                            Mood.Fine -> "Tudo certo"
                            Mood.Attention -> "Atenção"
                            Mood.Emergency -> "Precisa de você"
                            Mood.Quiet -> "Sem sinal"
                            Mood.NoBand -> "Sem pulseira"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = tone.ink,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(reading.headline, style = MaterialTheme.typography.displayMedium, color = p.text)
            }
        }
        if (band != null) {
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Fact("Postura", Words.posture(band.lastSample?.posture)?.replaceFirstChar(Char::uppercase) ?: "—")
                Fact("Bateria", Words.battery(band.batteryPct))
                Fact("Visto", Words.ago(band.lastSeenAt))
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text("Ver tudo", style = MaterialTheme.typography.labelLarge, color = p.sage)
            Icon(Icons.Filled.KeyboardArrowRight, null, tint = p.sage)
        }
    }
}

@Composable
fun Fact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Soft.colors.muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Soft.colors.text)
    }
}

@Composable
private fun EmptyHome(me: Me, onAdd: () -> Unit) {
    if (me.canCreatePatients) {
        Calm(
            "Ninguém por aqui ainda",
            "Cadastre a primeira pessoa e depois entregue uma pulseira a ela.",
            action = { BigButton("Cadastrar pessoa", onAdd, icon = Icons.Filled.Add) },
        )
    } else {
        Calm(
            "Ninguém por aqui ainda",
            "Peça para a enfermagem te convidar usando o e-mail ${me.email}. A pessoa aparece aqui assim que o convite for feito.",
        )
    }
}

@Composable
private fun AddPersonSheet(onDismiss: () -> Unit, onAdded: (Person) -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    SoftSheet("Nova pessoa", onDismiss, subtitle = "Quem vai usar a pulseira? Você fica como responsável pelo cadastro.") {
        SoftField(name, { name = it; error = null }, "Nome", hint = "Ex.: Maria da Silva")
        Spacer(Modifier.height(16.dp))
        error?.let { Oops(it) }
        BigButton("Cadastrar", {
            if (name.trim().length < 2) {
                error = "Diga o nome da pessoa"
                return@BigButton
            }
            busy = true
            scope.launch {
                try {
                    onAdded(app.api.addPerson(name))
                } catch (e: ApiError) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }, busy = busy, icon = Icons.Filled.Check)
    }
}
