package app.vitalwatch.two

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.vitalwatch.two.core.app
import app.vitalwatch.two.core.design.DockItem
import app.vitalwatch.two.core.design.FloatingDock
import app.vitalwatch.two.core.design.LocalFlash
import app.vitalwatch.two.core.design.Soft
import app.vitalwatch.two.core.design.SoftTheme
import app.vitalwatch.two.core.design.softShadow
import app.vitalwatch.two.domain.Me
import app.vitalwatch.two.feature.account.AccountScreen
import app.vitalwatch.two.feature.alerts.AlertsScreen
import app.vitalwatch.two.feature.entry.EntryFlow
import app.vitalwatch.two.feature.home.HomeScreen
import app.vitalwatch.two.feature.patient.PatientScreen
import app.vitalwatch.two.feature.watch.AlertWatchService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

private const val HOME = "home"
private const val ALERTS = "alerts"
private const val ACCOUNT = "account"
private val TABS = setOf(HOME, ALERTS, ACCOUNT)

@Composable
fun Root(openAlerts: MutableStateFlow<Boolean>) {
    SoftTheme {
        val app = app()
        val vault by app.vault.state.collectAsState()
        var flash by remember { mutableStateOf<String?>(null) }

        CompositionLocalProvider(LocalFlash provides { flash = it }) {
            Box(Modifier.fillMaxSize().background(Soft.colors.canvas)) {
                val session = vault.session
                when {
                    !vault.ready -> Splash()
                    session == null -> EntryFlow()
                    else -> Main(session.me, vault.watchTopics, openAlerts)
                }
                FlashPill(flash) { flash = null }
            }
        }
    }
}

@Composable
private fun Main(me: Me, topics: List<String>, openAlerts: MutableStateFlow<Boolean>) {
    val app = app()
    val ctx = LocalContext.current
    val nav = rememberNavController()
    val board by app.board.state.collectAsState()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: HOME
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val wantsAlerts by openAlerts.collectAsState()

    // Quadro ao vivo so com o app na frente: economiza bateria e dados.
    LaunchedEffect(me.id) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { app.board.keepFresh() }
    }
    LaunchedEffect(topics) { AlertWatchService.sync(ctx, topics.isNotEmpty()) }
    LaunchedEffect(wantsAlerts) {
        if (wantsAlerts) {
            go(nav, ALERTS)
            openAlerts.value = false
        }
    }

    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!asked && Build.VERSION.SDK_INT >= 33) {
            asked = true
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val nav0 = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gap = PaddingValues(bottom = nav0 + 92.dp)

    Box(Modifier.fillMaxSize()) {
        NavHost(
            nav, startDestination = HOME,
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(160)) },
        ) {
            composable(HOME) { HomeScreen(me, gap) { nav.navigate("patient/$it") } }
            composable(ALERTS) { AlertsScreen(gap) { nav.navigate("patient/$it") } }
            composable(ACCOUNT) { AccountScreen(me, gap) }
            composable(
                "patient/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
                enterTransition = { slideInVertically(tween(250)) { it / 8 } + fadeIn(tween(250)) },
                popExitTransition = { slideOutVertically(tween(200)) { it / 8 } + fadeOut(tween(160)) },
            ) { e ->
                PatientScreen(e.arguments?.getString("id").orEmpty()) { nav.popBackStack() }
            }
        }

        AnimatedVisibility(
            visible = route in TABS,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(240)) { it * 2 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it * 2 } + fadeOut(tween(150)),
        ) {
            FloatingDock(
                items = listOf(
                    DockItem(HOME, "Início", Icons.Filled.Home),
                    DockItem(ALERTS, "Alertas", Icons.Filled.Notifications, badge = board.activeAlarms.size),
                    DockItem(ACCOUNT, "Conta", Icons.Filled.Person),
                ),
                selected = route,
                onSelect = { go(nav, it) },
                modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp),
            )
        }
    }
}

private fun go(nav: NavHostController, tab: String) {
    nav.navigate(tab) {
        popUpTo(HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun Splash() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Favorite, null, tint = Soft.colors.sage, modifier = Modifier.size(56.dp))
    }
}

@Composable
private fun FlashPill(message: String?, onGone: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2_800)
            onGone()
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(tween(240)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(150)),
        ) {
            Text(
                message.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = Soft.colors.canvas,
                modifier = Modifier.padding(horizontal = 24.dp)
                    .softShadow(Soft.pill, 12.dp, Soft.colors.shadow)
                    .clip(Soft.pill)
                    .background(Soft.colors.text)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}
