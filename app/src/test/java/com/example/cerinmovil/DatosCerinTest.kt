package com.example.cerinmovil

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint
import org.junit.Assert.*
import org.junit.Test

class DatosCerinTest {
    @Test fun perfilRespetaDocumentoYUnidadNula() {
        val perfil = PerfilUsuario.desde("usuario_prueba", mapOf(
            "nombre" to "Personal de prueba", "correo" to "personal@example.test",
            "rol" to "administrador", "unidadID" to null
        ))
        assertEquals("usuario_prueba", perfil.documentoId)
        assertNull(perfil.unidadId)
        assertTrue(perfil.esAdministrador)
    }

    @Test fun losRolesDebenCoincidirConElContrato() {
        val datos = mapOf<String, Any?>("rol" to "Administrador")
        assertFalse(PerfilUsuario.desde("prueba", datos).esCentral)
        assertTrue(PerfilUsuario.desde("operador", mapOf("rol" to "operador")).esCentral)
        assertFalse(PerfilUsuario.desde("unidad", mapOf("rol" to "unidad")).esCentral)
    }

    @Test fun camposAusentesNoInventanIdentidadNiRol() {
        val perfil = PerfilUsuario.desde("sin_datos", emptyMap())
        assertEquals("", perfil.nombre)
        assertEquals("", perfil.correo)
        assertEquals("", perfil.rol)
        assertFalse(perfil.esAdministrador)
        assertNull(perfil.unidadId)
    }

    @Test fun ticketConservaTimestampCoordenadasYFolioSeparadoDelDocumento() {
        val fecha = Timestamp(1234567890L, 0)
        val ubicacion = GeoPoint(19.6018, -99.0507)
        val reporte = ReporteCerin.desde("emergencia_prueba", mapOf(
            "id" to "EMG-PRUEBA", "fecha" to fecha, "ubicacion" to ubicacion,
            "estado" to "recibida", "descripcion" to "Accidente de tránsito"
        ))
        assertEquals("emergencia_prueba", reporte.documentoId)
        assertEquals("EMG-PRUEBA", reporte.folio)
        assertEquals(fecha.toDate(), reporte.fecha)
        assertEquals(ubicacion, reporte.ubicacion)
        assertFalse(reporte.cerrado)
        assertTrue(reporte.coincide("TRANSITO"))
        assertTrue(reporte.coincide("EMG-PRUEBA"))
        assertFalse(reporte.coincide("incendio"))
    }

    @Test fun estadoDeAsignacionNoSustituyeElEstadoDelTicket() {
        val ticket = ReporteCerin.desde("emergencia_prueba", mapOf("estado" to "finalizada"))
        val reporte = ticket.copy(asignacion = AsignacionReporte(
            "asignacion_prueba", ticket.documentoId, "unidad_prueba", "pendiente", null
        ))
        assertTrue(reporte.cerrado)
        assertFalse(reporte.terminadoEnHistorial)
        assertTrue(reporte.copy(asignacion = reporte.asignacion!!.copy(estado = "finalizada")).terminadoEnHistorial)
        assertEquals("finalizada", reporte.estado)
        assertEquals("pendiente", reporte.asignacion?.estado)
        assertTrue(reporte.coincide("unidad_prueba"))
    }
}
