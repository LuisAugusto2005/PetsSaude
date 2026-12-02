package app.vitalwatch.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vitalwatch.container
import app.vitalwatch.data.Alert
import app.vitalwatch.data.ApiException
import app.vitalwatch.data.Patient
import app.vitalwatch.data.PatientStatus
import app.vitalwatch.data.User
import app.vitalwatch.notifications.AlertListenerService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** Estado compartilhado pelas abas: pacientes, status ao vivo e alertas. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.container.repository
    private val store = app.container.store

    val user: User? get() = store.session.value?.user

    var patients by mutableStateOf<List<Patient>>(emptyList())
        private set
    val statuses = mutableStateMapOf<String, PatientStatus>()
    var alerts by mutableStateOf<List<Alert>>(emptyList())
        private set

    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var acknowledging by mutableStateOf<Set<String>>(emptySet())
        private set

    fun retry() {
        loaded = false
        error = null
        viewModelScope.launch { refresh() }
    }

    fun patientName(id: String?) = patients.firstOrNull { it.id == id }?.name

    fun patient(id: String?) = patients.firstOrNull { it.id == id }

    /** Lista de pacientes e o status de cada um. */
    suspend fun refresh() {
        try {
            val list = repo.patients().filter { it.isActive }
            patients = list
            refreshStatuses(list)
            error = null
            val topics = repo.syncAlertTopics(list, user)
            AlertListenerService.sync(getApplication(), topics)
        } catch (e: ApiException) {
            if (!loaded) error = e.message
        } finally {
            loaded = true
        }
    }

    private suspend fun refreshStatuses(list: List<Patient>) = supervisorScope {
        list.map { p ->
            async { runCatching { repo.status(p.id) }.getOrNull()?.let { statuses[p.id] = it } }
        }.awaitAll()
    }

    /** Atualiza o status enquanto a tela esta visivel. */
    suspend fun pollStatuses(intervalMs: Long = 10_000) {
        while (true) {
            delay(intervalMs)
            refreshStatuses(patients)
        }
    }

    /** Historico de alertas de todos os pacientes, mais recentes primeiro. */
    suspend fun refreshAlerts() {
        val u = user
        val all = supervisorScope {
            patients.map { p ->
                async {
                    if (p.permissions(u).viewHistory) runCatching { repo.alerts(p.id) }.getOrNull()
                    else statuses[p.id]?.activeAlerts
                }
            }.awaitAll()
        }.filterNotNull().flatten()
        alerts = all.distinctBy { it.id }.sortedByDescending { it.firstSeenAt }
    }

    fun canAcknowledge(alert: Alert) = patient(alert.patientId)?.permissions(user)?.acknowledgeAlerts == true

    fun acknowledge(alert: Alert) {
        if (alert.id in acknowledging) return
        acknowledging = acknowledging + alert.id
        viewModelScope.launch {
            try {
                val updated = repo.acknowledge(alert.id)
                alerts = alerts.map { if (it.id == updated.id) updated else it }
                alert.patientId?.let { id -> runCatching { repo.status(id) }.getOrNull()?.let { statuses[id] = it } }
                message = "Alerta marcado como atendido"
            } catch (e: ApiException) {
                message = e.message
            } finally {
                acknowledging = acknowledging - alert.id
            }
        }
    }

    fun createPatient(name: String, onCreated: (Patient) -> Unit) {
        viewModelScope.launch {
            try {
                val p = repo.createPatient(name)
                refresh()
                onCreated(p)
            } catch (e: ApiException) {
                message = e.message
            }
        }
    }
}
