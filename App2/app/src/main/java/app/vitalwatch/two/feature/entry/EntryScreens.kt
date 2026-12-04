package app.vitalwatch.two.feature.entry

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vitalwatch.two.core.appVm
import app.vitalwatch.two.core.design.BigButton
import app.vitalwatch.two.core.design.Calm
import app.vitalwatch.two.core.design.GentleButton
import app.vitalwatch.two.core.design.Oops
import app.vitalwatch.two.core.design.RoundIcon
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.SoftField
import app.vitalwatch.two.core.design.TextAction
import app.vitalwatch.two.core.design.Tone
import app.vitalwatch.two.core.design.softShadow
import app.vitalwatch.two.feature.account.ServerSheet

/** Tudo que acontece antes de ter sessao. */
@Composable
fun EntryFlow() {
    val vm = appVm { EntryViewModel(it.api, it.vault) }
    val s by vm.state.collectAsState()
    var serverSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = s.page != Page.Welcome) { vm.back() }

    Box(Modifier.fillMaxSize().background(Soft.colors.canvas)) {
        AnimatedContent(
            targetState = s.page,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(tween(250)) { if (forward) it / 5 else -it / 5 } + fadeIn(tween(250)))
                    .togetherWith(slideOutHorizontally(tween(200)) { if (forward) -it / 5 else it / 5 } + fadeOut(tween(150)))
            },
            label = "entry",
        ) { page ->
            when (page) {
                Page.Welcome -> Welcome(onSignIn = { vm.go(Page.SignIn) }, onSignUp = { vm.go(Page.Who) }, onSecret = { serverSheet = true })
                Page.SignIn -> SignIn(s, vm)
                Page.Who -> Who(vm)
                Page.Details -> Details(s, vm)
                Page.Waiting -> Waiting(s, vm)
            }
        }
    }

    if (serverSheet) {
        ServerSheet(current = vm.serverUrl, onSave = { vm.saveServer(it); serverSheet = false }, onDismiss = { serverSheet = false })
    }
}

@Composable
private fun Welcome(onSignIn: () -> Unit, onSignUp: () -> Unit, onSecret: () -> Unit) {
    val p = Soft.colors
    var taps by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        // Formas organicas em salvia e areia: o "abraco" da marca.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val sand = Path().apply {
                    moveTo(0f, h * 0.15f)
                    cubicTo(w * 0.35f, h * 0.02f, w * 0.7f, h * 0.30f, w, h * 0.12f)
                    lineTo(w, h * 0.78f)
                    cubicTo(w * 0.72f, h * 0.95f, w * 0.3f, h * 0.62f, 0f, h * 0.86f)
                    close()
                }
                drawPath(sand, p.sand.copy(alpha = if (p.dark) 0.7f else 0.75f))
                drawCircle(p.sageWash, radius = w * 0.34f, center = Offset(w * 0.30f, h * 0.48f))
                drawCircle(p.sage.copy(alpha = 0.22f), radius = w * 0.22f, center = Offset(w * 0.70f, h * 0.38f))
                drawCircle(p.sage.copy(alpha = 0.12f), radius = w * 0.12f, center = Offset(w * 0.78f, h * 0.70f))
            }
            Box(
                Modifier.align(Alignment.Center).size(108.dp).softShadow(CircleShape, 14.dp, p.shadow).clip(CircleShape)
                    .background(p.surface)
                    .clickable(remember { MutableInteractionSource() }, null) {
                        taps++
                        if (taps >= 5) {
                            taps = 0
                            onSecret()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Favorite, "VitalWatch", tint = p.sage, modifier = Modifier.size(52.dp))
            }
        }
        Column(Modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 28.dp).padding(bottom = 24.dp)) {
            Text("VitalWatch", style = MaterialTheme.typography.labelLarge, color = p.sage)
            Spacer(Modifier.height(6.dp))
            Text("Cuidar de quem você ama, de perto, mesmo de longe.", style = MaterialTheme.typography.headlineLarge, color = p.text)
            Spacer(Modifier.height(10.dp))
            Text(
                "Saiba na hora se houver uma queda ou um pedido de ajuda — e veja que está tudo bem no resto do tempo.",
                style = MaterialTheme.typography.bodyLarge,
                color = p.muted,
            )
            Spacer(Modifier.height(28.dp))
            BigButton("Entrar", onSignIn)
            Spacer(Modifier.height(12.dp))
            GentleButton("Criar uma conta", onSignUp, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FormPage(title: String, subtitle: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val p = Soft.colors
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        RoundIcon(Icons.Filled.ArrowBack, "Voltar", onBack)
        Spacer(Modifier.height(28.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = p.text)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = p.muted)
        Spacer(Modifier.height(28.dp))
        content()
    }
}

@Composable
private fun WakingNote(s: EntryState) {
    AnimatedVisibility(s.slow) {
        Text(
            "Acordando o servidor… isso pode levar até 1 minuto na primeira vez.",
            style = MaterialTheme.typography.bodyMedium,
            color = Soft.colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        )
    }
}

@Composable
private fun SignIn(s: EntryState, vm: EntryViewModel) {
    FormPage("Que bom te ver", "Entre com o e-mail e a senha da sua conta.", onBack = { vm.back() }) {
        SoftField(s.email, vm::email, "E-mail", keyboard = KeyboardType.Email, hint = "voce@exemplo.com")
        Spacer(Modifier.height(16.dp))
        SoftField(s.password, vm::password, "Senha", secret = true)
        Spacer(Modifier.height(20.dp))
        s.error?.let { Oops(it) }
        Spacer(Modifier.height(8.dp))
        BigButton("Entrar", vm::signIn, busy = s.busy)
        WakingNote(s)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction("Ainda não tenho conta", { vm.go(Page.Who) })
        }
    }
}

