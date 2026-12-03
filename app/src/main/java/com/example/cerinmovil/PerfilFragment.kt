package com.example.cerinmovil

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class PerfilFragment : Fragment(R.layout.fragment_perfil) {
    private val auth = FirebaseAuth.getInstance()
    private val repositorio = RepositorioCerin()
    private var perfilRegistro: ListenerRegistration? = null
    private var unidadRegistro: ListenerRegistration? = null
    private var version = 0
    private var unidadVersion = 0
    private val sesion = FirebaseAuth.AuthStateListener { cargar() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.fabBack).apply {
            isVisible = activity is perfil
            setOnClickListener { requireActivity().finish() }
        }
        view.findViewById<View>(R.id.btnCerrarSesion).setOnClickListener {
            SesionCerin.confirmarCierre(requireActivity())
        }
        view.findViewById<View>(R.id.btnReintentarPerfil).setOnClickListener { cargar() }
    }

    override fun onStart() {
        super.onStart()
        auth.addAuthStateListener(sesion)
    }

    override fun onStop() {
        auth.removeAuthStateListener(sesion)
        detener()
        super.onStop()
    }

    private fun detener() {
        version++
        perfilRegistro?.remove()
        unidadRegistro?.remove()
        perfilRegistro = null
        unidadRegistro = null
    }

    private fun cargar() {
        detener()
        val raiz = view ?: return
        val actual = version
        listOf(R.id.etNombre, R.id.etCorreo, R.id.etRol, R.id.etUnidadId).forEach {
            raiz.findViewById<TextView>(it).setText(R.string.dato_sin_registrar)
        }
        raiz.findViewById<TextView>(R.id.tvUid).text = ""
        raiz.findViewById<View>(R.id.tvUnidadEstado).isVisible = false
        raiz.findViewById<View>(R.id.btnReintentarPerfil).isVisible = false
        val usuario = auth.currentUser
        raiz.findViewById<View>(R.id.progresoPerfil).isVisible = usuario != null
        raiz.findViewById<TextView>(R.id.tvEstadoPerfil).apply {
            isVisible = true
            setText(if (usuario == null) R.string.sesion_requerida else R.string.cargando_perfil)
        }
        if (usuario == null) return
        raiz.findViewById<TextView>(R.id.etCorreo).text = usuario.email.orEmpty()
        perfilRegistro = repositorio.observarPerfil(usuario) { resultado ->
            if (view !== raiz || version != actual) return@observarPerfil
            raiz.findViewById<View>(R.id.progresoPerfil).isVisible = false
            resultado.fold(
                onSuccess = { datos ->
                    raiz.findViewById<TextView>(R.id.etNombre).text = valor(datos.nombre)
                    raiz.findViewById<TextView>(R.id.etCorreo).text = valor(datos.correo)
                    raiz.findViewById<TextView>(R.id.etRol).text = valor(datos.rol)
                    raiz.findViewById<TextView>(R.id.tvUid).text = getString(R.string.perfil_identificador, datos.documentoId)
                    raiz.findViewById<View>(R.id.tvEstadoPerfil).isVisible = false
                    raiz.findViewById<View>(R.id.btnReintentarPerfil).isVisible = false
                    unidadRegistro?.remove()
                    val unidadActual = ++unidadVersion
                    raiz.findViewById<View>(R.id.tvUnidadEstado).isVisible = false
                    val unidad = datos.unidadId
                    if (unidad == null) {
                        raiz.findViewById<TextView>(R.id.etUnidadId).setText(R.string.perfil_sin_unidad)
                    } else {
                        raiz.findViewById<TextView>(R.id.etUnidadId).text = unidad
                        raiz.findViewById<TextView>(R.id.tvUnidadEstado).apply {
                            isVisible = true
                            setText(R.string.cargando_unidad)
                        }
                        unidadRegistro = repositorio.observarUnidad(unidad) unidad@{ respuesta ->
                            if (view !== raiz || version != actual || unidadVersion != unidadActual) return@unidad
                            respuesta.fold(
                                onSuccess = { detalle ->
                                    raiz.findViewById<TextView>(R.id.etUnidadId).text = when {
                                        detalle == null -> getString(R.string.perfil_unidad_faltante, unidad)
                                        detalle.nombre.isBlank() -> unidad
                                        else -> getString(R.string.perfil_unidad_detalle, detalle.nombre, unidad)
                                    }
                                    raiz.findViewById<TextView>(R.id.tvUnidadEstado).apply {
                                        text = detalle?.let { listOf(it.tipo, it.estado).filter(String::isNotBlank).joinToString(" · ") }.orEmpty()
                                        isVisible = text.isNotBlank()
                                    }
                                },
                                onFailure = {
                                    raiz.findViewById<TextView>(R.id.tvUnidadEstado).text =
                                        getString(R.string.perfil_unidad_error, unidad)
                                    raiz.findViewById<View>(R.id.btnReintentarPerfil).isVisible = true
                                }
                            )
                        }
                    }
                },
                onFailure = { error ->
                    unidadRegistro?.remove()
                    listOf(R.id.etNombre, R.id.etRol, R.id.etUnidadId).forEach {
                        raiz.findViewById<TextView>(it).setText(R.string.dato_sin_registrar)
                    }
                    raiz.findViewById<TextView>(R.id.tvUid).text = ""
                    raiz.findViewById<View>(R.id.tvUnidadEstado).isVisible = false
                    raiz.findViewById<TextView>(R.id.tvEstadoPerfil).apply {
                        isVisible = true
                        text = mensajeFirestore(error)
                    }
                    raiz.findViewById<View>(R.id.btnReintentarPerfil).isVisible = true
                }
            )
        }
    }

    private fun valor(texto: String) = texto.ifBlank { getString(R.string.dato_sin_registrar) }
}
