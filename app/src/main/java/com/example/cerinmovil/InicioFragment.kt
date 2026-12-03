package com.example.cerinmovil

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class InicioFragment : Fragment(R.layout.fragment_inicio) {
    private val repositorio = RepositorioCerin()
    private val auth = FirebaseAuth.getInstance()
    private var escuchaPerfil: ListenerRegistration? = null
    private var perfil: PerfilUsuario? = null
    private var version = 0
    private var consulta = 0
    private val sesion = FirebaseAuth.AuthStateListener { actualizar() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.btnMiUnidad).setOnClickListener {
            (requireActivity() as Principal).navegarA(3)
        }
        view.findViewById<View>(R.id.tvVerHistorial).setOnClickListener { abrirHistorial() }
        view.findViewById<View>(R.id.tarjetaResumenReciente).setOnClickListener { abrirHistorial() }
        view.findViewById<View>(R.id.btnActualizarResumen).setOnClickListener { actualizar() }
    }

    override fun onStart() {
        super.onStart()
        auth.addAuthStateListener(sesion)
    }

    override fun onStop() {
        auth.removeAuthStateListener(sesion)
        escuchaPerfil?.remove()
        escuchaPerfil = null
        version++
        consulta++
        super.onStop()
    }

    private fun actualizar() {
        escuchaPerfil?.remove()
        val actual = ++version
        consulta++
        perfil = null
        mostrarEspera(getString(R.string.historial_cargando), true)
        val usuario = auth.currentUser
        if (usuario == null) {
            mostrarEspera(getString(R.string.sesion_requerida), false)
            return
        }
        escuchaPerfil = repositorio.observarPerfil(usuario) { resultado ->
            if (actual != version || view == null) return@observarPerfil
            resultado.onSuccess { datos ->
                if (datos != perfil) {
                    perfil = datos
                    cargarResumen(datos, actual)
                }
            }.onFailure {
                perfil = null
                consulta++
                mostrarEspera(mensajeFirestore(it), false)
            }
        }
    }

    private fun cargarResumen(datos: PerfilUsuario, actual: Int) {
        val paginaActual = ++consulta
        mostrarEspera(getString(R.string.historial_cargando), true)
        repositorio.cargarHistorial(datos) { resultado ->
            if (actual != version || paginaActual != consulta || view == null) return@cargarHistorial
            resultado.onSuccess { pagina ->
                mostrarResumen(ResumenInicio.desde(pagina))
            }.onFailure { mostrarEspera(mensajeFirestore(it), false) }
        }
    }

    private fun mostrarEspera(mensaje: String, cargando: Boolean) {
        val raiz = view ?: return
        listOf(R.id.tvResumenCargados, R.id.tvResumenEnCurso,
            R.id.tvResumenFinalizados, R.id.tvResumenPrioritarios).forEach {
            raiz.findViewById<TextView>(it).setText(R.string.resumen_sin_valor)
        }
        raiz.findViewById<View>(R.id.contenedorReciente).isVisible = false
        raiz.findViewById<View>(R.id.btnActualizarResumen).isEnabled = !cargando
        raiz.findViewById<TextView>(R.id.tvEstadoResumen).text = mensaje
    }

    private fun mostrarResumen(resumen: ResumenInicio) {
        val raiz = view ?: return
        fun texto(id: Int, valor: String) { raiz.findViewById<TextView>(id).text = valor }
        texto(R.id.tvResumenCargados, resumen.cargados.toString())
        texto(R.id.tvResumenEnCurso, resumen.enCurso.toString())
        texto(R.id.tvResumenFinalizados, resumen.finalizados.toString())
        texto(R.id.tvResumenPrioritarios, resumen.prioritarios.toString())
        raiz.findViewById<View>(R.id.btnActualizarResumen).isEnabled = true
        texto(R.id.tvEstadoResumen, getString(when {
            resumen.cargados == 0 -> R.string.historial_vacio
            resumen.parcial -> R.string.resumen_parcial
            else -> R.string.resumen_consulta
        }))
        val reciente = resumen.reciente
        raiz.findViewById<View>(R.id.contenedorReciente).isVisible = reciente != null
        if (reciente != null) {
            texto(R.id.tvItemId1, reciente.folio)
            texto(R.id.tvItemTipo1, datoReporte(requireContext(), reciente.tipo))
            texto(R.id.tvItemUbicacion1, reciente.ubicacion?.let {
                getString(R.string.reporte_coordenadas, it.latitude, it.longitude)
            } ?: getString(R.string.resumen_sin_ubicacion))
            texto(R.id.tvItemEstado1, (reciente.asignacion?.estado ?: reciente.estado).replace('_', ' '))
        }
    }

    private fun abrirHistorial() { (requireActivity() as Principal).navegarA(1) }
}
