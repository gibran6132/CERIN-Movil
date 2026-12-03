package com.example.cerinmovil

import org.junit.Assert.*
import org.junit.Test

class EstadoAtencionTest {
    @Test fun laAtencionNoSaltaPasos() {
        var estado: EstadoAtencion? = EstadoAtencion.PENDIENTE
        val pasos = mutableListOf<String>()
        while (estado != null) {
            pasos += estado.valor
            estado = estado.siguiente()
        }
        assertEquals(listOf("pendiente", "aceptada", "en_camino", "en_sitio", "finalizada"), pasos)
    }

    @Test fun rechazarSoloEsPosibleAntesDeAceptar() {
        assertTrue(EstadoAtencion.PENDIENTE.permite(EstadoAtencion.RECHAZADA))
        assertFalse(EstadoAtencion.ACEPTADA.permite(EstadoAtencion.RECHAZADA))
        assertFalse(EstadoAtencion.PENDIENTE.permite(EstadoAtencion.FINALIZADA))
    }

    @Test fun losEstadosTerminadosNoTienenAcciones() {
        listOf(EstadoAtencion.FINALIZADA, EstadoAtencion.RECHAZADA, EstadoAtencion.CANCELADA)
            .forEach {
                assertNull(it.siguiente())
                assertNull(it.accion)
            }
    }

    @Test fun unEstadoDesconocidoNoSeInterpretaComoPendiente() {
        assertNull(EstadoAtencion.desde("estado_invalido"))
        assertNull(EstadoAtencion.desde(""))
        assertEquals(EstadoAtencion.EN_CAMINO, EstadoAtencion.desde("en_camino"))
    }
}
