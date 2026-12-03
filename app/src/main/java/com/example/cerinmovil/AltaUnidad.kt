package com.example.cerinmovil

data class AltaUnidad(
    val nombre: String,
    val correo: String,
    val tipo: String
) {
    fun validar() {
        require(nombre.isNotBlank() && nombre.length <= 120) { "Escribe el nombre del responsable (máximo 120 caracteres)." }
        require(correo.length <= 254 && Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+").matches(correo)) { "Escribe un correo válido." }
        require(tipo in listOf("policia", "ambulancia", "bomberos")) { "Selecciona el tipo de unidad." }
    }

    companion object {
        fun identificador(tipo: String, numero: Long): String {
            require(tipo in listOf("policia", "ambulancia", "bomberos")) { "Tipo de unidad no válido." }
            require(numero in 1..999999L) { "Número de unidad fuera de rango." }
            return tipo + numero.toString().padStart(3, '0')
        }
    }

    fun validarClave(clave: String, confirmacion: String) {
        require(clave.length in 8..128) { "La contraseña debe tener entre 8 y 128 caracteres." }
        require(clave == confirmacion) { "Las contraseñas no coinciden." }
    }
}
