package app.vitalwatch.two.feature.patient

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.unit.dp
import app.vitalwatch.two.core.appVm
import app.vitalwatch.two.core.design.BackRow
import app.vitalwatch.two.core.design.BatteryGlyph
import app.vitalwatch.two.core.design.BigButton
import app.vitalwatch.two.core.design.Busy
import app.vitalwatch.two.core.design.Calm
import app.vitalwatch.two.core.design.Chip
import app.vitalwatch.two.core.design.ConfirmSheet
import app.vitalwatch.two.core.design.GentleButton
import app.vitalwatch.two.core.design.Initial
import app.vitalwatch.two.core.design.LocalFlash
import app.vitalwatch.two.core.design.MoodDot
import app.vitalwatch.two.core.design.Oops
import app.vitalwatch.two.core.design.PillSegments
import app.vitalwatch.two.core.design.RoundIcon
import app.vitalwatch.two.core.design.SectionLabel
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.SoftCard
import app.vitalwatch.two.core.design.SoftField
import app.vitalwatch.two.core.design.SoftSheet
import app.vitalwatch.two.core.design.TextAction
import app.vitalwatch.two.domain.AlarmOf
import app.vitalwatch.two.domain.Band
import app.vitalwatch.two.domain.Bond
import app.vitalwatch.two.domain.Grants
import app.vitalwatch.two.domain.Mood
import app.vitalwatch.two.domain.Words
import app.vitalwatch.two.feature.alerts.AlarmCard

private val SEGMENTS = listOf("Agora", "Histórico", "Pessoas", "Pulseira")

@Composable
fun PatientScreen(id: String, onBack: () -> Unit) {
    val vm = appVm(key = "patient-$id") { PatientViewModel(id, it.api, it.board) }
    val s by vm.state.collectAsState()
    val flash = LocalFlash.current
    var seg by rememberSaveable { mutableStateOf(0) }
    var topicSheet by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.keepFresh() } }
    LaunchedEffect(seg) {
        if (seg == 1 && s.moments == null) vm.loadMoments()
        if (seg == 2 && s.bonds == null) vm.loadBonds()
    }

    val p = Soft.colors
    val person = s.person
    if (s.gone) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
            BackRow(onBack = onBack)
            Calm("Não encontrado", "Você não acompanha mais esta pessoa, ou o cadastro foi encerrado.", tone = p.quiet)
        }
        return
    }

    val reading = Words.read(s.live)
    val tone = p.mood(reading.mood)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 32.dp),
    ) {
        BackRow(onBack = onBack) {
            if (person?.canManagePeople == true) RoundIcon(Icons.Filled.Notifications, "Canal de alerta", { topicSheet = true })
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Initial(person?.initial ?: "·", tone, size = 76.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(person?.name ?: "Carregando…", style = MaterialTheme.typography.headlineMedium, color = p.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodDot(tone, breathing = reading.mood == Mood.Emergency, size = 8.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(reading.headline, style = MaterialTheme.typography.bodyLarge, color = if (reading.mood == Mood.Fine) p.muted else tone.ink)
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        PillSegments(SEGMENTS, seg, { seg = it })
        Spacer(Modifier.height(16.dp))
        s.error?.let { Oops(it) }

        AnimatedContent(seg, transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(120))) }, label = "seg") { which ->
            Column {
                when (which) {
                    0 -> Now(s, vm, flash)
                    1 -> History(s, vm)
                    2 -> People(s, vm, flash)
                    else -> Bracelet(s, vm, flash)
                }
            }
        }
    }

    if (topicSheet && person != null) {
        TopicSheet(person.ntfyTopic, busy = s.busy, onSave = { vm.setTopic(it, flash); topicSheet = false }, onDismiss = { topicSheet = false })
    }
}

// ---------------- Agora ----------------

