package app.vitalwatch.two.domain

import kotlinx.serialization.Serializable

// Formas da API do server v2 (camelCase, lista = {items,...}, erro = {error:{code,message}}).

@Serializable
data class Me(
    val id: String,
    val email: String,
    val name: String,
    val phone: String? = null,
    val roles: List<String> = emptyList(),
    val status: String = "active",
) {
    val isAdmin get() = "admin" in roles
    val isNurse get() = "enfermagem" in roles
    val canCreatePatients get() = isAdmin || isNurse
    val firstName get() = name.trim().substringBefore(' ').ifBlank { name }
}

@Serializable
data class Grants(
    val viewHistory: Boolean = false,
    val receiveAlerts: Boolean = false,
    val manageDevice: Boolean = false,
    val acknowledgeAlerts: Boolean = false,
) {
    companion object {
        val FULL = Grants(true, true, true, true)
    }
}

@Serializable
data class Access(
    val relation: String? = null,
    val isOwner: Boolean = false,
    val isAdmin: Boolean = false,
    val permissions: Grants? = null,
)

@Serializable
data class Person(
    val id: String,
    val name: String,
    val isActive: Boolean = true,
    val ntfyTopic: String? = null,
    val myAccess: Access = Access(),
) {
    /** Admin vem sem permissoes explicitas: pode tudo. */
    val grants: Grants get() = myAccess.permissions ?: if (myAccess.isAdmin) Grants.FULL else Grants()
    val canManagePeople get() = myAccess.isOwner || myAccess.isAdmin
    val initial get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
}

@Serializable
data class Sample(
    val at: String? = null,
    val posture: String? = null,
    val movement: String? = null,
    val fallDetected: Boolean = false,
    val panicActive: Boolean = false,
    val alertWorst: String? = null,
)

@Serializable
data class Band(
    val id: String,
    val bandNumber: Int,
    val firmware: String? = null,
    val batteryPct: Double? = null,
    val rssi: Double? = null,
    val lastSeenAt: String? = null,
    val online: Boolean = false,
    val assignedAt: String? = null,
    val lastSample: Sample? = null,
)

@Serializable
data class Alarm(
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
) {
    val isActive get() = status == "active"
    val isCritical get() = level == "critical"
}

@Serializable
data class Live(
    val patient: Person,
    val device: Band? = null,
    val activeAlerts: List<Alarm> = emptyList(),
)

@Serializable
data class Carer(val id: String, val name: String, val email: String? = null, val phone: String? = null)

@Serializable
data class Bond(
    val id: String,
    val relation: String,
    val status: String,
    val isOwner: Boolean = false,
    val permissions: Grants = Grants(),
    val caregiver: Carer,
)

@Serializable
data class Actor(val id: String, val name: String)

@Serializable
data class Happening(val at: String, val type: String, val detail: String, val by: Actor? = null)

@Serializable
data class Ref(val id: String, val name: String)

@Serializable
data class Bracelet(
    val id: String,
    val bandNumber: Int,
    val firmware: String? = null,
    val status: String = "available",
    val batteryPct: Double? = null,
    val lastSeenAt: String? = null,
    val currentPatient: Ref? = null,
)

/** Um alerta junto do nome de quem ele e. */
data class AlarmOf(val alarm: Alarm, val person: Person)
