package com.example.cerinmovil

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.util.UUID

data class EstadoRegistroUnidad(
    val administrador: Boolean = false,
    val trabajando: Boolean = false,
    val mensaje: String = "Comprobando acceso de administrador…",
    val pendiente: Boolean = false,
    val completado: Boolean = false
)

class RegistroUnidadModelo(aplicacion: Application) : AndroidViewModel(aplicacion) {
    private val base = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private var aplicacionAlta: FirebaseApp? = null
    private var cuentaNueva: FirebaseUser? = null
    private var datosPendientes: AltaUnidad? = null
    private var unidadPendiente: String? = null
    private var administradorInicial: String? = null
    private var resultadoIncierto = false
    val estado = MutableLiveData(EstadoRegistroUnidad())
    val unidades = MutableLiveData<List<UnidadCerin>>(emptyList())

    fun comprobarAcceso() {
        if (estado.value?.trabajando == true || estado.value?.pendiente == true) return
        comprobarAdministrador().addOnSuccessListener {
            estado.value = EstadoRegistroUnidad(administrador = true,
                mensaje = "Registra una cuenta por unidad. Su turno empezará fuera de servicio.")
            cargarUnidades()
        }.addOnFailureListener {
            estado.value = EstadoRegistroUnidad(mensaje = mensajeAcceso(it))
        }
    }

    private fun comprobarAdministrador(): Task<Void> {
        val usuario = auth.currentUser
            ?: return Tasks.forException(IllegalStateException("Inicia sesión con una cuenta administradora."))
        return base.collection("accesos").document(usuario.uid).get(Source.SERVER).continueWithTask { acceso ->
            val id = acceso.result.getString("usuarioID")
                ?: throw IllegalStateException("Falta accesos/${usuario.uid} con el campo usuarioID. Vincula primero la cuenta administradora.")
            base.collection("usuarios").document(id).get(Source.SERVER)
        }.continueWith { tarea ->
            val perfil = tarea.result
            val rol = perfil.getString("rol").orEmpty()
            check(rol == "administrador" || !rol.trim().equals("administrador", ignoreCase = true)) {
                "Tu perfil todavía usa el rol \"$rol\". Quien administra Firebase debe cambiarlo a administrador y revisar el vínculo de esta cuenta. Después pulsa Comprobar acceso."
            }
            check(auth.currentUser?.uid == usuario.uid &&
                perfil.getString("correo") == usuario.email &&
                perfil.getString("rol") == "administrador") {
                "Esta ventana solo está disponible para perfiles con rol administrador y acceso vinculado."
            }
            null
        }
    }

    fun cargarUnidades() {
        if (estado.value?.administrador != true) return
        comprobarAdministrador().continueWithTask {
            it.result
            base.collection("unidades").orderBy("nombre").limit(50).get(Source.SERVER)
        }.addOnSuccessListener { documentos ->
            unidades.value = documentos.map {
                UnidadCerin(it.id, it.getString("nombre").orEmpty(),
                    it.getString("tipo").orEmpty(), it.getString("estado").orEmpty())
            }
        }.addOnFailureListener {
            estado.value = (estado.value ?: EstadoRegistroUnidad()).copy(
                mensaje = "No se pudo consultar la lista. Revisa las reglas y el vínculo del administrador.")
        }
    }

