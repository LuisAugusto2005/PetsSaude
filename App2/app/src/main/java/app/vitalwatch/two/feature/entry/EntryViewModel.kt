package app.vitalwatch.two.feature.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.core.session.SessionVault
import app.vitalwatch.two.data.Api
import app.vitalwatch.two.data.AwaitingApproval
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Page { Welcome, SignIn, Who, Details, Waiting }

data class EntryState(
    val page: Page = Page.Welcome,
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val phone: String = "",
    val role: String = "responsavel",
    val busy: Boolean = false,
    val slow: Boolean = false,
    val error: String? = null,
    val waitingNote: String? = null,
)

class EntryViewModel(private val api: Api, private val vault: SessionVault) : ViewModel() {
    private val _s = MutableStateFlow(EntryState())
    val state: StateFlow<EntryState> = _s.asStateFlow()

    val serverUrl get() = vault.serverUrl

    fun go(page: Page) = _s.update { it.copy(page = page, error = null) }
    fun email(v: String) = _s.update { it.copy(email = v, error = null) }
    fun password(v: String) = _s.update { it.copy(password = v, error = null) }
    fun name(v: String) = _s.update { it.copy(name = v, error = null) }
    fun phone(v: String) = _s.update { it.copy(phone = v, error = null) }
    fun role(v: String) = _s.update { it.copy(role = v, page = Page.Details, error = null) }

    fun back(): Boolean {
        val to = when (_s.value.page) {
            Page.Welcome -> return false
            Page.SignIn, Page.Who, Page.Waiting -> Page.Welcome
            Page.Details -> Page.Who
        }
        go(to)
        return true
    }

    fun signIn() = run {
        val s = _s.value
        if (!s.email.contains('@')) return@run fail("Confira o e-mail")
        if (s.password.isEmpty()) return@run fail("Digite a senha")
        try {
            api.signIn(s.email, s.password)
            forget()
        } catch (e: AwaitingApproval) {
            _s.update { it.copy(page = Page.Waiting, waitingNote = null) }
        }
    }

    /** Depois de entrar, a senha nao fica na memoria; ao sair, a tela volta ao comeco. */
    private fun forget() = _s.update { EntryState(email = it.email, busy = true) }

    fun signUp() = run {
        val s = _s.value
        if (s.name.trim().length < 2) return@run fail("Diga o seu nome")
        if (!s.email.contains('@')) return@run fail("Confira o e-mail")
        if (s.password.length < 10) return@run fail("A senha precisa de pelo menos 10 caracteres")
        val inNow = api.signUp(s.name, s.email, s.password, s.phone, s.role)
        if (inNow) forget() else _s.update { it.copy(page = Page.Waiting, waitingNote = null) }
    }

    /** Na tela de espera: tenta entrar de novo com o que a pessoa ja digitou. */
    fun checkAgain() = run {
        val s = _s.value
        try {
            api.signIn(s.email, s.password)
            forget()
        } catch (e: AwaitingApproval) {
            _s.update { it.copy(waitingNote = "Ainda não foi aprovada. A gente avisa assim que puder entrar.") }
        }
    }

    fun saveServer(url: String) = viewModelScope.launch { vault.saveServerUrl(url) }

    private fun fail(msg: String) = _s.update { it.copy(error = msg) }

    private fun run(block: suspend () -> Unit) {
        if (_s.value.busy) return
        _s.update { it.copy(busy = true, slow = false, error = null) }
        viewModelScope.launch {
            // Se passar de 5 s, quase sempre e o Render acordando.
            val slowJob: Job = launch {
                delay(5_000)
                _s.update { it.copy(slow = true) }
            }
            try {
                block()
            } catch (e: ApiError) {
                _s.update { it.copy(error = e.message) }
            } finally {
                slowJob.cancel()
                _s.update { it.copy(busy = false, slow = false) }
            }
        }
    }
}
