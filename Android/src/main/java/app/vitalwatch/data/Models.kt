package app.vitalwatch.data

import kotlinx.serialization.Serializable

const val LEVEL_CRITICAL = "critical"

@Serializable
data class User(
    val id: String,
    val email: String,
    val name: String,
    val phone: String? = null,
    val roles: List<String> = emptyList(),
    val status: String = "active",
) {
    val isAdmin get() = "admin" in roles
    val isNurse get() = "enfermagem" in roles
}

@Serializable
data class AuthResponse(
    val user: User,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val message: String? = null,
)

@Serializable
data class TokenPair(val accessToken: String, val refreshToken: String)

@Serializable
data class Page<T>(val items: List<T>, val page: Int = 1, val pageSize: Int = 20, val total: Int = 0)

@Serializable
data class Items<T>(val items: List<T>)

@Serializable
data class Permissions(
    val viewHistory: Boolean = false,
    val receiveAlerts: Boolean = false,
    val manageDevice: Boolean = false,
    val acknowledgeAlerts: Boolean = false,
) {
    companion object {
        val ALL = Permissions(true, true, true, true)
    }
}

@Serializable
data class MyAccess(
    val relation: String? = null,
    val isOwner: Boolean = false,
    val isAdmin: Boolean = false,
    val permissions: Permissions? = null,
)

@Serializable
data class Patient(
    val id: String,
    val name: String,
    val isActive: Boolean = true,
    val ntfyTopic: String? = null,
    val myAccess: MyAccess = MyAccess(),
) {
    /** Admin aparece sem permissoes na listagem: tem todas. */
    fun permissions(user: User?): Permissions =
        myAccess.permissions ?: if (user?.isAdmin == true) Permissions.ALL else Permissions()
}

@Serializable
data class LastSample(
    val at: String? = null,
    val posture: String? = null,
    val movement: String? = null,
    val fallDetected: Boolean = false,
    val panicActive: Boolean = false,
    val alertWorst: String? = null,
)

@Serializable
data class DeviceSummary(
    val id: String,
    val bandNumber: Int,
    val firmware: String? = null,
    val batteryPct: Double? = null,
    val rssi: Double? = null,
    val lastSeenAt: String? = null,
    val online: Boolean = false,
    val assignedAt: String? = null,
    val lastSample: LastSample? = null,
)

@Serializable
data class Alert(
    val id: String,
    val patientId: String? = null,
    val alertKey: String,
    val level: String,
    val detail: String? = null,
    val firstSeenAt: String,
    val lastSeenAt: String? = null,
    val status: String,
    val isLatched: Boolean = false,
    val acknowledgedAt: String? = null,
    val acknowledgedVia: String? = null,
)

@Serializable
data class PatientStatus(
    val patient: Patient,
    val device: DeviceSummary? = null,
    val activeAlerts: List<Alert> = emptyList(),
)

@Serializable
data class Caregiver(val id: String, val name: String, val email: String? = null, val phone: String? = null)

@Serializable
data class CareLink(
    val id: String,
    val relation: String,
    val status: String,
    val isOwner: Boolean = false,
    val permissions: Permissions = Permissions(),
    val caregiver: Caregiver,
)

@Serializable
data class HistoryActor(val id: String, val name: String)

@Serializable
data class HistoryEvent(val at: String, val type: String, val detail: String, val by: HistoryActor? = null)

@Serializable
data class Device(
    val id: String,
    val bandNumber: Int,
    val deviceName: String? = null,
    val firmware: String? = null,
    val status: String = "available",
    val batteryPct: Double? = null,
    val rssi: Double? = null,
    val lastSeenAt: String? = null,
    val currentPatient: NamedRef? = null,
)

@Serializable
data class NamedRef(val id: String, val name: String)

@Serializable
data class ApiErrorBody(val error: ApiErrorDetail? = null)

@Serializable
data class ApiErrorDetail(val code: String = "ERROR", val message: String = "Erro")
