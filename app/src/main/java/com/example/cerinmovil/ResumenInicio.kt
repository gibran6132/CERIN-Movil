package com.example.cerinmovil

data class ResumenInicio(
    val cargados: Int,
    val enCurso: Int,
    val finalizados: Int,
    val prioritarios: Int,
    val reciente: ReporteCerin?,
    val parcial: Boolean
) {
    companion object {
        fun desde(pagina: PaginaHistorial): ResumenInicio {
            val reportes = pagina.reportes.distinctBy { it.documentoId }
            val finalizados = reportes.count { it.terminadoEnHistorial }
            return ResumenInicio(
                reportes.size, reportes.size - finalizados, finalizados,
                reportes.count { normalizar(it.prioridad) in setOf("alta", "muy urgente") },
                reportes.maxByOrNull { it.fecha?.time ?: Long.MIN_VALUE },
                pagina.siguiente != null
            )
        }
    }
}
