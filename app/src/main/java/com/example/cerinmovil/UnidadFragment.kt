package com.example.cerinmovil

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class UnidadFragment : Fragment(R.layout.fragment_unidad) {
    private val repositorio = RepositorioAsignaciones()
    private var escuchaPerfil: ListenerRegistration? = null
    private var escuchaUnidad: ListenerRegistration? = null
    private var unidad: UnidadOperativa? = null
    private var perfilUnidadId: String? = null
    private var revision = 0
    private var guardando = false
    private var inicioPendiente = false
    private var problemaUnidad = "Espera a que termine de cargar tu unidad."
    private val ajustesUbicacion = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (tieneUbicacion()) comprobarGps()
        else mensaje("No se activó el turno: falta el permiso de ubicación.")
    }
    private val ajustesGps = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (gpsEncendido()) solicitarAvisos()
        else mensaje("No se activó el turno: enciende la ubicación del teléfono.")
    }
    private val permisoAvisos = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        activarServicio()
    }
    private val permisoUbicacion = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (tieneUbicacion()) comprobarGps()
        else {
            mensaje("Sin ubicación puedes consultar tus asignaciones, pero no responder a la central con GPS.")
            if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) &&
                !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                AlertDialog.Builder(requireContext()).setTitle("Permiso de ubicación")
                    .setMessage("Puedes habilitar la ubicación en los ajustes de CERIN.")
                    .setNegativeButton("Ahora no", null)
                    .setPositiveButton("Abrir ajustes") { _, _ ->
                        ajustesUbicacion.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", requireContext().packageName, null)))
                    }.show()
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.btnServicioUnidad).setOnClickListener {
            if (ServicioUnidad.estado.value?.activo == true) {
                requireContext().stopService(Intent(requireContext(), ServicioUnidad::class.java))
            } else if (unidad == null) {
                AlertDialog.Builder(requireContext()).setTitle("No se puede activar el turno")
                    .setMessage(problemaUnidad).setPositiveButton("Entendido", null).show()
            } else solicitarUbicacion()
        }
        view.findViewById<View>(R.id.btnVerAtencion).setOnClickListener {
            unidad?.asignacionActivaId?.let { id ->
                startActivity(Intent(requireContext(), AtencionActivity::class.java).putExtra("asignacionID", id))
            }
        }
        ServicioUnidad.estado.observe(viewLifecycleOwner) { estado ->
            view.findViewById<TextView>(R.id.tvEstadoServicio).text = estado.mensaje
            actualizarBotones()
        }
    }

    override fun onStart() {
        super.onStart()
        val usuario = FirebaseAuth.getInstance().currentUser
        if (usuario == null) { mensaje("Inicia sesión para consultar tu unidad."); return }
        val version = ++revision
        escuchaPerfil = RepositorioCerin().observarPerfil(usuario) { resultado ->
            if (version != revision) return@observarPerfil
            resultado.onSuccess { perfil ->
                if (perfil.rol != "unidad" || perfil.unidadId.isNullOrBlank()) {
                    escuchaUnidad?.remove()
                    unidad = null
                    perfilUnidadId = null
                    view?.findViewById<TextView>(R.id.tvNombreUnidad)?.text = "Sin unidad asignada"
                    problemaUnidad = when {
                        perfil.rol.isBlank() -> "Tu perfil no tiene el campo rol. Debe tener rol unidad y un unidadID vinculado para entrar en servicio."
                        perfil.rol != "unidad" -> "Tu perfil tiene el rol «${perfil.rol}». Para entrar en servicio necesitas una cuenta con rol unidad y una unidad vinculada."
                        else -> "Tu cuenta no tiene unidadID. El administrador debe vincularla con un documento de unidades."
                    }
                    view?.findViewById<TextView>(R.id.tvEstadoUnidad)?.text = ""
                    mensaje(problemaUnidad)
                    actualizarBotones()
                } else if (perfilUnidadId != perfil.unidadId || escuchaUnidad == null) {
                    perfilUnidadId = perfil.unidadId
                    escuchaUnidad?.remove()
                    escuchaUnidad = repositorio.observarUnidad(perfil.unidadId) { respuesta ->
                        if (version != revision) return@observarUnidad
                        respuesta.onSuccess { actual ->
                            unidad = actual
                            view?.findViewById<TextView>(R.id.tvNombreUnidad)?.text = actual.nombre
                            view?.findViewById<TextView>(R.id.tvEstadoUnidad)?.text =
                                actual.tipo + " · " + actual.estado.replace('_', ' ')
                            actualizarBotones()
                            mensaje(if (BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES)
                                "Pruebas locales · demo-cerin" else "Los cambios de atención se guardan en Firebase.")
                        }.onFailure {
                            unidad = null
                            problemaUnidad = mensajeFirestore(it)
                            actualizarBotones()
                            mensaje(problemaUnidad)
                        }
                    }
                }
            }.onFailure {
                unidad = null
                problemaUnidad = mensajeFirestore(it)
                actualizarBotones()
                mensaje(problemaUnidad)
            }
        }
    }

    override fun onStop() {
        revision++
        escuchaPerfil?.remove()
        escuchaUnidad?.remove()
        escuchaUnidad = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        continuarInicio()
    }

    private fun actualizarBotones() {
        val vista = view ?: return
        val activo = ServicioUnidad.estado.value?.activo == true
        vista.findViewById<MaterialButton>(R.id.btnServicioUnidad).apply {
            text = when {
                guardando -> "Activando turno…"
                activo -> "Detener ubicación"
                else -> "Entrar en servicio"
            }
            isEnabled = !guardando
        }
        vista.findViewById<View>(R.id.btnVerAtencion).visibility =
            if (unidad?.asignacionActivaId != null) View.VISIBLE else View.GONE
    }

    private fun solicitarUbicacion() {
        if (tieneUbicacion()) { comprobarGps(); return }
        val solicitar = {
            permisoUbicacion.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
            shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            AlertDialog.Builder(requireContext()).setTitle(R.string.unidad_permiso_titulo)
                .setMessage(R.string.unidad_permiso_mensaje).setNegativeButton("Cancelar", null)
                .setPositiveButton("Continuar") { _, _ -> solicitar() }.show()
        } else solicitar()
    }

    private fun tieneUbicacion(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun gpsEncendido(): Boolean =
        LocationManagerCompat.isLocationEnabled(requireContext().getSystemService(LocationManager::class.java))

    private fun comprobarGps() {
        if (gpsEncendido()) { solicitarAvisos(); return }
        AlertDialog.Builder(requireContext()).setTitle("Activa la ubicación")
            .setMessage("Enciende la ubicación del teléfono para entrar en servicio y responder a la central.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Abrir ajustes") { _, _ ->
                ajustesGps.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }.show()
    }

    private fun solicitarAvisos() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            permisoAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
        else activarServicio()
    }

    private fun activarServicio() {
        val actual = unidad ?: return
        if (!tieneUbicacion() || !gpsEncendido()) {
            mensaje("No se activó el turno: revisa el permiso y la ubicación del teléfono.")
            return
        }
        if (guardando) return
        guardando = true
        mensaje("Activando el turno en Firebase…")
        actualizarBotones()
        // Una unidad ocupada puede reanudar la conexión sin liberar su atención.
        if (actual.asignacionActivaId != null) {
            inicioPendiente = true
            continuarInicio()
            return
        }
        repositorio.cambiarDisponibilidad(actual.id, true).addOnSuccessListener {
            inicioPendiente = true
            continuarInicio()
        }.addOnFailureListener {
            guardando = false
            actualizarBotones()
            mensaje(mensajeFirestore(it))
        }
    }

    private fun continuarInicio() {
        // El resultado del permiso o de Firebase puede llegar antes de onResume.
        if (!inicioPendiente || !isAdded || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        inicioPendiente = false
        guardando = false
        if (!tieneUbicacion() || !gpsEncendido()) {
            unidad?.takeIf { it.asignacionActivaId == null }?.let {
                repositorio.cambiarDisponibilidad(it.id, false)
            }
            mensaje("No se activó el turno: revisa el permiso y la ubicación del teléfono.")
            actualizarBotones()
            return
        }
        try {
            ContextCompat.startForegroundService(requireContext(), Intent(requireContext(), ServicioUnidad::class.java))
        } catch (_: RuntimeException) {
            unidad?.takeIf { it.asignacionActivaId == null }?.let {
                repositorio.cambiarDisponibilidad(it.id, false)
            }
            mensaje("No se pudo iniciar el turno. Abre de nuevo esta sección e inténtalo.")
        }
        actualizarBotones()
    }

    private fun mensaje(texto: String) { view?.findViewById<TextView>(R.id.tvMensajeUnidad)?.text = texto }
}
