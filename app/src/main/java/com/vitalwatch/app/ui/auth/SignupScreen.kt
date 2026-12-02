package com.vitalwatch.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
fun SignupScreen(vm: VitalWatchViewModel, abrirLogin: () -> Unit) {
    var nome by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var senha by rememberSaveable { mutableStateOf("") }
    var papel by rememberSaveable { mutableStateOf("responsavel") }
    val sessao = vm.sessao
    val cadastrando = sessao is Sessao.Cadastrando

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Criar conta", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = nome,
            onValueChange = { nome = it },
            label = { Text("Nome completo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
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

        Text("Qual é o seu papel?", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = papel == "responsavel",
                onClick = { papel = "responsavel" },
                label = { Text("Cuidador/família") },
            )
            FilterChip(
                selected = papel == "enfermagem",
                onClick = { papel = "enfermagem" },
                label = { Text("Enfermagem") },
            )
        }
        Text(
            if (papel == "enfermagem") {
                "Contas de enfermagem precisam de aprovação de um administrador antes do primeiro acesso."
            } else {
                "Você acompanha os pacientes que convidarem você como cuidador."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )

        Button(
            onClick = { vm.cadastrar(nome, email, senha, papel) },
            enabled = !cadastrando && nome.isNotBlank() && email.isNotBlank() && senha.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (cadastrando) "Cadastrando…" else "Criar conta") }

        if (cadastrando) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (sessao is Sessao.Erro) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(sessao.mensagem, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }

        TextButton(onClick = abrirLogin, modifier = Modifier.fillMaxWidth()) {
            Text("Já tenho conta. Entrar")
        }
    }
}
