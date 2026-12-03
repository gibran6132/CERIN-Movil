package com.example.cerinmovil

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import java.util.Date

data class UnidadOperativa(
    val id: String, val nombre: String, val tipo: String, val estado: String,
    val asignacionActivaId: String?
)

data class AtencionUnidad(
    val id: String, val ticketId: String, val unidadId: String, val estado: EstadoAtencion?,
    val fechaVencimiento: Date?, val confirmadaPorServidor: Boolean
)

data class DetalleEmergencia(
    val reporte: ReporteCerin, val direccion: String, val referencias: String,
    val nombreReportante: String, val telefono: String
)

class RepositorioAsignaciones(
    private val base: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun observarUnidad(id: String, resultado: (Result<UnidadOperativa>) -> Unit): ListenerRegistration =
        base.collection("unidades").document(id).addSnapshotListener { documento, error ->
            if (error != null) resultado(Result.failure(error))
            else if (documento == null || !documento.exists())
                resultado(Result.failure(IllegalStateException("No se encontró la unidad.")))
            else {
                val datos = documento.data.orEmpty()
                resultado(Result.success(UnidadOperativa(id, datos.texto("nombre"), datos.texto("tipo"),
                    datos.texto("estado"), (datos["asignacionActivaID"] as? String)?.takeIf { it.isNotBlank() })))
            }
        }

    fun observarAtencion(id: String, resultado: (Result<AtencionUnidad>) -> Unit): ListenerRegistration =
        base.collection("emergencia").document(id)
            .addSnapshotListener(MetadataChanges.INCLUDE) { documento, error ->
                if (error != null) resultado(Result.failure(error))
                else if (documento == null || !documento.exists())
                    resultado(Result.failure(IllegalStateException("La asignación ya no está disponible.")))
                else {
                    val datos = documento.data.orEmpty()
                    resultado(Result.success(AtencionUnidad(id, datos.texto("emergenciaID"),
                        datos.texto("unidadID"), EstadoAtencion.desde(datos.texto("estado")),
                        datos.fecha("fechaVencimiento"), !documento.metadata.isFromCache)))
                }
            }

    fun cargarDetalle(id: String): Task<DetalleEmergencia> =
        base.collection("Ticket").document(id).get(com.google.firebase.firestore.Source.SERVER)
            .continueWith { tarea ->
                val documento = tarea.result
                check(documento.exists()) { "No se encontró el reporte de esta emergencia." }
                val datos = documento.data.orEmpty()
                DetalleEmergencia(ReporteCerin.desde(id, datos), datos.texto("direccion"),
                    datos.texto("referencias"), datos.texto("nombreReportante"), datos.texto("telefono"))
            }

    fun cambiarEstado(id: String, unidadId: String, siguiente: EstadoAtencion): Task<Void> {
        val usuario = checkNotNull(FirebaseAuth.getInstance().currentUser) { "Inicia sesión nuevamente." }
        val asignacion = base.collection("emergencia").document(id)
        val unidad = base.collection("unidades").document(unidadId)
        return base.runTransaction { transaccion ->
            val datos = transaccion.get(asignacion).data.orEmpty()
            val datosUnidad = transaccion.get(unidad).data.orEmpty()
            val estado = EstadoAtencion.desde(datos.texto("estado"))
            check(datos.texto("unidadID") == unidadId &&
                datosUnidad.texto("asignacionActivaID") == id) { "La asignación cambió. Actualiza la pantalla." }
            check(estado?.permite(siguiente) == true) { "Este cambio de estado ya no está disponible." }
            if (estado == EstadoAtencion.PENDIENTE) {
                check(datos.fecha("fechaVencimiento")?.after(Date()) == true) { "El tiempo para aceptar terminó." }
                check(datosUnidad.texto("estado") == "reservada") { "La unidad ya no está reservada." }
            } else check(datosUnidad.texto("estado") == "ocupada") { "La unidad ya no está atendiendo esta emergencia." }

            val cambios = mutableMapOf<String, Any>("estado" to siguiente.valor,
                "fechaActualizacion" to FieldValue.serverTimestamp())
            if (siguiente == EstadoAtencion.ACEPTADA) cambios["aceptadaPorUID"] = usuario.uid
            transaccion.update(asignacion, cambios)
            if (siguiente == EstadoAtencion.ACEPTADA) transaccion.update(unidad, "estado", "ocupada")
            if (siguiente in setOf(EstadoAtencion.FINALIZADA, EstadoAtencion.RECHAZADA))
                transaccion.update(unidad, mapOf("estado" to "disponible", "asignacionActivaID" to null))
            null
        }
    }

    fun cambiarDisponibilidad(unidadId: String, disponible: Boolean): Task<Void> {
        val unidad = base.collection("unidades").document(unidadId)
        return base.runTransaction { transaccion ->
            val datos = transaccion.get(unidad).data.orEmpty()
            check(datos["asignacionActivaID"] == null &&
                datos.texto("estado") in setOf("disponible", "fuera_de_servicio")) {
                "La unidad tiene una atención activa; su estado se conserva."
            }
            transaccion.update(unidad, "estado", if (disponible) "disponible" else "fuera_de_servicio")
            null
        }
    }

    fun publicarUbicacion(unidadId: String, latitud: Double, longitud: Double,
                          precision: Float, fechaCaptura: Long): Task<Void> {
        require(latitud in -90.0..90.0 && longitud in -180.0..180.0)
        require(precision.isFinite() && precision in 0f..100f)
        require(System.currentTimeMillis() - fechaCaptura in 0..120_000)
        return base.collection("unidades").document(unidadId).update(mapOf(
            "ubicacion" to GeoPoint(latitud, longitud),
            "precisionMetros" to precision.toDouble(),
            "fechaCaptura" to Timestamp(Date(fechaCaptura)),
            "fechaUbicacion" to FieldValue.serverTimestamp()
        ))
    }

    fun observarSolicitud(tipo: String, recibir: (String) -> Unit,
                          error: (Exception) -> Unit): ListenerRegistration =
        base.collection("solicitudesUbicacion").document(tipo)
            .addSnapshotListener { documento, fallo ->
                if (fallo != null) error(fallo)
                else if (documento != null && documento.exists() && !documento.metadata.isFromCache) {
                    val datos = documento.data.orEmpty()
                    val id = datos.texto("solicitudID")
                    if (id.isNotBlank() && datos.fecha("vigenteHasta")?.after(Date()) == true) recibir(id)
                }
            }
}
