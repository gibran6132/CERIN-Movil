package com.example.cerinmovil

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import java.text.Normalizer
import java.util.Date
import java.util.Locale

data class PerfilUsuario(
    val documentoId: String,
    val nombre: String,
    val correo: String,
    val rol: String,
    val unidadId: String?
) {
    val esAdministrador: Boolean get() = rol == "administrador"
    val esCentral: Boolean get() = rol in setOf("administrador", "operador")
    companion object {
        fun desde(id: String, datos: Map<String, Any?>) = PerfilUsuario(
            id, datos.texto("nombre"), datos.texto("correo"), datos.texto("rol"),
            datos.texto("unidadID").takeIf { it.isNotBlank() }
        )
    }
}

data class UnidadCerin(val id: String, val nombre: String, val tipo: String, val estado: String)

data class AsignacionReporte(
    val documentoId: String, val ticketId: String, val unidadId: String,
    val estado: String, val fecha: Date?
)

data class ReporteCerin(
    val documentoId: String,
    val folio: String,
    val descripcion: String,
    val estado: String,
    val fecha: Date?,
    val operadorId: String,
    val prioridad: String,
    val tipo: String,
    val ubicacion: GeoPoint?,
    val asignacion: AsignacionReporte? = null,
    val detalleDisponible: Boolean = true
) {
    val cerrado: Boolean get() = normalizar(estado) in setOf(
        "cerrada", "cerrado", "finalizada", "finalizado", "resuelta", "resuelto",
        "atendida", "atendido", "cancelada", "cancelado", "completada", "completado"
    )

    val terminadoEnHistorial: Boolean get() = asignacion?.let {
        it.estado in setOf("finalizada", "rechazada", "cancelada")
    } ?: cerrado

    fun coincide(busqueda: String): Boolean {
        val texto = normalizar(busqueda.trim())
        return texto.isEmpty() || listOf(
            folio, documentoId, descripcion, estado, prioridad, tipo,
            asignacion?.unidadId.orEmpty(), asignacion?.estado.orEmpty()
        ).any { normalizar(it).contains(texto) }
    }

    companion object {
        fun desde(id: String, datos: Map<String, Any?>, existe: Boolean = true) = ReporteCerin(
            id, datos.texto("id").ifBlank { id }, datos.texto("descripcion"),
            datos.texto("estado"), datos.fecha("fecha"), datos.texto("operadorID"),
            datos.texto("prioridad"), datos.texto("tipo"), datos["ubicacion"] as? GeoPoint,
            detalleDisponible = existe
        )
    }
}

internal fun Map<String, Any?>.texto(campo: String) = this[campo] as? String ?: ""
internal fun Map<String, Any?>.fecha(campo: String): Date? = when (val valor = this[campo]) {
    is Timestamp -> valor.toDate()
    is Date -> valor
    else -> null
}

internal fun normalizar(texto: String): String = Normalizer.normalize(texto, Normalizer.Form.NFD)
    .replace("\\p{M}+".toRegex(), "").lowercase(Locale.ROOT)
