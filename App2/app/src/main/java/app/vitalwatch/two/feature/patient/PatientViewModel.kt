package app.vitalwatch.two.feature.patient

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.data.Api
import app.vitalwatch.two.data.Board
import app.vitalwatch.two.domain.Alarm
import app.vitalwatch.two.domain.Bond
import app.vitalwatch.two.domain.Bracelet
import app.vitalwatch.two.domain.Grants
import app.vitalwatch.two.domain.Happening
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Person
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Um ponto da linha do tempo: um alerta ou um acontecimento do cadastro. */
sealed interface Moment {
    val at: String
    data class OfAlarm(val alarm: Alarm) : Moment { override val at get() = alarm.firstSeenAt }
    data class OfHappening(val h: Happening) : Moment { override val at get() = h.at }
}

data class PatientState(
    val person: Person? = null,
    val live: Live? = null,
    val gone: Boolean = false,
    val error: String? = null,
    val moments: List<Moment>? = null,
    val momentsError: String? = null,
    val bonds: List<Bond>? = null,
    val bondsError: String? = null,
    val free: List<Bracelet>? = null,
    val busy: Boolean = false,
)

class PatientViewModel(private val id: String, private val api: Api, private val board: Board) : ViewModel() {
    private val _s = MutableStateFlow(PatientState(person = board.state.value.people.find { it.id == id }, live = board.state.value.live[id]))
    val state: StateFlow<PatientState> = _s.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                val p = api.person(id)
                _s.update { it.copy(person = p) }
            } catch (e: ApiError) {
                if (e.isGone) _s.update { it.copy(gone = true) }
            }
        }
    }

    /** Estado ao vivo a cada 10 s enquanto a ficha estiver aberta. */
    suspend fun keepFresh() {
        while (true) {
            loadLive()
            delay(10_000)
        }
    }

    private suspend fun loadLive() {
        try {
            val l = api.live(id)
            // O /status nao traz myAccess: o acesso vem do cadastro carregado a parte.
            _s.update { it.copy(live = l, person = it.person?.let { p -> l.patient.copy(myAccess = p.myAccess) } ?: it.person, error = null) }
        } catch (e: ApiError) {
            if (e.isGone) _s.update { it.copy(gone = true) } else _s.update { it.copy(error = e.message) }
        }
    }

    fun loadMoments() = viewModelScope.launch {
        _s.update { it.copy(momentsError = null) }
        try {
            val h = async { api.timeline(id) }
            val a = async { api.alarms(id) }
            val list = (h.await().filter { it.type != "alert_acknowledged" }.map { Moment.OfHappening(it) } + a.await().map { Moment.OfAlarm(it) })
                .sortedByDescending { it.at }
            _s.update { it.copy(moments = list) }
        } catch (e: ApiError) {
            _s.update { it.copy(momentsError = if (e.status == 403 || e.isGone) "Você não tem acesso ao histórico desta pessoa." else e.message) }
        }
    }

    fun loadBonds() = viewModelScope.launch {
        _s.update { it.copy(bondsError = null) }
        try {
            val list = api.bonds(id)
            _s.update { it.copy(bonds = list.sortedWith(compareByDescending<Bond> { it.isOwner }.thenBy { it.caregiver.name })) }
        } catch (e: ApiError) {
            _s.update { it.copy(bondsError = e.message) }
        }
    }

    fun loadFree() = viewModelScope.launch {
        _s.update { it.copy(free = null) }
        val list = runCatching { api.freeBracelets() }.getOrDefault(emptyList())
        _s.update { it.copy(free = list) }
    }

    /** Roda uma acao, recarrega o que mudou e devolve a mensagem para o aviso. */
    fun act(done: String, reload: suspend () -> Unit = { loadLive() }, block: suspend () -> Unit, onResult: (String) -> Unit) {
        if (_s.value.busy) return
        _s.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
                reload()
                onResult(done)
            } catch (e: ApiError) {
                onResult(e.message)
            } finally {
                _s.update { it.copy(busy = false) }
            }
        }
    }

    fun attend(alarm: Alarm, flash: (String) -> Unit) = act("Pronto, marcado como atendido", block = {
        api.attend(alarm.id)
        board.dropAlarm(alarm.id)
    }, onResult = flash)

    fun beep(braceletId: String, flash: (String) -> Unit) =
        act("A pulseira vai apitar em instantes", reload = {}, block = { api.beep(braceletId) }, onResult = flash)

    fun lend(braceletId: String, flash: (String) -> Unit) =
        act("Pulseira entregue", block = { api.lend(braceletId, id); board.refresh() }, onResult = flash)

    fun giveBack(braceletId: String, flash: (String) -> Unit) =
        act("Pulseira devolvida", block = { api.giveBack(braceletId); board.refresh() }, onResult = flash)

    fun invite(email: String, relation: String, flash: (String) -> Unit, after: () -> Unit) =
        act("Convite feito", reload = { loadBonds().join() }, block = { api.invite(id, email, relation); after() }, onResult = flash)

    fun setGrants(bond: Bond, grants: Grants, flash: (String) -> Unit) =
        act("Permissões salvas", reload = { loadBonds().join() }, block = { api.setGrants(bond.id, grants) }, onResult = flash)

    fun revoke(bond: Bond, flash: (String) -> Unit) =
        act("${bond.caregiver.name} não acompanha mais", reload = { loadBonds().join() }, block = { api.revoke(bond.id) }, onResult = flash)

    fun setTopic(topic: String?, flash: (String) -> Unit) = act("Canal de alerta salvo", block = {
        val p = api.setTopic(id, topic)
        _s.update { it.copy(person = p) }
        board.refresh()
    }, onResult = flash)
}
