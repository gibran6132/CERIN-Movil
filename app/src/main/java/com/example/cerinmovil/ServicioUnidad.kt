package com.example.cerinmovil

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import java.lang.ref.WeakReference

data class EstadoServicio(val activo: Boolean, val mensaje: String)

class ServicioUnidad : Service() {
    private val repositorio = RepositorioAsignaciones()
    private val auth = FirebaseAuth.getInstance()
    private val tareas = Handler(Looper.getMainLooper())
    private lateinit var ubicaciones: LocationManager
    private var perfil: ListenerRegistration? = null
    private var unidad: ListenerRegistration? = null
    private var solicitudes: ListenerRegistration? = null
    private var unidadActual: UnidadOperativa? = null
    private var uidInicial: String? = null
    private var unidadVinculadaId: String? = null
    private var solicitudActual: String? = null
    private var ultimaAsignacion: String? = null
    private var iniciado = false
    private var buscando = false
    private var destruido = false
    private var cerrandoSesion = false
    private val sesion = FirebaseAuth.AuthStateListener {
        if (it.currentUser?.uid != uidInicial) stopSelf()
    }
    private val finBusqueda = Runnable {
        detenerBusqueda()
        informar("No se obtuvo una ubicación precisa. Revisa el GPS y espera una nueva solicitud.")
    }
    private val recibirUbicacion = object : LocationListener {
        override fun onLocationChanged(ubicacion: Location) {
            val actual = unidadActual ?: return
            val antiguedad = (android.os.SystemClock.elapsedRealtimeNanos() - ubicacion.elapsedRealtimeNanos) / 1_000_000
            if (!buscando || antiguedad !in 0..120_000 || !ubicacion.hasAccuracy() ||
                ubicacion.accuracy !in 0f..100f || actual.estado != "disponible") return
            detenerBusqueda()
            try {
                repositorio.publicarUbicacion(actual.id, ubicacion.latitude, ubicacion.longitude,
                    ubicacion.accuracy, ubicacion.time)
                    .addOnSuccessListener { informar("Ubicación enviada a la central.") }
                    .addOnFailureListener { informar(mensajeFirestore(it)) }
            } catch (_: IllegalArgumentException) {
                informar("La ubicación no es reciente o no tiene precisión suficiente.")
            }
        }
        override fun onProviderDisabled(proveedor: String) {
            informar("Activa la ubicación del teléfono para responder a la central.")
        }
        @Deprecated("Compatibilidad con Android anterior")
        override fun onStatusChanged(proveedor: String?, estado: Int, extras: android.os.Bundle?) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        instancia = WeakReference(this)
        ubicaciones = getSystemService(LocationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val avisos = getSystemService(NotificationManager::class.java)
            avisos.createNotificationChannel(NotificationChannel("turno_unidad", "Unidad en servicio", NotificationManager.IMPORTANCE_LOW))
            avisos.createNotificationChannel(NotificationChannel("asignaciones", "Asignaciones de emergencias", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!tieneUbicacion() || auth.currentUser == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (iniciado) return START_NOT_STICKY
        try {
            ServiceCompat.startForeground(this, 101, notificacionTurno(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }
        iniciado = true
        uidInicial = auth.currentUser?.uid
        estado.value = EstadoServicio(true, "Conectando con la central…")
        auth.addAuthStateListener(sesion)
        val usuario = auth.currentUser ?: return START_NOT_STICKY
        perfil = RepositorioCerin().observarPerfil(usuario) { respuesta ->
            if (destruido || cerrandoSesion) return@observarPerfil
            respuesta.onSuccess { datos ->
                if (datos.rol != "unidad" || datos.unidadId.isNullOrBlank()) stopSelf()
                else if (unidadVinculadaId != datos.unidadId) {
                    unidadVinculadaId = datos.unidadId
                    detenerBusqueda()
                    solicitudActual = null
                    unidadActual = null
                    unidad?.remove()
                    solicitudes?.remove()
                    unidad = repositorio.observarUnidad(datos.unidadId) { resultado ->
                        if (destruido || cerrandoSesion || unidadVinculadaId != datos.unidadId) return@observarUnidad
                        resultado.onSuccess { nueva ->
                            val primeraLectura = unidadActual == null
                            val cambioTipo = nueva.tipo != unidadActual?.tipo
                            unidadActual = nueva
                            if (cambioTipo || solicitudes == null) escucharSolicitudes(nueva.tipo)
                            if (primeraLectura && nueva.asignacionActivaId == null)
                                informar("En servicio. Esperando solicitudes de la central.")
                            if (nueva.asignacionActivaId != ultimaAsignacion) {
                                ultimaAsignacion = nueva.asignacionActivaId
                                if (nueva.asignacionActivaId != null) avisarAsignacion(nueva.asignacionActivaId)
                                else {
                                    getSystemService(NotificationManager::class.java).cancel(102)
                                    informar("En servicio. Esperando solicitudes de la central.")
                                }
                            }
                        }.onFailure { informar(mensajeFirestore(it)) }
                    }
                }
            }.onFailure { informar(mensajeFirestore(it)) }
        }
        return START_NOT_STICKY
    }

    private fun escucharSolicitudes(tipo: String) {
        solicitudes?.remove()
        if (tipo !in setOf("policia", "ambulancia", "bomberos")) {
            informar("La unidad no tiene un servicio válido.")
            return
        }
        solicitudes = repositorio.observarSolicitud(tipo, { id ->
            if (id != solicitudActual && unidadActual?.estado == "disponible") {
                solicitudActual = id
                buscarUbicacion()
            }
        }, { informar(mensajeFirestore(it)) })
    }

    private fun buscarUbicacion() {
        detenerBusqueda()
        if (!tieneUbicacion()) {
            informar("Se retiró el permiso de ubicación. Vuelve a activar el turno.")
            stopSelf()
            return
        }
        buscando = true
        informar("La central solicita ubicación de las unidades de tu servicio…")
        try {
            val proveedores = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { ubicaciones.isProviderEnabled(it) }
            if (proveedores.isEmpty()) {
                buscando = false
                informar("Activa el GPS para compartir tu ubicación.")
                return
            }
            proveedores.forEach {
                ubicaciones.requestLocationUpdates(it, 1000L, 0f, recibirUbicacion, Looper.getMainLooper())
            }
            tareas.postDelayed(finBusqueda, 20_000)
        } catch (_: SecurityException) {
            detenerBusqueda()
            informar("No hay permiso para consultar la ubicación.")
        } catch (_: IllegalArgumentException) {
            detenerBusqueda()
            informar("Este dispositivo no ofrece el proveedor de ubicación solicitado.")
        }
    }

    private fun detenerBusqueda() {
        tareas.removeCallbacks(finBusqueda)
        buscando = false
        if (::ubicaciones.isInitialized) {
            try { ubicaciones.removeUpdates(recibirUbicacion) } catch (_: SecurityException) { /* Permiso retirado. */ }
        }
    }

    private fun tieneUbicacion(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun notificacionTurno(): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, Principal::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "turno_unidad")
            .setSmallIcon(R.drawable.ic_ubicacion_emergencia)
            .setContentTitle(getString(R.string.unidad_notificacion_titulo))
            .setContentText(getString(R.string.unidad_notificacion_texto))
            .setContentIntent(abrir).setOngoing(true).build()
    }

    private fun avisarAsignacion(id: String) {
        val abrir = PendingIntent.getActivity(this, 1,
            Intent(this, AtencionActivity::class.java).putExtra("asignacionID", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val aviso = NotificationCompat.Builder(this, "asignaciones")
            .setSmallIcon(R.drawable.ic_alerta_emergencia)
            .setContentTitle("Nueva emergencia asignada")
            .setContentText("Abre CERIN para revisar y aceptar la emergencia.")
            .setContentIntent(abrir).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            getSystemService(NotificationManager::class.java).notify(102, aviso)
        }
        informar("Tienes una emergencia asignada.")
    }

    private fun informar(mensaje: String) {
        if (!destruido) estado.value = EstadoServicio(true, mensaje)
    }

    private fun prepararCierreSesion(alTerminar: () -> Unit) {
        cerrandoSesion = true
        detenerBusqueda()
        val actual = unidadActual
        // Detener ubicación no debe liberar una emergencia que siga en atención.
        val cambio = if (actual != null && actual.asignacionActivaId == null &&
            auth.currentUser?.uid == uidInicial) repositorio.cambiarDisponibilidad(actual.id, false) else null
        stopSelf()
        if (cambio == null) {
            alTerminar()
            return
        }
        val espera = Handler(Looper.getMainLooper())
        var terminado = false
        val terminar = Runnable {
            if (!terminado) {
                terminado = true
                alTerminar()
            }
        }
        // Si no hay red, se permite salir localmente; la ubicación vencerá en la central.
        espera.postDelayed(terminar, 2500)
        cambio.addOnCompleteListener {
            espera.removeCallbacks(terminar)
            terminar.run()
        }
    }

    override fun onDestroy() {
        destruido = true
        detenerBusqueda()
        perfil?.remove()
        unidad?.remove()
        solicitudes?.remove()
        auth.removeAuthStateListener(sesion)
        val actual = unidadActual
        if (!cerrandoSesion && actual != null && actual.asignacionActivaId == null && auth.currentUser?.uid == uidInicial)
            repositorio.cambiarDisponibilidad(actual.id, false)
        estado.value = EstadoServicio(false, "Ubicación detenida")
        getSystemService(NotificationManager::class.java).cancel(102)
        if (instancia.get() === this) instancia.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private var instancia = WeakReference<ServicioUnidad>(null)

        fun detenerAntesDeSalir(alTerminar: () -> Unit) {
            val servicio = instancia.get()
            if (servicio == null) alTerminar()
            else servicio.prepararCierreSesion(alTerminar)
        }

        val estado = MutableLiveData(EstadoServicio(false, "Ubicación detenida"))
    }
}