    fun registrar(datos: AltaUnidad, clave: String, confirmacion: String) {
        if (estado.value?.trabajando == true || estado.value?.pendiente == true) return
        try { datos.validar(); datos.validarClave(clave, confirmacion) }
        catch (error: IllegalArgumentException) {
            estado.value = (estado.value ?: EstadoRegistroUnidad()).copy(mensaje = error.message.orEmpty())
            return
        }
        estado.value = EstadoRegistroUnidad(administrador = true, trabajando = true,
            mensaje = "Comprobando permisos e iniciando registro…")
        comprobarAdministrador().continueWithTask {
            it.result
            administradorInicial = auth.currentUser!!.uid
            resultadoIncierto = false
            datosPendientes = datos
            val contador = base.collection("contadoresUnidades").document(datos.tipo)
            // Se reserva el consecutivo con permisos de administrador antes de crear Auth.
            base.runTransaction { transaccion ->
                val anterior = transaccion.get(contador)
                val ultimo = if (anterior.exists()) anterior.getLong("ultimoNumero")
                    ?: error("El contador de unidades no tiene un número válido.") else 0L
                check(ultimo in 0..999998L) { "Revisa el contador de unidades con el administrador." }
                val numero = ultimo + 1
                val id = AltaUnidad.identificador(datos.tipo, numero)
                val alta = base.collection("altasUnidades").document(id)
                val unidad = base.collection("unidades").document(id)
                val existeAlta = transaccion.get(alta).exists()
                val existeUnidad = transaccion.get(unidad).exists()
                check(!existeAlta && !existeUnidad) {
                    "El consecutivo $id ya está ocupado. Revisa el contador antes de registrar."
                }
                transaccion.set(contador, mapOf("ultimoNumero" to numero, "ultimoId" to id))
                transaccion.set(alta, mapOf(
                    "nombre" to datos.nombre, "correo" to datos.correo,
                    "nombreUnidad" to id, "tipo" to datos.tipo,
                    "creadoPorUID" to administradorInicial,
                    "fecha" to FieldValue.serverTimestamp(), "estado" to "pendiente"
                ))
                id
            }
        }.addOnSuccessListener { id ->
            unidadPendiente = id
            crearCuenta(datos, clave)
        }.addOnFailureListener {
            estado.value = EstadoRegistroUnidad(administrador = true,
                mensaje = "No se inició el alta ni se creó una cuenta. Comprueba el rol administrador, accesos y las reglas de altasUnidades y contadoresUnidades. " + mensajeError(it))
        }
    }

    private fun crearCuenta(datos: AltaUnidad, clave: String) {
        if (auth.currentUser?.uid != administradorInicial) {
            estado.value = EstadoRegistroUnidad(mensaje = "La sesión cambió. Inicia de nuevo el registro.")
            return
        }
        val nuevaApp = FirebaseApp.initializeApp(getApplication(),
            FirebaseApp.getInstance().options, "alta-unidad-" + UUID.randomUUID())
        aplicacionAlta = nuevaApp
        val otraSesion = FirebaseAuth.getInstance(nuevaApp)
        // La sesión principal conserva al administrador; la cuenta nueva usa otra instancia.
        if (BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES)
            otraSesion.useEmulator(BuildConfig.SERVIDOR_EMULADORES, 9099)
        otraSesion.createUserWithEmailAndPassword(datos.correo, clave)
            .addOnSuccessListener {
                cuentaNueva = it.user
                guardarVinculos()
            }.addOnFailureListener {
                cerrarSesionAuxiliar()
                estado.value = EstadoRegistroUnidad(administrador = true,
                    mensaje = "No se creó la cuenta. " + mensajeError(it))
            }
    }

    fun reintentarVinculos() {
        if (estado.value?.trabajando == true || cuentaNueva == null) return
        guardarVinculos()
    }

