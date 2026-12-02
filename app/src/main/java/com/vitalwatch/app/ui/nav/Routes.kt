package com.vitalwatch.app.ui.nav

/** Rotas do grafo de navegação. Strings explícitas (sem argumento obscuro) para ficarem fáceis de ler no NavHost. */
object Routes {
    const val AUTH_LOGIN = "auth/login"
    const val AUTH_SIGNUP = "auth/signup"
    const val AUTH_PENDING = "auth/pending"
    const val AUTH_SERVER_CONFIG = "auth/server_config"

    const val MAIN_STATUS = "main/status"
    const val MAIN_ALERTS = "main/alerts"
    const val MAIN_PATIENTS = "main/patients"
    const val MAIN_HISTORY = "main/history"
    const val MAIN_PROFILE = "main/profile"

    const val PATIENT_DETAIL = "main/patients/{patientId}"
    const val PATIENT_CARELINKS = "main/patients/{patientId}/carelinks"
    const val PATIENT_DEVICE = "main/patients/{patientId}/device"

    const val PROFILE_ADVANCED = "main/profile/advanced"
    const val PROFILE_ADVANCED_PANEL = "main/profile/advanced/panel"

    fun patientDetail(id: String) = "main/patients/$id"
    fun patientCareLinks(id: String) = "main/patients/$id/carelinks"
    fun patientDevice(id: String) = "main/patients/$id/device"
}
