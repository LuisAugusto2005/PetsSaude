package com.vitalwatch.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.Sessao

@Composable
fun LoginScreen(vm: VitalWatchViewModel, abrirSignup: () -> Unit, abrirConfigServidor: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var senha by rememberSaveable { mutableStateOf("") }
    val sessao = vm.sessao
    val entrando = sessao is Sessao.Entrando

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("VitalWatch", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Entre com a conta vinculada aos pacientes que você acompanha.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("E-mail") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = senha,
            onValueChange = { senha = it },
            label = { Text("Senha") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { vm.entrar(email, senha) },
            enabled = !entrando && email.isNotBlank() && senha.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (entrando) "Entrando…" else "Entrar") }

        if (entrando) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (sessao is Sessao.Erro) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(sessao.mensagem, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }

        TextButton(onClick = abrirSignup, modifier = Modifier.fillMaxWidth()) {
            Text("Ainda não tem conta? Criar conta")
        }
        TextButton(onClick = abrirConfigServidor, modifier = Modifier.fillMaxWidth()) {
            Text("Configurar endereço do servidor")
        }
    }
}
