package com.vitalwatch.app.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.vitalwatch.app.VitalWatchViewModel
import com.vitalwatch.app.data.Sessao
import com.vitalwatch.app.ui.auth.LoginScreen
import com.vitalwatch.app.ui.auth.PendingApprovalScreen
import com.vitalwatch.app.ui.auth.ServerConfigScreen
import com.vitalwatch.app.ui.auth.SignupScreen

private const val MAIN = "main"

/** Grafo raiz: segue o estado de [VitalWatchViewModel.sessao] entre as telas de autenticação e o app principal. */
@Composable
fun NavGraph(vm: VitalWatchViewModel, abrirPainelOuSimulador: () -> Unit) {
    val navController = rememberNavController()

    LaunchedEffect(vm.sessao) { sincronizarComSessao(navController, vm.sessao) }

    NavHost(navController = navController, startDestination = rotaInicial(vm.sessao)) {
        composable(Routes.AUTH_LOGIN) {
            LoginScreen(
                vm,
                abrirSignup = { navController.navigate(Routes.AUTH_SIGNUP) },
                abrirConfigServidor = { navController.navigate(Routes.AUTH_SERVER_CONFIG) },
            )
        }
        composable(Routes.AUTH_SIGNUP) {
            SignupScreen(vm, abrirLogin = { navController.popBackStack() })
        }
        composable(Routes.AUTH_PENDING) {
            val s = vm.sessao
            if (s is Sessao.PendenteAprovacao) {
                PendingApprovalScreen(vm, s, voltarAoLogin = { vm.voltarAoLogin() })
            }
        }
        composable(Routes.AUTH_SERVER_CONFIG) { ServerConfigScreen(vm) }
        composable(MAIN) { MainScaffold(vm, abrirPainelOuSimulador) }
    }
}

private fun rotaInicial(sessao: Sessao): String = when (sessao) {
    Sessao.Desligada -> Routes.AUTH_SERVER_CONFIG
    Sessao.Deslogado, is Sessao.Erro, Sessao.Entrando, Sessao.Cadastrando -> Routes.AUTH_LOGIN
    is Sessao.PendenteAprovacao -> Routes.AUTH_PENDING
    is Sessao.Ativa -> MAIN
}

private fun sincronizarComSessao(navController: NavHostController, sessao: Sessao) {
    val destino = when (sessao) {
        Sessao.Desligada -> Routes.AUTH_SERVER_CONFIG
        Sessao.Deslogado -> Routes.AUTH_LOGIN
        is Sessao.Erro -> null // fica na tela de login/signup atual, que já mostra o erro
        Sessao.Entrando, Sessao.Cadastrando -> null // fica onde está, só muda o indicador de progresso
        is Sessao.PendenteAprovacao -> Routes.AUTH_PENDING
        is Sessao.Ativa -> MAIN
    } ?: return

    val atual = navController.currentDestination?.route
    if (atual == destino) return
    navController.navigate(destino) {
        popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
        launchSingleTop = true
    }
}
