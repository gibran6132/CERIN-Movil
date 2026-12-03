package com.example.cerinmovil

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class ReportesFragment : Fragment(R.layout.fragment_reportes) {
    private val auth = FirebaseAuth.getInstance()
    private val repositorio = RepositorioCerin()
    private val filas = linkedMapOf<String, ReporteCerin>()
    private var adaptador: ReporteAdapter? = null
    private var perfil: PerfilUsuario? = null
    private var cursor: CursorHistorial? = null
    private var registro: ListenerRegistration? = null
    private var version = 0
    private var perfilVersion = 0
    private var cargando = false
    private var error: String? = null
    private var detalle: BottomSheetDialog? = null
    private val sesion = FirebaseAuth.AuthStateListener { observarPerfil() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adaptador = ReporteAdapter(::mostrarDetalle)
        view.findViewById<RecyclerView>(R.id.recyclerViewRecientes).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = adaptador
        }
        view.findViewById<TextInputEditText>(R.id.edtBuscarReporte).doAfterTextChanged { renderizar() }
        view.findViewById<ChipGroup>(R.id.filtrosHistorial).setOnCheckedStateChangeListener { _, _ -> renderizar() }
        view.findViewById<View>(R.id.btnActualizarHistorial).setOnClickListener { observarPerfil() }
        view.findViewById<View>(R.id.btnMasReportes).setOnClickListener { cargarPagina() }
        renderizar()
    }

    override fun onStart() {
        super.onStart()
        auth.addAuthStateListener(sesion)
    }

    override fun onStop() {
        auth.removeAuthStateListener(sesion)
        registro?.remove()
        registro = null
        version++
        perfilVersion++
        cargando = false
        detalle?.dismiss()
        detalle = null
        super.onStop()
    }

    override fun onDestroyView() {
        view?.findViewById<RecyclerView>(R.id.recyclerViewRecientes)?.adapter = null
        adaptador = null
        super.onDestroyView()
    }

    private fun observarPerfil() {
        registro?.remove()
        version++
        val actual = ++perfilVersion
        perfil = null
        cursor = null
        filas.clear()
        error = null
        cargando = true
        val usuario = auth.currentUser
        if (usuario == null) {
            cargando = false
            error = getString(R.string.sesion_requerida)
            renderizar()
            return
        }
        renderizar()
        registro = repositorio.observarPerfil(usuario) { resultado ->
            if (perfilVersion != actual || view == null) return@observarPerfil
            resultado.fold(
                onSuccess = { datos ->
                    if (datos == perfil) return@fold
                    // Cambiar de unidad o rol invalida páginas y respuestas anteriores.
                    version++
                    perfil = datos
                    cursor = CursorHistorial()
                    filas.clear()
                    cargando = false
                    error = null
                    cargarPagina()
                },
                onFailure = {
                    version++
                    filas.clear()
                    perfil = null
                    cursor = null
                    cargando = false
                    error = mensajeFirestore(it)
                    renderizar()
                }
            )
        }
    }

    private fun cargarPagina() {
        val datos = perfil ?: return
        val siguiente = cursor ?: return
        if (cargando) return
        val actual = version
        cargando = true
        error = null
        renderizar()
        repositorio.cargarHistorial(datos, siguiente) { resultado ->
            if (view == null || version != actual) return@cargarHistorial
            cargando = false
            resultado.fold(
                onSuccess = { pagina ->
                    pagina.reportes.forEach { nuevo ->
                        val previo = filas[nuevo.documentoId]
                        val relacion = listOfNotNull(previo?.asignacion, nuevo.asignacion)
                            .maxByOrNull { it.fecha?.time ?: Long.MIN_VALUE }
                        filas[nuevo.documentoId] = nuevo.copy(asignacion = relacion)
                    }
                    cursor = pagina.siguiente
                },
                onFailure = { error = mensajeFirestore(it) }
            )
            renderizar()
        }
    }

    private fun renderizar() {
        val raiz = view ?: return
        val buscar = raiz.findViewById<TextInputEditText>(R.id.edtBuscarReporte).text?.toString().orEmpty()
        val filtro = raiz.findViewById<ChipGroup>(R.id.filtrosHistorial).checkedChipId
        val visibles = filas.values.filter { reporte ->
            reporte.coincide(buscar) && when (filtro) {
                R.id.filtroEnCurso -> !reporte.terminadoEnHistorial
                R.id.filtroFinalizados -> reporte.terminadoEnHistorial
                else -> true
            }
        }.sortedWith(compareByDescending<ReporteCerin> { it.fecha?.time ?: Long.MIN_VALUE }.thenBy { it.documentoId })
        adaptador?.submitList(visibles)
        raiz.findViewById<TextView>(R.id.tvCantidadReportes).text =
            getString(R.string.historial_cargados, visibles.size, filas.size)
        raiz.findViewById<TextView>(R.id.tvAlcanceHistorial).setText(
            if (perfil?.esCentral == true) R.string.historial_alcance_admin else R.string.historial_alcance_personal
        )
        raiz.findViewById<View>(R.id.progresoHistorial).isVisible = cargando
        raiz.findViewById<View>(R.id.btnActualizarHistorial).isEnabled = !cargando
        raiz.findViewById<View>(R.id.btnMasReportes).apply {
            isVisible = cursor != null && perfil != null
            isEnabled = !cargando
        }
        val mensaje = error ?: when {
            cargando && filas.isEmpty() -> getString(R.string.historial_cargando)
            filas.isEmpty() -> getString(R.string.historial_vacio)
            visibles.isEmpty() -> getString(R.string.historial_sin_coincidencias)
            else -> ""
        }
        raiz.findViewById<TextView>(R.id.tvEstadoHistorial).apply {
            text = mensaje
            isVisible = mensaje.isNotBlank()
        }
    }

    private fun mostrarDetalle(reporte: ReporteCerin) {
        detalle?.dismiss()
        val dialogo = BottomSheetDialog(requireContext())
        val contenido = layoutInflater.inflate(R.layout.detalle_reporte, null)
        fun texto(id: Int, valor: String) { contenido.findViewById<TextView>(id).text = valor }
        texto(R.id.detalleFolio, reporte.folio)
        texto(R.id.detalleDescripcion, if (!reporte.detalleDisponible) getString(R.string.reporte_detalle_faltante)
            else reporte.descripcion.ifBlank { getString(R.string.reporte_sin_descripcion) })
        texto(R.id.detalleEstado, getString(R.string.reporte_estado, datoReporte(requireContext(), reporte.estado)))
        texto(R.id.detallePrioridad, getString(R.string.reporte_prioridad, datoReporte(requireContext(), reporte.prioridad)))
        texto(R.id.detalleTipo, getString(R.string.reporte_tipo, datoReporte(requireContext(), reporte.tipo)))
        texto(R.id.detalleFecha, getString(R.string.reporte_fecha, fechaReporte(requireContext(), reporte.fecha)))
        texto(R.id.detalleOperador, getString(R.string.reporte_operador, datoReporte(requireContext(), reporte.operadorId)))
        texto(R.id.detalleUbicacion, reporte.ubicacion?.let {
            getString(R.string.reporte_coordenadas, it.latitude, it.longitude)
        } ?: getString(R.string.reporte_sin_ubicacion))
        texto(R.id.detalleAsignacion, reporte.asignacion?.let {
            getString(R.string.reporte_asignacion, it.unidadId, datoReporte(requireContext(), it.estado))
        } ?: getString(R.string.reporte_sin_asignacion))
        contenido.findViewById<View>(R.id.btnCerrarDetalle).setOnClickListener { dialogo.dismiss() }
        dialogo.setContentView(contenido)
        dialogo.setOnDismissListener { if (detalle === dialogo) detalle = null }
        detalle = dialogo
        dialogo.show()
    }
}
