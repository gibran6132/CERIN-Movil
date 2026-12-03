package com.example.cerinmovil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AltaUnidadTest {
    private fun datos(tipo: String = "policia", correo: String = "unidad@example.com") =
        AltaUnidad("Responsable", correo, tipo)

    @Test fun aceptaLosTresServiciosDelContrato() {
        listOf("policia", "ambulancia", "bomberos").forEach { datos(it).validar() }
    }

    @Test fun rechazaRolesYTiposFueraDelContrato() {
        listOf("administrador", "Administrador", "Policia", "", "policia/otra").forEach {
            assertThrows(IllegalArgumentException::class.java) { datos(it).validar() }
        }
    }

    @Test fun validaDatosObligatoriosYLimites() {
        listOf("", "correo", "a@b", "a b@example.com", "a".repeat(255) + "@example.com").forEach {
            assertThrows(IllegalArgumentException::class.java) { datos(correo = it).validar() }
        }
        assertThrows(IllegalArgumentException::class.java) { datos().copy(nombre = " ").validar() }
        assertThrows(IllegalArgumentException::class.java) { datos().copy(nombre = "a".repeat(121)).validar() }
    }

    @Test fun generaConsecutivosPorServicioSinTruncarNumeros() {
        assertEquals("policia001", AltaUnidad.identificador("policia", 1))
        assertEquals("policia002", AltaUnidad.identificador("policia", 2))
        assertEquals("ambulancia001", AltaUnidad.identificador("ambulancia", 1))
        assertEquals("bomberos999", AltaUnidad.identificador("bomberos", 999))
        assertEquals("policia1000", AltaUnidad.identificador("policia", 1000))
    }

    @Test fun rechazaConsecutivosFueraDeRangoOTiposInvalidos() {
        listOf(0L, -1L, 1000000L, Long.MAX_VALUE).forEach {
            assertThrows(IllegalArgumentException::class.java) { AltaUnidad.identificador("policia", it) }
        }
        assertThrows(IllegalArgumentException::class.java) { AltaUnidad.identificador("../usuarios", 1) }
    }

    @Test fun validaClaveYConfirmacionSinRecortarEspacios() {
        datos().validarClave(" unidad123 ", " unidad123 ")
        listOf("corta", "a".repeat(129)).forEach {
            assertThrows(IllegalArgumentException::class.java) { datos().validarClave(it, it) }
        }
        assertThrows(IllegalArgumentException::class.java) { datos().validarClave(" unidad123 ", "unidad123") }
    }
}
