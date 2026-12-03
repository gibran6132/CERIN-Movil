package com.example.cerinmovil

import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase


/**
 * Clase para manejar las operaciones CRUD (Create, Read, Update, Delete) en Firebase Realtime Database.
 */
class ConexionBD {

    // Referencia principal a la raíz de la base de datos de Firebase
    private val database: DatabaseReference = FirebaseDatabase.getInstance().reference

    // 1. CREATE (Insertar / Registrar)
    /**
     * Inserta o guarda un registro en un nodo específico de la base de datos.
     * @param nodo Nombre de la colección/tabla (ej: "usuarios", "reportes")
     * @param id Identificador explícito del registro; si falta o no es válido se rechaza la escritura
     * @param datos Map con las variables/campos a guardar (ej: mapOf("nombre" to "Juan", "rol" to "Operador"))
     * @param callback Retorna (exito: Boolean, mensajeError: String?)
     */
    fun insertar(
        nodo: String,
        id: String? = null,
        datos: Map<String, Any?>,
        callback: (Boolean, String?) -> Unit
    ) {
        if (id.isNullOrBlank() || id.any { it in ".#$[]/" || it.code < 32 || it.code == 127 }) {
            callback(false, "Indica un identificador legible y válido para guardar el registro.")
            return
        }
        val refNodo = database.child(nodo)
        val claveRegistro = id

        refNodo.child(claveRegistro).setValue(datos)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    callback(true, null)
                } else {
                    val error = task.exception?.localizedMessage ?: "Error al guardar los datos"
                    callback(false, error)
                }
            }
    }

    // 2. READ (Consultar / Leer)
    /**
     * Consulta un único registro por su ID.
     * @param nodo Nombre de la colección/tabla
     * @param id ID del registro a buscar
     * @param callback Retorna (exito: Boolean, datos: Map<String, Any?>?, mensajeError: String?)
     */
    fun obtenerPorId(
        nodo: String,
        id: String,
        callback: (Boolean, Map<String, Any?>?, String?) -> Unit
    ) {
        database.child(nodo).child(id).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val resultado = snapshot.value as? Map<String, Any?>
                    callback(true, resultado, null)
                } else {
                    callback(false, null, "Registro no encontrado")
                }
            }
            .addOnFailureListener { exception ->
                callback(false, null, exception.localizedMessage ?: "Error al consultar los datos")
            }
    }

    /**
     * Consulta todos los registros pertenecientes a un nodo.
     * @param nodo Nombre de la colección/tabla
     * @param callback Retorna (exito: Boolean, listaRegistros: List<Map<String, Any?>>?, mensajeError: String?)
     */
    fun obtenerTodos(
        nodo: String,
        callback: (Boolean, List<Map<String, Any?>>?, String?) -> Unit
    ) {
        database.child(nodo).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    val lista = mutableListOf<Map<String, Any?>>()
                    for (childSnapshot in snapshot.children) {
                        @Suppress("UNCHECKED_CAST")
                        (childSnapshot.value as? Map<String, Any?>)?.let { lista.add(it) }
                    }
                    callback(true, lista, null)
                } else {
                    callback(true, emptyList(), null)
                }
            }
            .addOnFailureListener { exception ->
                callback(false, null, exception.localizedMessage ?: "Error al obtener la lista de registros")
            }
    }

    // 3. UPDATE (Actualizar)
    /**
     * Actualiza los campos especificados de un registro existente.
     * @param nodo Nombre de la colección/tabla
     * @param id ID del registro a actualizar
     * @param camposActualizar Map con los campos que se van a modificar
     * @param callback Retorna (exito: Boolean, mensajeError: String?)
     */
    fun actualizar(
        nodo: String,
        id: String,
        camposActualizar: Map<String, Any?>,
        callback: (Boolean, String?) -> Unit
    ) {
        database.child(nodo).child(id).updateChildren(camposActualizar)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    callback(true, null)
                } else {
                    val error = task.exception?.localizedMessage ?: "Error al actualizar los datos"
                    callback(false, error)
                }
            }
    }

    // 4. DELETE (Eliminar)
    /**
     * Elimina un registro por su ID.
     * @param nodo Nombre de la colección/tabla
     * @param id ID del registro a eliminar
     * @param callback Retorna (exito: Boolean, mensajeError: String?)
     */
    fun eliminar(
        nodo: String,
        id: String,
        callback: (Boolean, String?) -> Unit
    ) {
        database.child(nodo).child(id).removeValue()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    callback(true, null)
                } else {
                    val error = task.exception?.localizedMessage ?: "Error al eliminar el registro"
                    callback(false, error)
                }
            }
    }
}
