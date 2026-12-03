package com.example.cerinmovil

import android.content.Intent
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AsignacionesFirebaseTest {
    private val servidor get() = BuildConfig.SERVIDOR_EMULADORES
    private val proyecto = "demo-cerin"
    private val base get() = FirebaseFirestore.getInstance()
    private val auth get() = FirebaseAuth.getInstance()
    private val repositorio = RepositorioAsignaciones()

    @Test fun unidadAceptaAvanzaFinalizaYConservaHistorial() {
        assumeTrue("Solo se ejecuta contra Firebase Emulator", BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES)
        assertEquals(proyecto, base.app.options.projectId)
        val sufijo = UUID.randomUUID().toString().replace("-", "")
        val usuarioId = "usuario_android_" + sufijo
        val unidadId = "unidad_android_" + sufijo
        val ticketId = "ticket_android_" + sufijo
        val asignacionId = "asignacion_android_" + sufijo
        val correo = "policia-android-" + sufijo + "@cerin.test"
        val clave = UUID.randomUUID().toString() + "aA7"
        val registro = peticion(9099, "POST", "/identitytoolkit.googleapis.com/v1/accounts:signUp?key=pruebas",
            JSONObject().put("email", correo).put("password", clave).put("returnSecureToken", true))
        val uid = registro.getString("localId")
        val ahora = System.currentTimeMillis()
        guardar("usuarios/" + usuarioId, mapOf("nombre" to "Policía de prueba Android", "correo" to correo,
            "rol" to "unidad", "unidadID" to unidadId))
        guardar("accesos/" + uid, mapOf("usuarioID" to usuarioId))
        guardar("unidades/" + unidadId, mapOf("nombre" to "Patrulla Android", "tipo" to "policia",
            "estado" to "reservada", "asignacionActivaID" to asignacionId))
        guardar("Ticket/" + ticketId, mapOf("id" to ticketId, "descripcion" to "Prueba local de atención",
            "estado" to "recibida", "tipo" to "accidente", "prioridad" to "alta",
            "operadorID" to "central_prueba", "fecha" to Date(ahora)))
        guardar("Ticket/" + ticketId + "/unidadesAutorizadas/" + unidadId, mapOf("asignacionID" to asignacionId))
        guardar("emergencia/" + asignacionId, mapOf("emergenciaID" to ticketId, "unidadID" to unidadId,
            "tipoServicio" to "policia", "estado" to "pendiente", "fecha" to Date(ahora),
            "fechaActualizacion" to Date(ahora), "fechaVencimiento" to Date(ahora + 60_000)))
        guardar("Ticket/ajeno_" + sufijo, mapOf("operadorID" to "otro", "descripcion" to "No debe leerse"))
        try {
            Tasks.await(auth.signInWithEmailAndPassword(correo, clave), 20, TimeUnit.SECONDS)
            assertEquals(ticketId, Tasks.await(repositorio.cargarDetalle(ticketId), 20, TimeUnit.SECONDS).reporte.documentoId)
            try {
                Tasks.await(base.collection("Ticket").document("ajeno_" + sufijo).get(Source.SERVER), 10, TimeUnit.SECONDS)
                fail("Una unidad no debe leer tickets ajenos sin ACL")
            } catch (error: java.util.concurrent.ExecutionException) {
                assertTrue(error.cause is com.google.firebase.firestore.FirebaseFirestoreException)
                assertEquals(com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    (error.cause as com.google.firebase.firestore.FirebaseFirestoreException).code)
            }
            val intentos = listOf(
                repositorio.cambiarEstado(asignacionId, unidadId, EstadoAtencion.ACEPTADA),
                repositorio.cambiarEstado(asignacionId, unidadId, EstadoAtencion.ACEPTADA)
            )
            Tasks.await(Tasks.whenAllComplete(intentos), 25, TimeUnit.SECONDS)
            assertEquals("Solo se confirma una aceptación", 1, intentos.count { it.isSuccessful })
            listOf(EstadoAtencion.EN_CAMINO, EstadoAtencion.EN_SITIO, EstadoAtencion.FINALIZADA).forEach {
                Tasks.await(repositorio.cambiarEstado(asignacionId, unidadId, it), 15, TimeUnit.SECONDS)
            }
            val unidad = Tasks.await(base.collection("unidades").document(unidadId).get(Source.SERVER), 10, TimeUnit.SECONDS)
            assertEquals("disponible", unidad.getString("estado"))
            assertNull(unidad.get("asignacionActivaID"))
            val asignacion = Tasks.await(base.collection("emergencia").document(asignacionId).get(Source.SERVER), 10, TimeUnit.SECONDS)
            assertEquals("finalizada", asignacion.getString("estado"))
            assertEquals(uid, asignacion.getString("aceptadaPorUID"))
            assertEquals("recibida", Tasks.await(repositorio.cargarDetalle(ticketId), 10, TimeUnit.SECONDS).reporte.estado)
            val perfil = PerfilUsuario(usuarioId, "Prueba", correo, "unidad", unidadId)
            val terminado = java.util.concurrent.CountDownLatch(1)
            var pagina: Result<PaginaHistorial>? = null
            RepositorioCerin().cargarHistorial(perfil) { pagina = it; terminado.countDown() }
            assertTrue(terminado.await(15, TimeUnit.SECONDS))
            val historial = pagina!!.getOrThrow()
            assertEquals("finalizada", historial.reportes.single { it.documentoId == ticketId }.asignacion?.estado)
            comprobarResumenInicio(ticketId)
            val rechazoId = asignacionId + "_rechazo"
            val ahoraRechazo = System.currentTimeMillis()
            guardar("emergencia/" + rechazoId, mapOf("emergenciaID" to ticketId, "unidadID" to unidadId,
                "tipoServicio" to "policia", "estado" to "pendiente", "fecha" to Date(ahoraRechazo),
                "fechaActualizacion" to Date(ahoraRechazo), "fechaVencimiento" to Date(ahoraRechazo + 60_000)))
            guardar("unidades/" + unidadId, mapOf("nombre" to "Patrulla Android", "tipo" to "policia",
                "estado" to "reservada", "asignacionActivaID" to rechazoId))
            Tasks.await(repositorio.cambiarEstado(rechazoId, unidadId, EstadoAtencion.RECHAZADA), 15, TimeUnit.SECONDS)
            val rechazada = Tasks.await(base.collection("emergencia").document(rechazoId).get(Source.SERVER), 10, TimeUnit.SECONDS)
            assertEquals("rechazada", rechazada.getString("estado"))
            assertFalse(rechazada.contains("aceptadaPorUID"))
            val libre = Tasks.await(base.collection("unidades").document(unidadId).get(Source.SERVER), 10, TimeUnit.SECONDS)
            assertEquals("disponible", libre.getString("estado"))
            assertNull(libre.get("asignacionActivaID"))
            comprobarCierreTurno(unidadId, false, null)
            Tasks.await(auth.signInWithEmailAndPassword(correo, clave), 20, TimeUnit.SECONDS)
            val ocupadaId = asignacionId + "_ocupada"
            guardar("emergencia/" + ocupadaId, mapOf("emergenciaID" to ticketId, "unidadID" to unidadId,
                "tipoServicio" to "policia", "estado" to "aceptada", "fecha" to Date(),
                "fechaActualizacion" to Date(), "fechaVencimiento" to Date(),
                "aceptadaPorUID" to uid))
            guardar("unidades/" + unidadId, mapOf("nombre" to "Patrulla Android", "tipo" to "policia",
                "estado" to "ocupada", "asignacionActivaID" to ocupadaId))
            comprobarCierreTurno(unidadId, true, ocupadaId)
        } finally {
            auth.signOut()
            // Solo se eliminan los documentos creados por esta prueba en demo-cerin.
            listOf("emergencia/" + asignacionId, "emergencia/" + asignacionId + "_rechazo", "emergencia/" + asignacionId + "_ocupada", "Ticket/" + ticketId + "/unidadesAutorizadas/" + unidadId,
                "Ticket/" + ticketId, "Ticket/ajeno_" + sufijo, "unidades/" + unidadId,
                "usuarios/" + usuarioId, "accesos/" + uid).forEach {
                peticion(8080, "DELETE", "/v1/projects/" + proyecto + "/databases/(default)/documents/" + it, null, true)
            }
            peticion(9099, "POST", "/identitytoolkit.googleapis.com/v1/accounts:delete?key=pruebas",
                JSONObject().put("localId", uid), true)
        }
    }

    private fun comprobarResumenInicio(ticketId: String) {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<Principal>(Intent(contexto, Principal::class.java)).use { pantalla ->
            var actividad: Principal? = null
            pantalla.onActivity { actividad = it }
            esperar {
                actividad?.findViewById<TextView>(R.id.tvResumenCargados)?.text?.toString() == "1"
            }
            pantalla.onActivity {
                assertEquals("0", it.findViewById<TextView>(R.id.tvResumenEnCurso).text.toString())
                assertEquals("1", it.findViewById<TextView>(R.id.tvResumenFinalizados).text.toString())
                assertEquals(ticketId, it.findViewById<TextView>(R.id.tvItemId1).text.toString())
                assertEquals("finalizada", it.findViewById<TextView>(R.id.tvItemEstado1).text.toString())
            }
        }
    }

    private fun comprobarCierreTurno(unidadId: String, ocupada: Boolean, asignacionId: String?) {
        val instrumentacion = InstrumentationRegistry.getInstrumentation()
        val contexto = instrumentacion.targetContext
        listOf("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "POST_NOTIFICATIONS").forEach { permiso ->
            instrumentacion.uiAutomation.executeShellCommand(
                "pm grant " + contexto.packageName + " android.permission." + permiso
            ).close()
        }
        ActivityScenario.launch<perfil>(Intent(contexto, perfil::class.java)).use { pantalla ->
            pantalla.onActivity { actividad ->
                ContextCompat.startForegroundService(actividad, Intent(actividad, ServicioUnidad::class.java))
            }
            esperar {
                ServicioUnidad.estado.value?.let {
                    it.activo && it.mensaje == if (ocupada) "Tienes una emergencia asignada."
                        else "En servicio. Esperando solicitudes de la central."
                } == true
            }
            pantalla.onActivity { SesionCerin.cerrar(it) }
            esperar { auth.currentUser == null && ServicioUnidad.estado.value?.activo == false }
            val documento = peticion(8080, "GET", "/v1/projects/" + proyecto +
                "/databases/(default)/documents/unidades/" + unidadId, null, true)
            val campos = documento.getJSONObject("fields")
            assertEquals(if (ocupada) "ocupada" else "fuera_de_servicio",
                campos.getJSONObject("estado").getString("stringValue"))
            if (ocupada) assertEquals(asignacionId, campos.getJSONObject("asignacionActivaID").getString("stringValue"))
            else assertTrue(campos.getJSONObject("asignacionActivaID").has("nullValue"))
        }
    }

    private fun esperar(condicion: () -> Boolean) {
        val limite = android.os.SystemClock.elapsedRealtime() + 15_000
        while (android.os.SystemClock.elapsedRealtime() < limite) {
            var listo = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync { listo = condicion() }
            if (listo) return
            android.os.SystemClock.sleep(100)
        }
        fail("No se completó el cambio de sesión o del servicio a tiempo.")
    }

    private fun guardar(ruta: String, datos: Map<String, Any?>) {
        val campos = JSONObject()
        datos.forEach { (campo, valor) ->
            campos.put(campo, when (valor) {
                null -> JSONObject().put("nullValue", JSONObject.NULL)
                is Date -> JSONObject().put("timestampValue",
                    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.format(valor))
                else -> JSONObject().put("stringValue", valor.toString())
            })
        }
        peticion(8080, "PATCH", "/v1/projects/" + proyecto + "/databases/(default)/documents/" + ruta,
            JSONObject().put("fields", campos), true)
    }

    private fun peticion(puerto: Int, metodo: String, ruta: String, datos: JSONObject?, administrador: Boolean = false): JSONObject {
        check(BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES)
        val conexion = URL("http://" + servidor + ":" + puerto + ruta).openConnection() as HttpURLConnection
        try {
            conexion.requestMethod = metodo
            conexion.connectTimeout = 10_000
            conexion.readTimeout = 10_000
            if (administrador) conexion.setRequestProperty("Authorization", "Bearer owner")
            if (datos != null) {
                conexion.doOutput = true
                conexion.setRequestProperty("Content-Type", "application/json")
                conexion.outputStream.use { it.write(datos.toString().toByteArray(Charsets.UTF_8)) }
            }
            val codigo = conexion.responseCode
            check(codigo in 200..299) { "Falló la preparación/limpieza local: HTTP " + codigo }
            val respuesta = conexion.inputStream.bufferedReader().use { it.readText() }
            return if (respuesta.isBlank()) JSONObject() else JSONObject(respuesta)
        } finally { conexion.disconnect() }
    }
}