@Composable
private fun Now(s: PatientState, vm: PatientViewModel, flash: (String) -> Unit) {
    val p = Soft.colors
    val person = s.person ?: return Busy()
    val live = s.live ?: return Busy()
    live.activeAlerts.forEach { a ->
        AlarmCard(
            AlarmOf(a, person),
            prominent = true,
            onOpen = {},
            onAttend = if (person.grants.acknowledgeAlerts) ({ vm.attend(a, flash) }) else null,
        )
        Spacer(Modifier.height(12.dp))
    }
    val band = live.device
    if (band == null) {
        Calm("Sem pulseira", "Entregue uma pulseira para acompanhar postura, movimento e quedas.", tone = p.quiet)
        return
    }
    val sample = band.lastSample
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile("Postura", Words.posture(sample?.posture)?.replaceFirstChar(Char::uppercase) ?: "—", Modifier.weight(1f).fillMaxHeight())
        Tile("Movimento", Words.movement(sample?.movement)?.replaceFirstChar(Char::uppercase) ?: "—", Modifier.weight(1f).fillMaxHeight())
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile("Último contato", Words.ago(band.lastSeenAt).replaceFirstChar(Char::uppercase), Modifier.weight(1f).fillMaxHeight(), quiet = !band.online)
        Tile("Bateria", Words.battery(band.batteryPct), Modifier.weight(1f).fillMaxHeight(), low = (band.batteryPct ?: 100.0) < 20)
    }
    if (live.activeAlerts.isEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text(
            if (band.online) "Nenhum alerta agora. Os dados chegam da pulseira a cada poucos segundos."
            else "A pulseira está sem contato. Confira se está ligada e perto do gateway.",
            style = MaterialTheme.typography.bodyMedium,
            color = p.muted,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, quiet: Boolean = false, low: Boolean = false) {
    val p = Soft.colors
    val tone = when {
        low -> p.attention
        quiet -> p.quiet
        else -> null
    }
    Column(modifier.clip(Soft.card).background(tone?.wash ?: p.surface).padding(18.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = p.muted)
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = tone?.ink ?: p.text)
    }
}

// ---------------- Historico ----------------

