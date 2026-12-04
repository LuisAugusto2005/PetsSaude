package app.vitalwatch.two.data

import app.vitalwatch.two.core.net.ApiError
import app.vitalwatch.two.core.session.SessionVault
import app.vitalwatch.two.domain.AlarmOf
import app.vitalwatch.two.domain.Live
import app.vitalwatch.two.domain.Person
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class BoardState(
    val loaded: Boolean = false,
    val people: List<Person> = emptyList(),
    val live: Map<String, Live> = emptyMap(),
    val error: String? = null,
    val refreshing: Boolean = false,
) {
    /** Alertas ativos de todo mundo, criticos primeiro, mais recentes antes. */
    val activeAlarms: List<AlarmOf>
        get() = people.flatMap { p -> live[p.id]?.activeAlerts.orEmpty().map { AlarmOf(it, p) } }
            .sortedWith(compareByDescending<AlarmOf> { it.alarm.isCritical }.thenByDescending { it.alarm.firstSeenAt })
}

/**
 * O retrato ao vivo de quem a pessoa acompanha. Uma fonte so para o Inicio, para o
 * badge da dock e para os topicos de notificacao.
 */
class Board(private val api: Api, private val vault: SessionVault) {
    private val _state = MutableStateFlow(BoardState())
    val state: StateFlow<BoardState> = _state.asStateFlow()
    private val lock = Mutex()

    /** Atualiza enquanto a tela estiver visivel; quem chama cancela ao sair. */
    suspend fun keepFresh(everyMs: Long = 10_000) {
        var round = 0
        while (true) {
            refresh(people = round % 6 == 0) // lista de pessoas a cada ~1 min, estado a cada 10 s
            round++
            delay(everyMs)
        }
    }

    suspend fun refresh(people: Boolean = true) = lock.withLock {
        _state.update { it.copy(refreshing = true) }
        try {
            val list = if (people || !_state.value.loaded) api.people().filter { it.isActive } else _state.value.people
            val lives = coroutineScope {
                list.map { p -> async { p.id to runCatching { api.live(p.id) }.getOrNull() } }.awaitAll()
            }
            val known = _state.value.live
            val merged = lives.associate { (id, l) -> id to (l ?: known[id]) }.filterValues { it != null }.mapValues { it.value!! }
            _state.value = BoardState(loaded = true, people = list, live = merged)
            if (people) vault.saveTopics(topicsFor(list))
        } catch (e: ApiError) {
            _state.update { it.copy(loaded = true, error = e.message, refreshing = false) }
        }
    }

    /** Depois de atender um alerta, some da tela na hora sem esperar o proximo ciclo. */
    fun dropAlarm(alarmId: String) = _state.update { s ->
        s.copy(live = s.live.mapValues { (_, l) -> l.copy(activeAlerts = l.activeAlerts.filterNot { it.id == alarmId }) })
    }

    fun clear() {
        _state.value = BoardState()
    }

    companion object {
        fun topicsFor(people: List<Person>): List<String> = people
            .filter { it.isActive && it.grants.receiveAlerts }
            .mapNotNull { it.ntfyTopic?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sorted()
    }
}
