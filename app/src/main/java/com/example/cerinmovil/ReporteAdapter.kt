package com.example.cerinmovil

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class ReporteAdapter(private val abrir: (ReporteCerin) -> Unit) :
    ListAdapter<ReporteCerin, ReporteAdapter.Fila>(Diferencias) {
    class Fila(val raiz: View) : RecyclerView.ViewHolder(raiz) {
        fun texto(id: Int, valor: String) { raiz.findViewById<TextView>(id).text = valor }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Fila(LayoutInflater.from(parent.context).inflate(R.layout.item_reporte, parent, false))

    override fun onBindViewHolder(holder: Fila, position: Int) {
        val reporte = getItem(position)
        val contexto = holder.raiz.context
        holder.texto(R.id.tvReporteFolio, reporte.folio)
        holder.texto(R.id.tvReporteDescripcion, when {
            !reporte.detalleDisponible -> contexto.getString(R.string.reporte_detalle_faltante)
            reporte.descripcion.isBlank() -> contexto.getString(R.string.reporte_sin_descripcion)
            else -> reporte.descripcion
        })
        holder.texto(R.id.tvReporteFecha, fechaReporte(contexto, reporte.fecha))
        holder.texto(R.id.tvReporteEstado, contexto.getString(R.string.reporte_estado, datoReporte(contexto, reporte.estado)))
        holder.texto(R.id.tvReportePrioridad, contexto.getString(R.string.reporte_prioridad, datoReporte(contexto, reporte.prioridad)))
        holder.raiz.findViewById<TextView>(R.id.tvReportePrioridad).setTextColor(ContextCompat.getColor(
            contexto, if (normalizar(reporte.prioridad) == "alta") R.color.cerin_error else R.color.cerin_secondary
        ))
        val asignacion = reporte.asignacion
        holder.raiz.findViewById<TextView>(R.id.tvReporteAsignacion).apply {
            isVisible = asignacion != null
            text = asignacion?.let { contexto.getString(R.string.reporte_asignacion, it.unidadId, datoReporte(contexto, it.estado)) }.orEmpty()
        }
        holder.raiz.setOnClickListener { abrir(reporte) }
    }

    private object Diferencias : DiffUtil.ItemCallback<ReporteCerin>() {
        override fun areItemsTheSame(oldItem: ReporteCerin, newItem: ReporteCerin) =
            oldItem.documentoId == newItem.documentoId
        override fun areContentsTheSame(oldItem: ReporteCerin, newItem: ReporteCerin) = oldItem == newItem
    }
}

internal fun datoReporte(contexto: Context, valor: String) =
    valor.ifBlank { contexto.getString(R.string.dato_sin_registrar) }

internal fun fechaReporte(contexto: Context, fecha: Date?): String = fecha?.let {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale("es", "MX")).format(it)
} ?: contexto.getString(R.string.reporte_sin_fecha)