@Composable
private fun History(s: PatientState, vm: PatientViewModel) {
    val p = Soft.colors
    s.momentsError?.let { return Oops(it) { vm.loadMoments() } }
    val list = s.moments ?: return Busy()
    if (list.isEmpty()) return Calm("Nada ainda", "Os alertas e as mudanças do cadastro aparecem aqui.")
    list.groupBy { Words.day(it.at) }.forEach { (day, group) ->
        SectionLabel(day)
        group.forEachIndexed { i, m ->
            val (title, sub, color) = when (m) {
                is Moment.OfAlarm -> Triple(
                    Words.alarm(m.alarm.alertKey),
                    when (m.alarm.status) {
                        "active" -> "Ainda ativo"
                        "acknowledged" -> listOfNotNull("Atendido", Words.via(m.alarm.acknowledgedVia)).joinToString(" ")
                        else -> "Passou sozinho"
                    },
                    if (m.alarm.isCritical) p.emergency.ink else p.attention.ink,
                )
                is Moment.OfHappening -> Triple(Words.happening(m.h), m.h.by?.let { "por ${it.name}" } ?: "", p.sage)
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                // Trilho vertical com o ponto colorido.
                Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(if (i == group.lastIndex) p.canvas else p.faint))
                    Box(Modifier.padding(top = 6.dp).size(14.dp).clip(CircleShape).background(p.canvas).padding(2.dp).clip(CircleShape).background(color))
                }
                Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 18.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = p.text)
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
                Text(Words.clock(m.at), style = MaterialTheme.typography.labelMedium, color = p.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

// ---------------- Pessoas ----------------

@Composable
private fun People(s: PatientState, vm: PatientViewModel, flash: (String) -> Unit) {
    val p = Soft.colors
    val person = s.person ?: return Busy()
    var inviting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bond?>(null) }
    var removing by remember { mutableStateOf<Bond?>(null) }
    val manage = person.canManagePeople

    s.bondsError?.let { return Oops(it) { vm.loadBonds() } }
    val bonds = s.bonds ?: return Busy()

    Column(Modifier.clip(Soft.card).background(p.surface)) {
        bonds.forEachIndexed { i, b ->
            Row(
                Modifier.fillMaxWidth().then(if (manage && !b.isOwner) Modifier.clickable { editing = b } else Modifier).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Initial(b.caregiver.name.firstOrNull()?.uppercase() ?: "?", if (b.relation == "enfermagem") p.attention else p.fine, size = 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.caregiver.name, style = MaterialTheme.typography.titleSmall, color = p.text)
                    Text(
                        listOfNotNull(Words.relation(b.relation), if (b.isOwner) "responsável pelo cadastro" else null).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.muted,
                    )
                    b.caregiver.phone?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = p.muted) }
                }
                if (manage && !b.isOwner) TextAction("Ajustar", { editing = b })
            }
            if (i != bonds.lastIndex) Box(Modifier.padding(start = 78.dp).fillMaxWidth().height(1.dp).background(p.canvas))
        }
    }
    if (manage) {
        Spacer(Modifier.height(14.dp))
        GentleButton("Convidar alguém", { inviting = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
    } else {
        Spacer(Modifier.height(12.dp))
        Text("Só quem é responsável pelo cadastro pode convidar ou remover pessoas.", style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(horizontal = 6.dp))
    }

    if (inviting) InviteSheet(s.busy, onInvite = { email, rel -> vm.invite(email, rel, flash) { inviting = false } }, onDismiss = { inviting = false })
    editing?.let { b ->
        GrantsSheet(b, s.busy, onSave = { g -> vm.setGrants(b, g, flash); editing = null }, onRemove = { editing = null; removing = b }, onDismiss = { editing = null })
    }
    removing?.let { b ->
        ConfirmSheet(
            "Remover ${b.caregiver.name}?",
            "${b.caregiver.name} deixa de ver ${person.name} e de receber os alertas.",
            "Remover",
            onConfirm = { vm.revoke(b, flash); removing = null },
            onDismiss = { removing = null },
            danger = true,
        )
    }
}

@Composable
private fun InviteSheet(busy: Boolean, onInvite: (String, String) -> Unit, onDismiss: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf(0) }
    SoftSheet("Convidar alguém", onDismiss, subtitle = "A pessoa precisa já ter uma conta no VitalWatch com este e-mail.") {
        SoftField(email, { email = it }, "E-mail", keyboard = KeyboardType.Email, hint = "nome@exemplo.com")
        Spacer(Modifier.height(16.dp))
        Text("Como ela participa", style = MaterialTheme.typography.labelMedium, color = Soft.colors.muted, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        PillSegments(listOf("Família", "Enfermagem"), relation, { relation = it })
        Spacer(Modifier.height(20.dp))
        BigButton("Convidar", { onInvite(email, if (relation == 0) "responsavel" else "enfermagem") }, busy = busy, enabled = email.contains('@'))
    }
}

@Composable
private fun GrantsSheet(b: Bond, busy: Boolean, onSave: (Grants) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var g by remember { mutableStateOf(b.permissions) }
    SoftSheet(b.caregiver.name, onDismiss, subtitle = "O que ${b.caregiver.name.substringBefore(' ')} pode fazer.") {
        Column(Modifier.clip(Soft.card).background(Soft.colors.surface)) {
            Toggle("Ver o histórico", g.viewHistory) { g = g.copy(viewHistory = it) }
            Toggle("Receber alertas no celular", g.receiveAlerts) { g = g.copy(receiveAlerts = it) }
            Toggle("Marcar alertas como atendidos", g.acknowledgeAlerts) { g = g.copy(acknowledgeAlerts = it) }
            Toggle("Cuidar da pulseira", g.manageDevice) { g = g.copy(manageDevice = it) }
        }
        Spacer(Modifier.height(20.dp))
        BigButton("Salvar", { onSave(g) }, busy = busy, icon = Icons.Filled.Check, enabled = g != b.permissions)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction("Remover do acompanhamento", onRemove, color = Soft.colors.emergency.ink)
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = Soft.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = p.text, modifier = Modifier.weight(1f))
        Switch(
            on, onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = p.sage, checkedThumbColor = p.surface, uncheckedTrackColor = p.faint, uncheckedBorderColor = p.faint, uncheckedThumbColor = p.muted),
        )
    }
}

// ---------------- Pulseira ----------------

