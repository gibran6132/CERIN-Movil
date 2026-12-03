package com.example.cerinmovil

import java.util.Locale

object AccesoCerin {
    fun identificador(correo: String): String = "acceso_" + correo.trim()
        .lowercase(Locale.ROOT).replace("%", "%25").replace("/", "%2f")

    fun perfilVinculado(datos: Map<String, Any?>, uid: String, accesoPorCorreo: Boolean): String {
        check(!accesoPorCorreo || datos["uid"] == uid) {
            "El acceso está vinculado a otra cuenta. Solicita corregir el vínculo en Firebase."
        }
        val id = datos["usuarioID"] as? String
        check(!id.isNullOrBlank() && !id.contains('/')) {
            "El acceso no tiene un usuarioID válido. Solicita vincular tu perfil en Firebase."
        }
        return id
    }
}
