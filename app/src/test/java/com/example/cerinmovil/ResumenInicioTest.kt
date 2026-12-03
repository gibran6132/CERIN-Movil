package com.example.cerinmovil

import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class ResumenInicioTest {
    @Test fun unaAtencionFinalizadaNoDependeDelEstadoGlobalDelTicket() {
        val reporte = ReporteCerin.desde("ticket", mapOf("estado" to "recibida")).copy(
            asignacion = AsignacionReporte("asignacion", "ticket", "unidad", "finalizada", Date())
        )
        val resumen = ResumenInicio.desde(PaginaHistorial(listOf(reporte), null))
        assertEquals(1, resumen.finalizados)
        assertEquals(0, resumen.enCurso)
        assertFalse(resumen.parcial)
    }

    @Test fun unaPaginaParcialNoDuplicaReportesNiInventaTotales() {
        val anterior = ReporteCerin.desde("anterior", mapOf("prioridad" to "alta")).copy(fecha = Date(100))
        val reciente = ReporteCerin.desde("reciente", mapOf("prioridad" to "MUY URGENTE")).copy(fecha = Date(200))
        val resumen = ResumenInicio.desde(PaginaHistorial(
            listOf(anterior, reciente, anterior), CursorHistorial()
        ))
        assertEquals(2, resumen.cargados)
        assertEquals(2, resumen.prioritarios)
        assertEquals("reciente", resumen.reciente?.documentoId)
        assertTrue(resumen.parcial)
    }

    @Test fun sinReportesNoHayUnaEmergenciaDeEjemplo() {
        val resumen = ResumenInicio.desde(PaginaHistorial(emptyList(), null))
        assertEquals(0, resumen.cargados)
        assertEquals(0, resumen.enCurso)
        assertEquals(0, resumen.finalizados)
        assertEquals(0, resumen.prioritarios)
        assertNull(resumen.reciente)
    }
}
