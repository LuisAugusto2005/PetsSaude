package app.vitalwatch.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.vitalwatch.BuildConfig

@Composable
private fun AuthFrame(title: String, subtitle: String?, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
            Spacer(Modifier.height(32.dp))
            Text("VitalWatch", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) {
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(28.dp))
            content()
        }
    }
}

@Composable
private fun ErrorText(error: String?) {
    if (error == null) return
    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp))
}

@Composable
fun LoginScreen(vm: AuthViewModel, onSignup: () -> Unit, onPending: () -> Unit, onServer: () -> Unit) {
    var email by rememberSaveable { mutableStateOf(vm.pendingEmail ?: "") }
    var password by rememberSaveable { mutableStateOf("") }
    AuthFrame("Entrar", "Acompanhe quem você cuida.") {
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth(),
            label = { Text("E-mail") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(),
            label = { Text("Senha") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        )
        Spacer(Modifier.height(20.dp))
        ErrorText(vm.error)
        Button(
            onClick = { vm.login(email, password, onPending) },
            enabled = !vm.busy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (vm.busy) "Entrando…" else "Entrar") }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onSignup, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Criar conta") }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onServer, modifier = Modifier.fillMaxWidth()) {
            Text("Endereço do servidor", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SignupScreen(vm: AuthViewModel, onBack: () -> Unit, onPending: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("responsavel") }
    val mismatch = confirm.isNotEmpty() && confirm != password
    val tooShort = password.isNotEmpty() && password.length < 10

    AuthFrame("Criar conta", null) {
        Text("Você é…", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        RoleOption(
            selected = role == "responsavel",
            title = "Da família",
            body = "Acompanha um parente. A conta funciona na hora; a enfermagem vincula você ao paciente.",
            onClick = { role = "responsavel" },
        )
        Spacer(Modifier.height(8.dp))
        RoleOption(
            selected = role == "enfermagem",
            title = "Da enfermagem",
            body = "Cadastra pacientes e pulseiras. A administração precisa aprovar a conta antes do primeiro acesso.",
            onClick = { role = "enfermagem" },
        )
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nome completo") }, singleLine = true)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Celular (opcional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            isError = tooShort,
            supportingText = { Text("Pelo menos 10 caracteres") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            confirm, { confirm = it }, Modifier.fillMaxWidth(), label = { Text("Repita a senha") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            isError = mismatch,
            supportingText = { if (mismatch) Text("As senhas não conferem") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Spacer(Modifier.height(16.dp))
        ErrorText(vm.error)
        Button(
            onClick = { vm.register(name, email, phone, password, role, onPending) },
            enabled = !vm.busy && name.trim().length >= 2 && email.isNotBlank() && password.length >= 10 && password == confirm,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (vm.busy) "Criando…" else "Criar conta") }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Já tenho conta") }
    }
}

@Composable
private fun RoleOption(selected: Boolean, title: String, body: String, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = onClick)
            Column(Modifier.padding(top = 10.dp, end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PendingScreen(vm: AuthViewModel, onBackToLogin: () -> Unit) {
    AuthFrame(
        "Conta aguardando aprovação",
        "Contas da enfermagem são liberadas pela administração. Assim que aprovarem, é só entrar com o mesmo e-mail e senha.",
    ) {
        vm.pendingEmail?.let {
            Text("Conta: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
        Button(onClick = onBackToLogin, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Já fui aprovado(a), entrar") }
    }
}

@Composable
fun ServerScreen(vm: AuthViewModel, onDone: () -> Unit) {
    var server by rememberSaveable { mutableStateOf(vm.settings.serverUrl) }
    var ntfy by rememberSaveable { mutableStateOf(vm.settings.ntfyUrl) }
    AuthFrame("Endereço do servidor", "Só mude se a equipe técnica pedir.") {
        OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Servidor VitalWatch") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(ntfy, { ntfy = it }, Modifier.fillMaxWidth(), label = { Text("Servidor de notificações (ntfy)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    server = BuildConfig.DEFAULT_SERVER_URL
                    ntfy = BuildConfig.DEFAULT_NTFY_URL
                },
                modifier = Modifier.weight(1f),
            ) { Text("Restaurar padrão") }
            Button(
                onClick = { vm.saveSettings(server, ntfy, onDone) },
                enabled = server.startsWith("http") && ntfy.startsWith("http"),
                modifier = Modifier.weight(1f),
            ) { Text("Salvar") }
        }
    }
}