    private fun guardarVinculos() {
        val cuenta = cuentaNueva ?: return
        val datos = datosPendientes ?: return
        val unidadId = unidadPendiente ?: return
        estado.value = EstadoRegistroUnidad(administrador = true, trabajando = true,
            pendiente = true, mensaje = "Guardando unidad, perfil y acceso…")
        comprobarAdministrador().continueWithTask {
            it.result
            check(auth.currentUser?.uid == administradorInicial) { "La sesión administradora cambió." }
            val alta = base.collection("altasUnidades").document(unidadId)
            base.runTransaction { transaccion ->
                val registro = transaccion.get(alta)
                if (registro.getString("estado") == "completada") {
                    check(registro.getString("uid") == cuenta.uid) { "El registro pertenece a otra cuenta." }
                } else {
                    val perfil = base.collection("usuarios").document(cuenta.uid)
                    val acceso = base.collection("accesos").document(cuenta.uid)
                    val unidad = base.collection("unidades").document(unidadId)
                    check(!transaccion.get(perfil).exists() &&
                        !transaccion.get(acceso).exists() && !transaccion.get(unidad).exists()) {
                        "Ya hay un registro con estos identificadores. Revisa el alta antes de continuar."
                    }
                    transaccion.set(perfil, mapOf("nombre" to datos.nombre,
                        "correo" to datos.correo, "rol" to "unidad", "unidadID" to unidadId))
                    transaccion.set(acceso, mapOf("usuarioID" to cuenta.uid))
                    transaccion.set(unidad, mapOf("nombre" to unidadId,
                        "tipo" to datos.tipo, "estado" to "fuera_de_servicio", "asignacionActivaID" to null))
                    transaccion.update(alta, mapOf("estado" to "completada", "uid" to cuenta.uid))
                }
                null
            }
        }.addOnSuccessListener {
            cerrarSesionAuxiliar()
            cuentaNueva = null
            datosPendientes = null
            unidadPendiente = null
            estado.value = EstadoRegistroUnidad(administrador = true, completado = true,
                mensaje = "Unidad $unidadId y cuenta registradas. Ya puede iniciar sesión y entrar en servicio.")
            cargarUnidades()
        }.addOnFailureListener { fallo ->
            if (!resultadoIncierto && fallo is FirebaseFirestoreException && fallo.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                // Un rechazo explícito no guardó la transacción; se retira la cuenta recién creada.
                cuenta.delete().addOnSuccessListener {
                    cerrarSesionAuxiliar()
                    cuentaNueva = null
                    estado.value = EstadoRegistroUnidad(administrador = true,
                        mensaje = "Firebase rechazó los vínculos. Se retiró la cuenta nueva; revisa las reglas antes de repetir.")
                }.addOnFailureListener {
                    informarPendiente(cuenta.uid, unidadId)
                }
            } else {
                resultadoIncierto = true
                informarPendiente(cuenta.uid, unidadId)
            }
        }
    }

    private fun informarPendiente(uid: String, unidadId: String) {
        estado.value = EstadoRegistroUnidad(administrador = true, pendiente = true,
            mensaje = "La cuenta de Auth existe, pero falta confirmar los vínculos. Reintenta sin crear otra cuenta. UID: $uid · Registro: $unidadId")
    }

    private fun cerrarSesionAuxiliar() {
        aplicacionAlta?.let { FirebaseAuth.getInstance(it).signOut(); it.delete() }
        aplicacionAlta = null
    }

    private fun mensajeAcceso(error: Exception): String {
        var causa: Throwable = error
        repeat(5) { causa.cause?.let { causa = it } }
        return when (val fallo = causa) {
            is FirebaseFirestoreException ->
                if (fallo.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                    "Firebase no permite comprobar tu acceso de administrador. Revisa las reglas publicadas y el vínculo de esta cuenta con quien administra CERIN."
                else mensajeFirestore(fallo)
            else -> fallo.message ?: "No se pudo comprobar el acceso de administrador."
        }
    }

    private fun mensajeError(error: Exception): String = when (error) {
        is FirebaseAuthException -> when (error.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Ese correo ya existe en Auth. No se modificó esa cuenta."
            "ERROR_WEAK_PASSWORD" -> "La contraseña no cumple la política de Firebase."
            "ERROR_INVALID_EMAIL" -> "El correo no es válido."
            else -> "Authentication rechazó el registro. Revisa la conexión y el proveedor correo/contraseña."
        }
        is FirebaseFirestoreException -> mensajeFirestore(error)
        else -> error.message ?: "No se pudo completar la operación."
    }

    override fun onCleared() {
        // Una interrupción entre Auth y Firestore requiere revisar el registro pendiente.
        cerrarSesionAuxiliar()
        super.onCleared()
    }
}
