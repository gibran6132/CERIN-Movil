package com.example.cerinmovil

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source

data class CursorHistorial(
    val propios: DocumentSnapshot? = null,
    val asignaciones: DocumentSnapshot? = null,
    val propiosTerminados: Boolean = false,
    val asignacionesTerminadas: Boolean = false
)
data class PaginaHistorial(val reportes: List<ReporteCerin>, val siguiente: CursorHistorial?)

/** Lectura de las colecciones existentes. No crea usuarios, tickets ni asignaciones. */
class RepositorioCerin(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    fun observarPerfil(
        usuario: FirebaseUser,
        resultado: (Result<PerfilUsuario>) -> Unit
    ): ListenerRegistration? {
        val correo = usuario.email
        if (correo.isNullOrBlank()) {
            resultado(Result.failure(IllegalStateException("La sesión no tiene correo asociado.")))
            return null
        }
        var escuchaAcceso: ListenerRegistration? = null
        var escuchaPerfil: ListenerRegistration? = null
        var retirado = false
        var revision = 0

        fun observarPerfilVinculado(id: String, version: Int) {
            escuchaPerfil?.remove()
            escuchaPerfil = db.collection("usuarios").document(id)
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { documento, error ->
                    if (retirado || version != revision) return@addSnapshotListener
                    if (error != null) resultado(Result.failure(error))
                    else if (documento?.metadata?.isFromCache == true) return@addSnapshotListener
                    else if (documento == null || !documento.exists()) resultado(Result.failure(
                        IllegalStateException("El acceso apunta a un perfil que no existe. Solicita corregir usuarios/$id.")))
                    else if (documento.getString("correo") != correo) resultado(Result.failure(
                        IllegalStateException("El perfil vinculado pertenece a otro correo. Solicita revisar tu acceso.")))
                    else resultado(Result.success(PerfilUsuario.desde(documento.id, documento.data.orEmpty())))
                }
        }

        // El acceso por correo es el esquema actual; el UID permite leer vínculos anteriores.
        fun observarAcceso(id: String, porCorreo: Boolean) {
            val version = ++revision
            escuchaAcceso?.remove()
            escuchaPerfil?.remove()
            escuchaAcceso = db.collection("accesos").document(id)
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { acceso, error ->
                    if (retirado || version != revision) return@addSnapshotListener
                    if (error != null) {
                        escuchaPerfil?.remove()
                        resultado(Result.failure(error))
                    } else if (acceso?.metadata?.isFromCache == true) return@addSnapshotListener
                    else if (acceso == null || !acceso.exists()) {
                        escuchaPerfil?.remove()
                        if (porCorreo) observarAcceso(usuario.uid, false)
                        else resultado(Result.failure(IllegalStateException(
                            "Tu cuenta no tiene un acceso vinculado. Solicita configurar tu acceso y perfil en Firebase.")))
                    } else {
                        try {
                            val perfilID = AccesoCerin.perfilVinculado(acceso.data.orEmpty(), usuario.uid, porCorreo)
                            observarPerfilVinculado(perfilID, version)
                        } catch (fallo: IllegalStateException) {
                            escuchaPerfil?.remove()
                            resultado(Result.failure(fallo))
                        }
                    }
                }
        }
        observarAcceso(AccesoCerin.identificador(correo), true)
        return ListenerRegistration {
            retirado = true
            revision++
            escuchaAcceso?.remove()
            escuchaPerfil?.remove()
        }
    }

    fun observarUnidad(id: String, resultado: (Result<UnidadCerin?>) -> Unit): ListenerRegistration {
        return db.collection("unidades").document(id).addSnapshotListener { documento, error ->
            if (error != null) resultado(Result.failure(error))
            else if (documento == null || !documento.exists()) resultado(Result.success(null))
            else {
                val datos = documento.data.orEmpty()
                resultado(Result.success(UnidadCerin(id, datos.texto("nombre"), datos.texto("tipo"), datos.texto("estado"))))
            }
        }
    }

    /**
     * Páginas ordenadas por fecha. Cada unidad consulta únicamente sus asignaciones.
     * El administrador consulta Ticket. Las reglas de Firestore deben autorizar cada consulta.
     */
    fun cargarHistorial(
        perfil: PerfilUsuario,
        cursor: CursorHistorial = CursorHistorial(),
        resultado: (Result<PaginaHistorial>) -> Unit
    ) {
        if (!perfil.esCentral && (perfil.rol != "unidad" || perfil.unidadId.isNullOrBlank())) {
            resultado(Result.failure(IllegalStateException("Tu cuenta no tiene una unidad vinculada para consultar el historial.")))
            return
        }
        val consultas = linkedMapOf<String, Task<QuerySnapshot>>()
        if (perfil.esCentral && !cursor.propiosTerminados) {
            var consulta: Query = db.collection("Ticket")
            consulta = consulta.orderBy("fecha", Query.Direction.DESCENDING).limit(TAMANO_PAGINA)
            cursor.propios?.let { consulta = consulta.startAfter(it) }
            consultas["propios"] = consulta.get(Source.SERVER)
        }
        val tieneUnidad = !perfil.esCentral && !perfil.unidadId.isNullOrBlank()
        if (tieneUnidad && !cursor.asignacionesTerminadas) {
            var consulta: Query = db.collection("emergencia")
                .whereEqualTo("unidadID", perfil.unidadId)
                .orderBy("fecha", Query.Direction.DESCENDING).limit(TAMANO_PAGINA)
            cursor.asignaciones?.let { consulta = consulta.startAfter(it) }
            consultas["asignaciones"] = consulta.get(Source.SERVER)
        }
        if (consultas.isEmpty()) {
            resultado(Result.success(PaginaHistorial(emptyList(), null)))
            return
        }
        Tasks.whenAllComplete(consultas.values).addOnSuccessListener {
            val error = consultas.values.firstOrNull { !it.isSuccessful }?.exception
            if (error != null) {
                resultado(Result.failure(error))
                return@addOnSuccessListener
            }
            val propios = consultas["propios"]?.result?.documents.orEmpty()
            val documentosAsignacion = consultas["asignaciones"]?.result?.documents.orEmpty()
            val asignaciones = documentosAsignacion.mapNotNull { documento ->
                val datos = documento.data.orEmpty()
                val ticketId = datos.texto("emergenciaID")
                if (ticketId.isBlank() || ticketId.contains('/')) return@mapNotNull null
                AsignacionReporte(documento.id, ticketId, datos.texto("unidadID"),
                    datos.texto("estado"), datos.fecha("fecha"))
            }.groupBy { it.ticketId }.mapValues { (_, registros) ->
                registros.maxByOrNull { it.fecha?.time ?: Long.MIN_VALUE }!!
            }
            val detalle = linkedMapOf<String, Task<DocumentSnapshot>>()
            asignaciones.keys.filter { id -> propios.none { it.id == id } }.forEach { id ->
                detalle[id] = db.collection("Ticket").document(id).get(Source.SERVER)
            }
            Tasks.whenAllComplete(detalle.values).addOnSuccessListener completar@{
                val errorDetalle = detalle.values.firstOrNull { !it.isSuccessful }?.exception
                if (errorDetalle != null) {
                    resultado(Result.failure(errorDetalle))
                    return@completar
                }
                val documentos = propios + detalle.values.map { it.result }
                val reportes = documentos.map { documento ->
                    val asignacion = asignaciones[documento.id]
                    val reporte = ReporteCerin.desde(documento.id, documento.data.orEmpty(), documento.exists())
                    reporte.copy(asignacion = asignacion, fecha = reporte.fecha ?: asignacion?.fecha)
                }
                val finPropios = !perfil.esCentral || cursor.propiosTerminados ||
                    (consultas.containsKey("propios") && propios.size < TAMANO_PAGINA)
                val finAsignaciones = !tieneUnidad || cursor.asignacionesTerminadas ||
                    (consultas.containsKey("asignaciones") && documentosAsignacion.size < TAMANO_PAGINA)
                val siguiente = if (finPropios && finAsignaciones) null else CursorHistorial(
                    propios.lastOrNull() ?: cursor.propios,
                    documentosAsignacion.lastOrNull() ?: cursor.asignaciones,
                    finPropios, finAsignaciones
                )
                resultado(Result.success(PaginaHistorial(reportes, siguiente)))
            }
        }
    }

    // Mismo límite que las reglas y las consultas del cliente web.
    companion object { const val TAMANO_PAGINA = 21L }
}

internal fun mensajeFirestore(error: Throwable): String = when {
    error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
        "No tienes permiso para consultar estos datos. Revisa el acceso de tu cuenta con el administrador."
    error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
        "La consulta necesita un índice de Firestore. Solicita al administrador que revise los índices del historial."
    error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
        "No se pudo conectar con Firestore. Revisa tu conexión e inténtalo de nuevo."
    error is IllegalStateException -> error.message ?: "No se pudo cargar la información."
    else -> "No se pudo cargar la información. Inténtalo de nuevo."
}
