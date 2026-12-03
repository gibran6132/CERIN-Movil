package com.example.cerinmovil

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class AtencionActivity : AppCompatActivity() {
    private val repositorio = RepositorioAsignaciones()
    private val tareas = Handler(Looper.getMainLooper())
    private var escuchaPerfil: ListenerRegistration? = null
    private var escuchaAtencion: ListenerRegistration? = null
    private var atencion: AtencionUnidad? = null
    private var detalle: DetalleEmergencia? = null
    private var unidadId: String? = null
    private var modoAlerta = false
    private var guardando = false
    private var revision = 0
    private var ticketCargado: String? = null
    private val vencimiento = Runnable { mostrarEstado() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        prepararPantalla(false)
    }

    override fun onStart() {
        super.onStart()
        val usuario = FirebaseAuth.getInstance().currentUser
        val id = intent.getStringExtra("asignacionID")
        if (usuario == null || id.isNullOrBlank() || id.contains('/')) {
            finish()
            return
        }
        val version = ++revision
        escuchaPerfil = RepositorioCerin().observarPerfil(usuario) { resultado ->
            if (version != revision) return@observarPerfil
            resultado.onSuccess { perfil ->
                if (perfil.rol != "unidad" || perfil.unidadId.isNullOrBlank()) {
                    bloquear("Esta cuenta no está vinculada a una unidad.")
                } else if (unidadId != perfil.unidadId || escuchaAtencion == null) {
                    unidadId = perfil.unidadId
                    escuchaAtencion?.remove()
                    escuchaAtencion = repositorio.observarAtencion(id) { respuesta ->
                        if (version != revision) return@observarAtencion
                        respuesta.onSuccess { actual ->
                            if (actual.unidadId != unidadId) {
                                bloquear("La emergencia pertenece a otra unidad.")
                            } else {
                                atencion = actual
                                mostrarEstado()
                                if (ticketCargado != actual.ticketId) cargarDetalle(actual.ticketId, version)
                            }
                        }.onFailure { bloquear(mensajeFirestore(it)) }
                    }
                }
            }.onFailure { bloquear(mensajeFirestore(it)) }
        }
    }

    override fun onStop() {
        revision++
        escuchaPerfil?.remove()
        escuchaAtencion?.remove()
        escuchaAtencion = null
        tareas.removeCallbacks(vencimiento)
        ticketCargado = null
        detalle = null
        super.onStop()
    }

    private fun prepararPantalla(alerta: Boolean) {
        modoAlerta = alerta
        setContentView(if (alerta) R.layout.alerta_emergencia else R.layout.actividad_atencion)
        val raiz = findViewById<View>(if (alerta) R.id.alertaEmergenciaRoot else R.id.raizAtencion)
        raiz.fitsSystemWindows = false
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { vista, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            vista.setPadding(barras.left, barras.top, barras.right, barras.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(raiz)
        boton().setOnClickListener { confirmarCambio() }
        if (alerta) findViewById<View>(R.id.btnRechazarEmergencia).setOnClickListener {
            confirmarCambio(EstadoAtencion.RECHAZADA)
        }
        if (!alerta) findViewById<View>(R.id.btnAbrirUbicacion).setOnClickListener { abrirMapa() }
    }

    private fun cargarDetalle(id: String, version: Int) {
        if (id.isBlank() || id.contains('/')) {
            bloquear("La asignación no tiene un reporte válido.")
            return
        }
        ticketCargado = id
        detalle = null
        repositorio.cargarDetalle(id).addOnSuccessListener { respuesta ->
            if (version == revision && atencion?.ticketId == id) {
                detalle = respuesta
                mostrarEstado()
            }
        }.addOnFailureListener {
            if (version == revision) {
                ticketCargado = null
                bloquear(mensajeFirestore(it))
            }
        }
    }

    private fun mostrarEstado() {
        val actual = atencion ?: return
        val alerta = actual.estado == EstadoAtencion.PENDIENTE
        if (alerta != modoAlerta) prepararPantalla(alerta)
        val pendienteVigente = !alerta || actual.fechaVencimiento?.after(Date()) == true
        val estado = actual.estado
        texto(if (alerta) R.id.tvAlertaEstadoAsignacion else R.id.tvAtencionEstado,
            estado?.titulo ?: "Estado no reconocido")
        boton().text = estado?.accion ?: "Atención terminada"
        boton().visibility = if (estado?.siguiente() == null) View.GONE else View.VISIBLE
        boton().isEnabled = !guardando && actual.confirmadaPorServidor && pendienteVigente &&
            detalle != null && estado?.siguiente() != null
        if (alerta) findViewById<View>(R.id.btnRechazarEmergencia).isEnabled = boton().isEnabled
        mensaje(when {
            guardando -> "Guardando en Firebase…"
            !actual.confirmadaPorServidor -> "Esperando confirmación de conexión."
            !pendienteVigente -> "El tiempo para aceptar terminó. La central debe reasignar la emergencia."
            detalle == null -> "Consultando los datos de la emergencia…"
            estado?.siguiente() == null -> "Puedes consultar esta atención en el historial."
            else -> "Confirma cada paso cuando tu unidad lo realice."
        })
        detalle?.let { datos ->
            val reporte = datos.reporte
            if (alerta) {
                texto(R.id.tvAlertaFolio, reporte.folio)
                texto(R.id.tvAlertaPrioridad, "Prioridad: " + reporte.prioridad)
                texto(R.id.tvAlertaTipo, reporte.tipo)
                texto(R.id.tvAlertaDescripcion, reporte.descripcion)
                texto(R.id.tvAlertaFecha, reporte.fecha?.let {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale("es", "MX")).format(it)
                } ?: "Sin fecha registrada")
                texto(R.id.tvAlertaUbicacion, datos.direccion.ifBlank { coordenadas(datos) })
                texto(R.id.tvAlertaUnidad, actual.unidadId)
            } else {
                texto(R.id.tvAtencionFolio, reporte.folio)
                texto(R.id.tvAtencionTipo, reporte.tipo)
                texto(R.id.tvAtencionPrioridad, "Prioridad: " + reporte.prioridad)
                texto(R.id.tvAtencionDescripcion, reporte.descripcion)
                texto(R.id.tvAtencionDatos, listOf(
                    "Dirección: " + datos.direccion.ifBlank { "No registrada" },
                    "Referencias: " + datos.referencias.ifBlank { "No registradas" },
                    "Ubicación: " + coordenadas(datos),
                    "Reportante: " + datos.nombreReportante.ifBlank { "No registrado" },
                    "Teléfono: " + datos.telefono.ifBlank { "No registrado" },
                    "Unidad: " + actual.unidadId,
                    "Asignación: " + actual.id
                ).joinToString("\n\n"))
                findViewById<View>(R.id.btnAbrirUbicacion).isEnabled = reporte.ubicacion != null
            }
        }
        tareas.removeCallbacks(vencimiento)
        if (alerta && pendienteVigente) actual.fechaVencimiento?.let {
            tareas.postDelayed(vencimiento, (it.time - System.currentTimeMillis()).coerceAtLeast(1))
        }
    }

    private fun confirmarCambio(destino: EstadoAtencion? = null) {
        val actual = atencion ?: return
        val siguiente = destino ?: actual.estado?.siguiente() ?: return
        if (!boton().isEnabled) return
        AlertDialog.Builder(this)
            .setTitle(if (siguiente == EstadoAtencion.RECHAZADA) "Rechazar emergencia" else actual.estado?.accion ?: siguiente.titulo)
            .setMessage("¿Confirmas este cambio para tu unidad?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar") { _, _ ->
                guardando = true
                mostrarEstado()
                repositorio.cambiarEstado(actual.id, actual.unidadId, siguiente)
                    .addOnCompleteListener(this) { resultado ->
                        guardando = false
                        mostrarEstado()
                        if (!resultado.isSuccessful) mensaje(resultado.exception?.let {
                            if (it is IllegalStateException) it.message else mensajeFirestore(it)
                        } ?: "No se pudo guardar. Inténtalo nuevamente.")
                    }
            }.show()
    }

    private fun abrirMapa() {
        val ubicacion = detalle?.reporte?.ubicacion ?: return
        val uri = Uri.parse("geo:${ubicacion.latitude},${ubicacion.longitude}?q=${ubicacion.latitude},${ubicacion.longitude}")
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: ActivityNotFoundException) { mensaje("No hay una aplicación de mapas instalada.") }
    }

    private fun coordenadas(datos: DetalleEmergencia): String =
        datos.reporte.ubicacion?.let { "${it.latitude}, ${it.longitude}" } ?: "No registrada"

    private fun bloquear(texto: String) {
        escuchaAtencion?.remove()
        escuchaAtencion = null
        unidadId = null
        atencion = null
        detalle = null
        ticketCargado = null
        prepararPantalla(false)
        boton().isEnabled = false
        findViewById<View>(R.id.btnAbrirUbicacion).isEnabled = false
        mensaje(texto)
    }

    private fun texto(id: Int, valor: String) { findViewById<TextView>(id).text = valor }
    private fun mensaje(valor: String) {
        texto(if (modoAlerta) R.id.tvEstadoAceptacion else R.id.tvMensajeAtencion, valor)
    }
    private fun boton(): MaterialButton =
        findViewById(if (modoAlerta) R.id.btnAceptarEmergencia else R.id.btnCambiarEstado)
}
