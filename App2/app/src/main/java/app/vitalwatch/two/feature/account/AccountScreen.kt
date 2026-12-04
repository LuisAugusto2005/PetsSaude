package app.vitalwatch.two.feature.account

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import app.vitalwatch.two.BuildConfig
import app.vitalwatch.two.core.app
import app.vitalwatch.two.core.design.BigButton
import app.vitalwatch.two.core.design.ConfirmSheet
import app.vitalwatch.two.core.design.Initial
import app.vitalwatch.two.core.design.LocalFlash
import app.vitalwatch.two.core.design.Oops
import app.vitalwatch.two.core.design.ScreenTitle
import app.vitalwatch.two.core.design.SectionLabel
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.SoftCard
import app.vitalwatch.two.core.design.SoftField
import app.vitalwatch.two.core.design.SoftSheet
import app.vitalwatch.two.core.design.TextAction
import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.domain.Me
import app.vitalwatch.two.domain.Words
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AccountScreen(me: Me, bottomGap: PaddingValues) {
    val app = app()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val flash = LocalFlash.current
    val vault by app.vault.state.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var askedAt by remember { mutableIntStateOf(0) }
    val notifyOn = remember(askedAt) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { askedAt++ }

    LaunchedEffect(Unit) { runCatching { app.api.me() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = bottomGap.calculateBottomPadding() + 24.dp),
    ) {
        ScreenTitle("Conta")
        Spacer(Modifier.height(8.dp))
        SoftCard(padding = PaddingValues(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Initial(me.name.firstOrNull()?.uppercase() ?: "?", Soft.colors.fine, size = 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(me.name, style = MaterialTheme.typography.titleLarge, color = Soft.colors.text)
                    Text(me.email, style = MaterialTheme.typography.bodyMedium, color = Soft.colors.muted)
                    Text(me.roles.joinToString(" · ") { Words.role(it) }, style = MaterialTheme.typography.labelMedium, color = Soft.colors.sage)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().clip(Soft.button).background(Soft.colors.raised).clickable { editing = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Edit, null, tint = Soft.colors.sage, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Editar nome e telefone", style = MaterialTheme.typography.labelLarge, color = Soft.colors.text)
            }
        }

        SectionLabel("Avisos no celular")
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(if (notifyOn && vault.watchTopics.isNotEmpty()) Soft.colors.fine.ink else Soft.colors.quiet.ink)
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        !notifyOn -> "Avisos desligados"
                        vault.watchTopics.isEmpty() -> "Nenhum aviso para ouvir"
                        else -> "Ouvindo ${vault.watchTopics.size} ${if (vault.watchTopics.size == 1) "canal" else "canais"} de alerta"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Soft.colors.text,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    !notifyOn -> "Ligue os avisos para o celular tocar quando houver uma queda ou pedido de ajuda."
                    vault.watchTopics.isEmpty() -> "Quando alguém que você acompanha tiver um canal de alerta configurado, o celular passa a avisar."
                    else -> "Uma queda ou pedido de ajuda faz o celular tocar, mesmo com o app fechado."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Soft.colors.muted,
            )
            if (!notifyOn) {
                Spacer(Modifier.height(14.dp))
                BigButton("Ligar avisos", {
                    if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }, icon = Icons.Filled.Notifications)
            }
        }

        SectionLabel("Seus dados")
        Column(Modifier.clip(Soft.card).background(Soft.colors.surface)) {
            Line(Icons.Filled.Share, if (exporting) "Preparando…" else "Exportar meus dados", "Um arquivo com tudo que o VitalWatch guarda sobre você") {
                if (exporting) return@Line
                exporting = true
                scope.launch {
                    try {
                        val text = app.api.exportMine()
                        val file = withContext(Dispatchers.IO) {
                            File(ctx.cacheDir, "exports").apply { mkdirs() }.resolve("meus-dados-vitalwatch.json").apply { writeText(text) }
                        }
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Salvar ou enviar"))
                    } catch (e: ApiError) {
                        flash(e.message)
                    } finally {
                        exporting = false
                    }
                }
            }
            Line(Icons.Filled.Settings, "Endereço do servidor", vault.serverUrl.removePrefix("https://")) { server = true }
        }

        SectionLabel("Sessão")
        Column(Modifier.clip(Soft.card).background(Soft.colors.surface)) {
            Line(Icons.Filled.ExitToApp, "Sair", "Você pode entrar de novo quando quiser", tint = Soft.colors.emergency.ink) { leaving = true }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "VitalWatch 2 · versão ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = Soft.colors.muted,
            modifier = Modifier.fillMaxWidth().padding(4.dp),
        )
    }

    if (editing) ProfileSheet(me) { editing = false }
    if (server) ServerSheet(vault.serverUrl, onSave = { url -> scope.launch { app.vault.saveServerUrl(url) }; server = false }, onDismiss = { server = false })
    if (leaving) {
        var busy by remember { mutableStateOf(false) }
        ConfirmSheet(
            "Sair da conta?",
            "O celular deixa de receber avisos até você entrar de novo.",
            "Sair",
            onConfirm = {
                busy = true
                scope.launch {
                    app.api.signOut()
                    app.board.clear()
                }
            },
            onDismiss = { leaving = false },
            danger = true,
            busy = busy,
        )
    }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(12.dp).clip(CircleShape).background(color))

@Composable
private fun Line(icon: ImageVector, title: String, body: String, tint: Color = Soft.colors.sage, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Soft.colors.text)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Soft.colors.muted, maxLines = 2)
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Soft.colors.muted)
    }
}

@Composable
private fun ProfileSheet(me: Me, onDismiss: () -> Unit) {
    val app = app()
    val scope = rememberCoroutineScope()
    val flash = LocalFlash.current
    var name by remember { mutableStateOf(me.name) }
    var phone by remember { mutableStateOf(me.phone.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    SoftSheet("Seus dados", onDismiss) {
        SoftField(name, { name = it; error = null }, "Nome")
        Spacer(Modifier.height(16.dp))
        SoftField(phone, { phone = it; error = null }, "Telefone (opcional)", keyboard = KeyboardType.Phone)
        Spacer(Modifier.height(16.dp))
        error?.let { Oops(it) }
        BigButton("Salvar", {
            busy = true
            scope.launch {
                try {
                    app.api.updateMe(name, phone)
                    flash("Dados atualizados")
                    onDismiss()
                } catch (e: ApiError) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }, busy = busy, icon = Icons.Filled.Check)
    }
}

/** Troca do endereco do servidor; escondida para quem usa no dia a dia. */
@Composable
fun ServerSheet(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf(current) }
    SoftSheet("Endereço do servidor", onDismiss, subtitle = "Só mude se a equipe técnica pedir.") {
        SoftField(url, { url = it }, "Endereço", keyboard = KeyboardType.Uri)
        Spacer(Modifier.height(10.dp))
        TextAction("Voltar ao padrão", { url = BuildConfig.DEFAULT_SERVER_URL })
        Spacer(Modifier.height(12.dp))
        BigButton("Salvar", { onSave(url) }, icon = Icons.Filled.Check)
    }
}
