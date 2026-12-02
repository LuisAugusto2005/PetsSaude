package app.vitalwatch.ui.auth

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vitalwatch.container
import app.vitalwatch.data.ApiException
import app.vitalwatch.data.PendingAccountException
import app.vitalwatch.data.RegisterResult
import app.vitalwatch.data.Settings
import kotlinx.coroutines.launch

class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.container.repository
    private val store = app.container.store

    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    /** E-mail da conta que aguarda aprovacao; preenche o login de volta. */
    var pendingEmail by mutableStateOf<String?>(null)
        private set

    val settings get() = store.settings.value

    fun login(email: String, password: String, onPending: () -> Unit) = launch {
        try {
            repo.login(email, password)
        } catch (e: PendingAccountException) {
            pendingEmail = e.email
            onPending()
        }
    }

    fun register(name: String, email: String, phone: String, password: String, role: String, onPending: () -> Unit) = launch {
        when (val r = repo.register(name, email, password, phone, role)) {
            RegisterResult.LoggedIn -> Unit
            is RegisterResult.Pending -> {
                pendingEmail = r.email
                onPending()
            }
        }
    }

    fun saveSettings(serverUrl: String, ntfyUrl: String, onSaved: () -> Unit) = launch {
        store.saveSettings(Settings(serverUrl.trim().trimEnd('/'), ntfyUrl.trim().trimEnd('/')))
        onSaved()
    }

    private fun launch(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: ApiException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }
}