@Composable
private fun Who(vm: EntryViewModel) {
    val p = Soft.colors
    FormPage("Quem é você?", "Isso define o que você vai poder fazer no app.", onBack = { vm.back() }) {
        RoleCard(
            title = "Sou da família",
            body = "Acompanho alguém querido. Entro na hora e vejo quem me convidarem para acompanhar.",
            icon = { Icon(Icons.Filled.Favorite, null, tint = p.sage, modifier = Modifier.size(28.dp)) },
            tone = p.fine,
            onClick = { vm.role("responsavel") },
        )
        Spacer(Modifier.height(14.dp))
        RoleCard(
            title = "Sou da enfermagem",
            body = "Cuido de pacientes e das pulseiras. A administração aprova a conta antes do primeiro acesso.",
            icon = { Icon(Icons.Filled.Person, null, tint = p.attention.ink, modifier = Modifier.size(28.dp)) },
            tone = p.attention,
            onClick = { vm.role("enfermagem") },
        )
    }
}

@Composable
private fun RoleCard(title: String, body: String, icon: @Composable () -> Unit, tone: Tone, onClick: () -> Unit) {
    val p = Soft.colors
    Row(
        Modifier.fillMaxWidth().softShadow(color = p.shadow).clip(Soft.card).background(p.surface).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(tone.wash), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = p.text)
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
    }
}

@Composable
private fun Details(s: EntryState, vm: EntryViewModel) {
    val nurse = s.role == "enfermagem"
    FormPage(
        if (nurse) "Seus dados profissionais" else "Seus dados",
        if (nurse) "Depois de criar, sua conta fica aguardando a aprovação." else "Em seguida você já entra no app.",
        onBack = { vm.back() },
    ) {
        SoftField(s.name, vm::name, "Nome", hint = "Como quer ser chamado")
        Spacer(Modifier.height(16.dp))
        SoftField(s.email, vm::email, "E-mail", keyboard = KeyboardType.Email)
        Spacer(Modifier.height(16.dp))
        SoftField(s.password, vm::password, "Senha", secret = true, hint = "Pelo menos 10 caracteres")
        Spacer(Modifier.height(16.dp))
        SoftField(s.phone, vm::phone, "Telefone (opcional)", keyboard = KeyboardType.Phone, hint = "(11) 91234-5678")
        Spacer(Modifier.height(20.dp))
        s.error?.let { Oops(it) }
        Spacer(Modifier.height(8.dp))
        BigButton("Criar conta", vm::signUp, busy = s.busy, icon = Icons.Filled.Check)
        WakingNote(s)
    }
}

@Composable
private fun Waiting(s: EntryState, vm: EntryViewModel) {
    val p = Soft.colors
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.62f), contentAlignment = Alignment.Center) {
            Calm(
                "Sua conta está a caminho",
                "A administração precisa aprovar contas de enfermagem. Assim que aprovarem, é só entrar.",
                tone = p.attention,
            )
        }
        s.waitingNote?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        s.error?.let { Oops(it) }
        if (s.password.isNotEmpty()) {
            BigButton("Verificar de novo", vm::checkAgain, busy = s.busy)
            Spacer(Modifier.height(10.dp))
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction("Voltar ao início", { vm.go(Page.Welcome) }, color = p.muted)
        }
    }
}
