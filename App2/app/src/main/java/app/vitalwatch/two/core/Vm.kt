package app.vitalwatch.two.core

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import app.vitalwatch.two.App

@Composable
fun app(): App = LocalContext.current.applicationContext as App

/** ViewModel montado a partir do container do app. */
@Composable
inline fun <reified T : ViewModel> appVm(key: String? = null, crossinline make: (App) -> T): T {
    val app = app()
    return viewModel(
        key = key,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: Class<V>): V = make(app) as V
        },
    )
}
