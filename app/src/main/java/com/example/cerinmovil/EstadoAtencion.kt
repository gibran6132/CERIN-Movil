package com.example.cerinmovil

enum class EstadoAtencion(val valor: String, val titulo: String, val accion: String?) {
    PENDIENTE("pendiente", "Pendiente de aceptación", "Aceptar emergencia"),
    ACEPTADA("aceptada", "Aceptada", "Salir hacia la emergencia"),
    EN_CAMINO("en_camino", "En camino", "Confirmar llegada"),
    EN_SITIO("en_sitio", "En el lugar", "Finalizar atención"),
    FINALIZADA("finalizada", "Finalizada", null),
    RECHAZADA("rechazada", "Rechazada", null),
    CANCELADA("cancelada", "Cancelada", null);

    fun siguiente(): EstadoAtencion? = when (this) {
        PENDIENTE -> ACEPTADA
        ACEPTADA -> EN_CAMINO
        EN_CAMINO -> EN_SITIO
        EN_SITIO -> FINALIZADA
        else -> null
    }

    fun permite(siguiente: EstadoAtencion): Boolean = siguiente() == siguiente ||
        (this == PENDIENTE && siguiente == RECHAZADA)

    companion object {
        fun desde(valor: String): EstadoAtencion? = entries.find { it.valor == valor }
    }
}
