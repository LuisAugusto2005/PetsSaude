package app.vitalwatch.ui.nav

import android.Manifest
import android.app.Application
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.vitalwatch.container
import app.vitalwatch.notifications.AlertListenerService
import app.vitalwatch.notifications.Notifier
import app.vitalwatch.ui.MainViewModel
import app.vitalwatch.ui.account.AccountScreen
import app.vitalwatch.ui.alerts.AlertsScreen
import app.vitalwatch.ui.auth.AuthViewModel
import app.vitalwatch.ui.auth.LoginScreen
import app.vitalwatch.ui.auth.PendingScreen
import app.vitalwatch.ui.auth.ServerScreen
import app.vitalwatch.ui.auth.SignupScreen
import app.vitalwatch.ui.home.HomeScreen
import app.vitalwatch.ui.patients.CreatePatientDialog
import app.vitalwatch.ui.patients.PatientDetailScreen
import app.vitalwatch.ui.patients.PatientViewModel
import app.vitalwatch.ui.patients.PatientsScreen
import kotlinx.coroutines.launch

/** Pedido vindo de fora (toque numa notificacao) para abrir a aba de alertas. */
class OpenRequest {
    var alerts by mutableStateOf(0)
}

@Composable
fun AppNav(openRequest: OpenRequest) {
    val store = LocalContext.current.container.store
    val session by store.session.collectAsState()
    if (session == null) AuthNav() else MainNav(openRequest)
}

@Composable
private fun AuthNav() {
    val nav = rememberNavController()
    val vm: AuthViewModel = viewModel()
    NavHost(nav, startDestination = "login") {
        composable("login") {
            LoginScreen(
                vm,
                onSignup = { vm.error = null; nav.navigate("signup") },
                onPending = { nav.navigate("pending") },
                onServer = { nav.navigate("server") },
            )
        }
        composable("signup") {
            SignupScreen(vm, onBack = { vm.error = null; nav.popBackStack() }, onPending = {
                nav.navigate("pending") { popUpTo("login") }
            })
        }
        composable("pending") {
            PendingScreen(vm, onBackToLogin = { nav.popBackStack("login", inclusive = false) })
        }
        composable("server") { ServerScreen(vm, onDone = { nav.popBackStack() }) }
    }
}

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Início", Icons.Default.Home),
    Tab("Alertas", Icons.Default.Notifications),
    Tab("Pacientes", Icons.Default.Person),
    Tab("Conta", Icons.Default.AccountCircle),
)

@Composable
private fun MainNav(openRequest: OpenRequest) {
    val nav = rememberNavController()
    val vm: MainViewModel = viewModel()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(openRequest.alerts) {
        if (openRequest.alerts > 0) {
            nav.popBackStack("tabs", inclusive = false)
            tab = 1
        }
    }
    // Recarrega ao voltar para o app e atualiza o status a cada 10 s enquanto visivel.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.refresh()
            vm.pollStatuses()
        }
    }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { AlertListenerService.sync(context, context.container.store.alertTopics()) }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.canNotify(context)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    NavHost(nav, startDestination = "tabs") {
        composable("tabs") {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    NavigationBar {
                        TABS.forEachIndexed { i, t ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = { tab = i },
                                label = { Text(t.label) },
                                icon = {
                                    val count = if (i == 1) vm.statuses.values.sumOf { it.activeAlerts.size } else 0
                                    if (count > 0) {
                                        BadgedBox(badge = { Badge { Text("$count") } }) { Icon(t.icon, null) }
                                    } else {
                                        Icon(t.icon, null)
                                    }
                                },
                            )
                        }
                    }
                },
            ) { padding ->
                val open: (String) -> Unit = { nav.navigate("patient/$it") }
                when (tab) {
                    0 -> HomeScreen(vm, padding, onOpenPatient = open, onCreatePatient = { creating = true })
                    1 -> AlertsScreen(vm, padding)
                    2 -> PatientsScreen(vm, padding, onOpen = open, onCreate = { creating = true })
                    else -> AccountScreen(padding, onMessage = { vm.message = it }, onServer = { nav.navigate("server") })
                }
            }
        }
        composable("patient/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments!!.getString("id")!!
            val pvm: PatientViewModel = viewModel(key = "patient-$id") {
                PatientViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application, id)
            }
            PatientDetailScreen(pvm, onBack = {
                nav.popBackStack()
                scope.launch { vm.refresh() }
            })
        }
        composable("server") {
            val avm: AuthViewModel = viewModel()
            ServerScreen(avm, onDone = { nav.popBackStack() })
        }
    }

    if (creating) {
        CreatePatientDialog(onDismiss = { creating = false }, onCreate = { name ->
            creating = false
            vm.createPatient(name) { nav.navigate("patient/${it.id}") }
        })
    }
}

