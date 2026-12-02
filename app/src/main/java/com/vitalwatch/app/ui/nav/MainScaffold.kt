package com.vitalwatch.app.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.ui.AlertsScreen
import com.vitalwatch.app.ui.StatusScreen
import com.vitalwatch.app.ui.history.HistoryScreen
import com.vitalwatch.app.ui.patients.CareLinksScreen
import com.vitalwatch.app.ui.patients.DeviceDetailScreen
import com.vitalwatch.app.ui.patients.PatientDetailScreen
import com.vitalwatch.app.ui.patients.PatientsScreen
import com.vitalwatch.app.ui.profile.AdvancedScreen
import com.vitalwatch.app.ui.profile.ProfileScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.NavType

private data class AbaPrincipal(val rota: String, val titulo: String, val icone: ImageVector)

private val abasPrincipais = listOf(
    AbaPrincipal(Routes.MAIN_STATUS, "Status", Icons.Default.Favorite),
    AbaPrincipal(Routes.MAIN_ALERTS, "Alertas", Icons.Default.Notifications),
    AbaPrincipal(Routes.MAIN_PATIENTS, "Pacientes", Icons.Default.Person),
    AbaPrincipal(Routes.MAIN_HISTORY, "Histórico", Icons.AutoMirrored.Filled.List),
    AbaPrincipal(Routes.MAIN_PROFILE, "Perfil", Icons.Default.Settings),
)

/** O app pós-login: bottom nav de 5 abas + NavHost interno com as telas secundárias. */
@Composable
fun MainScaffold(vm: VitalWatchViewModel, abrirPainelOuSimulador: () -> Unit) {
    val navController = rememberNavController()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            val backStackEntry by navController.currentBackStackEntryAsState()
            val destinoAtual = backStackEntry?.destination
            NavigationBar {
                abasPrincipais.forEach { aba ->
                    val selecionada = destinoAtual?.hierarchy?.any { it.route == aba.rota } == true
                    NavigationBarItem(
                        selected = selecionada,
                        onClick = {
                            navController.navigate(aba.rota) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            val marca = when {
                                aba.rota == Routes.MAIN_ALERTS && vm.naoLidos > 0 -> "${vm.naoLidos}"
                                aba.rota == Routes.MAIN_STATUS && vm.telemetria?.alertas?.any { it.ativo && it.critico } == true -> "!"
                                else -> null
                            }
                            if (marca != null) {
                                BadgedBox(badge = { Badge { Text(marca) } }) {
                                    Icon(aba.icone, contentDescription = aba.titulo)
                                }
                            } else {
                                Icon(aba.icone, contentDescription = aba.titulo)
                            }
                        },
                        label = { Text(aba.titulo) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding).fillMaxSize()) {
            NavHost(navController = navController, startDestination = Routes.MAIN_STATUS) {
                composable(Routes.MAIN_STATUS) {
                    StatusScreen(vm, abrirConfig = { navController.navigate(Routes.PROFILE_ADVANCED) })
                }
                composable(Routes.MAIN_ALERTS) { AlertsScreen(vm) }
                composable(Routes.MAIN_PATIENTS) {
                    PatientsScreen(vm, abrirPaciente = { id -> navController.navigate(Routes.patientDetail(id)) })
                }
                composable(Routes.MAIN_HISTORY) { HistoryScreen(vm) }
                composable(Routes.MAIN_PROFILE) {
                    ProfileScreen(vm, abrirAvancado = { navController.navigate(Routes.PROFILE_ADVANCED) })
                }
                composable(
                    Routes.PATIENT_DETAIL,
                    arguments = listOf(navArgument("patientId") { type = NavType.StringType }),
                ) { entry ->
                    val id = entry.arguments?.getString("patientId").orEmpty()
                    PatientDetailScreen(
                        vm,
                        patientId = id,
                        abrirCareLinks = { navController.navigate(Routes.patientCareLinks(id)) },
                        abrirDispositivo = { navController.navigate(Routes.patientDevice(id)) },
                    )
                }
                composable(
                    Routes.PATIENT_CARELINKS,
                    arguments = listOf(navArgument("patientId") { type = NavType.StringType }),
                ) { entry ->
                    CareLinksScreen(vm, patientId = entry.arguments?.getString("patientId").orEmpty())
                }
                composable(
                    Routes.PATIENT_DEVICE,
                    arguments = listOf(navArgument("patientId") { type = NavType.StringType }),
                ) {
                    DeviceDetailScreen(vm)
                }
                composable(Routes.PROFILE_ADVANCED) {
                    AdvancedScreen(vm, abrirPainelOuSimulador = abrirPainelOuSimulador)
                }
            }
        }
    }
}
