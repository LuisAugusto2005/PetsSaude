package com.vitalwatch.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vitalwatch.app.data.GatewayClient
import com.vitalwatch.app.ui.PanelScreen
import com.vitalwatch.app.ui.SimulatorScreen
import com.vitalwatch.app.ui.nav.NavGraph
import com.vitalwatch.app.ui.theme.VitalWatchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.criarCanal(this)
        setContent {
            VitalWatchTheme {
                VitalWatchApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VitalWatchApp(vm: VitalWatchViewModel = viewModel()) {
    PedirPermissaoNotificacao()
    // Painel (gateway de verdade) e Simulador (modo dev) não são abas: ficam
    // atrás de "Avançado", um nível acima do uso comum.
    var mostrarPainelOuSimulador by rememberSaveable { mutableStateOf(false) }

    if (mostrarPainelOuSimulador) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { mostrarPainelOuSimulador = false }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(Modifier.padding(innerPadding).fillMaxSize()) {
                if (BuildConfig.SIMULADO) {
                    SimulatorScreen()
                } else {
                    PanelScreen(GatewayClient.normalizar(vm.settings.gatewayUrl) + "/painel")
                }
            }
        }
    } else {
        NavGraph(vm, abrirPainelOuSimulador = { mostrarPainelOuSimulador = true })
    }
}

@Composable
private fun PedirPermissaoNotificacao() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