@Composable
private fun Bracelet(s: PatientState, vm: PatientViewModel, flash: (String) -> Unit) {
    val p = Soft.colors
    val person = s.person ?: return Busy()
    val live = s.live ?: return Busy()
    val band = live.device
    val can = person.grants.manageDevice
    var choosing by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf<Band?>(null) }

    if (band == null) {
        Calm("Sem pulseira", if (can) "Escolha uma pulseira livre para entregar a ${person.name}." else "Quem cuida das pulseiras pode entregar uma.", tone = p.quiet,
            action = if (can) ({ BigButton("Entregar pulseira", { vm.loadFree(); choosing = true }, icon = Icons.Filled.Add) }) else null)
    } else {
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(if (band.online) p.sageWash else p.faint), contentAlignment = Alignment.Center) {
                    Text("${band.bandNumber}", style = MaterialTheme.typography.headlineMedium, color = if (band.online) p.sage else p.muted)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pulseira ${band.bandNumber}", style = MaterialTheme.typography.titleLarge, color = p.text)
                    Text(if (band.online) "Conectada" else "Sem contato ${Words.ago(band.lastSeenAt)}", style = MaterialTheme.typography.bodyMedium, color = if (band.online) p.sage else p.muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(Words.battery(band.batteryPct), tone = if ((band.batteryPct ?: 100.0) < 20) p.attention else null) {
                    BatteryGlyph(band.batteryPct, if ((band.batteryPct ?: 100.0) < 20) p.attention.ink else p.text)
                }
                band.firmware?.let { Chip("firmware $it") }
                band.assignedAt?.let { Chip("desde ${Words.day(it).lowercase()}") }
            }
        }
        if (can) {
            Spacer(Modifier.height(14.dp))
            BigButton("Fazer a pulseira apitar", { vm.beep(band.id, flash) }, icon = Icons.Filled.PlayArrow, busy = s.busy)
            Spacer(Modifier.height(4.dp))
            Text("Ajuda a achar a pulseira por perto. Ela apita no próximo contato com o servidor.", style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.padding(horizontal = 6.dp))
            Spacer(Modifier.height(14.dp))
            GentleButton("Devolver pulseira", { returning = band }, Modifier.fillMaxWidth(), tone = p.quiet, icon = Icons.Filled.Close)
        }
    }

    if (choosing) {
        SoftSheet("Pulseiras livres", { choosing = false }, subtitle = "Toque na pulseira que vai ficar com ${person.name}.") {
            val free = s.free
            when {
                free == null -> Busy()
                free.isEmpty() -> {
                    Calm("Nenhuma livre", "Todas as pulseiras estão em uso. Devolva uma ou peça para a administração cadastrar outra.", tone = p.quiet)
                    GentleButton("Procurar de novo", { vm.loadFree() }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
                }
                else -> Column(Modifier.clip(Soft.card).background(p.surface)) {
                    free.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.lend(b.id, flash); choosing = false }.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(46.dp).clip(CircleShape).background(p.sageWash), contentAlignment = Alignment.Center) {
                                Text("${b.bandNumber}", style = MaterialTheme.typography.titleMedium, color = p.sage)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Pulseira ${b.bandNumber}", style = MaterialTheme.typography.titleSmall, color = p.text)
                                Text(b.lastSeenAt?.let { "vista ${Words.ago(it)}" } ?: "nunca conectou", style = MaterialTheme.typography.bodyMedium, color = p.muted)
                            }
                            Text("Entregar", style = MaterialTheme.typography.labelLarge, color = p.sage)
                        }
                    }
                }
            }
        }
    }
    returning?.let { b ->
        ConfirmSheet(
            "Devolver a pulseira ${b.bandNumber}?",
            "${person.name} deixa de ser acompanhada por ela até receber outra.",
            "Devolver",
            onConfirm = { vm.giveBack(b.id, flash); returning = null },
            onDismiss = { returning = null },
            danger = true,
        )
    }
}

// ---------------- Canal ntfy ----------------

@Composable
private fun TopicSheet(current: String?, busy: Boolean, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var topic by remember { mutableStateOf(current.orEmpty()) }
    SoftSheet(
        "Canal de alerta",
        onDismiss,
        subtitle = "O nome do tópico ntfy em que o gateway desta pessoa publica os alertas. Quem tem permissão de receber alertas passa a ouvir esse canal.",
    ) {
        SoftField(topic, { topic = it }, "Tópico", hint = "ex.: casa-maria-7f3k")
        Spacer(Modifier.height(20.dp))
        BigButton("Salvar", { onSave(topic.trim().ifEmpty { null }) }, busy = busy, icon = Icons.Filled.Check)
        if (!current.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextAction("Apagar canal", { onSave(null) }, color = Soft.colors.emergency.ink)
            }
        }
    }
}
