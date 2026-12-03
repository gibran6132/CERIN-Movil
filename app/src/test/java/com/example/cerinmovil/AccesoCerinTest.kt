package com.example.cerinmovil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AccesoCerinTest {
    @Test fun generaElMismoIdentificadorQueLasReglasActuales() {
        assertEquals("acceso_isaac@gmail.com", AccesoCerin.identificador(" Isaac@Gmail.com "))
        assertEquals("acceso_a%25b%2fc@example.com", AccesoCerin.identificador("a%b/c@example.com"))
    }

    @Test fun resuelvePerfilNombradoYVinculoAnterior() {
        assertEquals("usuario_policia001", AccesoCerin.perfilVinculado(
            mapOf("usuarioID" to "usuario_policia001", "uid" to "cuenta1"), "cuenta1", true))
        assertEquals("usuario001", AccesoCerin.perfilVinculado(
            mapOf("usuarioID" to "usuario001"), "cuenta1", false))
    }

    @Test fun correoReutilizadoNoHeredaPermisosDeOtroUid() {
        assertThrows(IllegalStateException::class.java) {
            AccesoCerin.perfilVinculado(mapOf("usuarioID" to "usuario001", "uid" to "otra"), "cuenta1", true)
        }
        assertThrows(IllegalStateException::class.java) {
            AccesoCerin.perfilVinculado(mapOf("usuarioID" to "usuario001"), "cuenta1", true)
        }
    }

    @Test fun rechazaPerfilAusenteOVinculoConRuta() {
        listOf(null, "", " ", "usuarios/usuario001").forEach { id ->
            assertThrows(IllegalStateException::class.java) {
                AccesoCerin.perfilVinculado(mapOf("usuarioID" to id), "cuenta1", false)
            }
        }
    }
}
