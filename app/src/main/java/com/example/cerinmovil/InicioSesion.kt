package com.example.cerinmovil

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.FirebaseFirestore

class InicioSesion : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth

    private lateinit var tilCorreo: TextInputLayout
    private lateinit var tilContrasena: TextInputLayout
    private lateinit var edtCorreo: TextInputEditText
    private lateinit var edtContrasena: TextInputEditText
    private lateinit var btIniciarSesion: MaterialButton
    private lateinit var btnForgetPassword: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_inicio_sesion)

        // Respeta barras del sistema (estado / navegación)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }

        auth = FirebaseAuth.getInstance()

        tilCorreo = findViewById(R.id.tilCorreo)
        tilContrasena = findViewById(R.id.tilContrasena)
        edtCorreo = findViewById(R.id.edtCorreo)
        edtContrasena = findViewById(R.id.edtContrasena)
        btIniciarSesion = findViewById(R.id.btIniciarSesion)
        btnForgetPassword = findViewById(R.id.btnForgetPassword)

        btIniciarSesion.setOnClickListener { iniciarSesion() }
        btnForgetPassword.setOnClickListener { recuperarContrasena() }
    }

    override fun onStart() {
        super.onStart()
        // Si ya hay una sesión activa, saltar directo a Principal
        if (auth.currentUser != null) irAPrincipal()
    }

    private fun iniciarSesion() {
        val correo = edtCorreo.text.toString().trim()
        val contrasena = edtContrasena.text.toString() // sin trim

        if (!validarCampos(correo, contrasena)) return

        setCargando(true)
        auth.signInWithEmailAndPassword(correo, contrasena)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser
                    if (BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES && user != null) {
                        asegurarPerfilEmulador(user.uid, correo) {
                            setCargando(false)
                            irAPrincipal()
                        }
                    } else {
                        setCargando(false)
                        irAPrincipal()
                    }
                } else {
                    // Si estamos usando emuladores y falla el inicio (ej. cuenta no existe), se crea automáticamente
                    if (BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES) {
                        auth.createUserWithEmailAndPassword(correo, contrasena)
                            .addOnCompleteListener(this) { createTask ->
                                if (createTask.isSuccessful) {
                                    val newUser = auth.currentUser
                                    if (newUser != null) {
                                        asegurarPerfilEmulador(newUser.uid, correo) {
                                            setCargando(false)
                                            irAPrincipal()
                                        }
                                    } else {
                                        setCargando(false)
                                        irAPrincipal()
                                    }
                                } else {
                                    setCargando(false)
                                    mostrarAlerta("Error al iniciar sesión", mensajeDeError(createTask.exception))
                                    edtContrasena.setText("")
                                    edtContrasena.requestFocus()
                                }
                            }
                    } else {
                        setCargando(false)
                        mostrarAlerta("Error al iniciar sesión", mensajeDeError(task.exception))
                        edtContrasena.setText("")
                        edtContrasena.requestFocus()
                    }
                }
            }
    }

    private fun asegurarPerfilEmulador(uid: String, correo: String, onSuccess: () -> Unit) {
        val db = FirebaseFirestore.getInstance()
        db.collection("accesos").document(uid).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    onSuccess()
                } else {
                    val esCentral = correo.contains("central", ignoreCase = true) || correo.contains("admin", ignoreCase = true)
                    val esAmbulancia = correo.contains("medica", ignoreCase = true) || correo.contains("ambulancia", ignoreCase = true)
                    val esUnidadB = correo.contains("b@") || correo.contains("unidadb", ignoreCase = true)

                    val usuarioId = when {
                        esCentral -> "perfil-central"
                        esAmbulancia -> "perfil-medica"
                        esUnidadB -> "perfil-b"
                        else -> "perfil-a"
                    }
                    val rol = if (esCentral) "operador" else "unidad"
                    val unidadId = when {
                        esCentral -> null
                        esAmbulancia -> "medica"
                        esUnidadB -> "b"
                        else -> "a"
                    }
                    val nombre = when {
                        esCentral -> "Central Operativa"
                        esAmbulancia -> "Ambulancia M1"
                        esUnidadB -> "Patrulla B"
                        else -> "Patrulla A"
                    }
                    val tipoUnidad = if (esAmbulancia) "ambulancia" else "policia"

                    val batch = db.batch()
                    batch.set(db.collection("accesos").document(uid), mapOf("usuarioID" to usuarioId))
                    batch.set(db.collection("usuarios").document(usuarioId), mapOf(
                        "nombre" to nombre,
                        "correo" to correo,
                        "rol" to rol,
                        "unidadID" to unidadId
                    ))
                    if (unidadId != null) {
                        batch.set(db.collection("unidades").document(unidadId), mapOf(
                            "nombre" to nombre,
                            "tipo" to tipoUnidad,
                            "estado" to "disponible",
                            "asignacionActivaID" to null
                        ), com.google.firebase.firestore.SetOptions.merge())
                    }
                    batch.commit().addOnCompleteListener { onSuccess() }.addOnFailureListener { onSuccess() }
                }
            }
            .addOnFailureListener { onSuccess() }
    }

    private fun validarCampos(correo: String, contrasena: String): Boolean {
        tilCorreo.error = null
        tilContrasena.error = null
        var valido = true

        if (correo.isEmpty()) {
            tilCorreo.error = "Ingresa tu correo"
            valido = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(correo).matches()) {
            tilCorreo.error = "Correo no válido"
            valido = false
        }

        if (contrasena.isEmpty()) {
            tilContrasena.error = "Ingresa tu contraseña"
            valido = false
        }
        return valido
    }

    private fun recuperarContrasena() {
        val correo = edtCorreo.text.toString().trim()
        tilCorreo.error = null

        if (correo.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(correo).matches()) {
            tilCorreo.error = "Escribe tu correo para recuperar la contraseña"
            edtCorreo.requestFocus()
            return
        }

        setCargando(true)
        auth.sendPasswordResetEmail(correo)
            .addOnCompleteListener(this) { task ->
                setCargando(false)
                if (task.isSuccessful) {
                    mostrarAlerta(
                        "Revisa tu correo",
                        "Si el correo está registrado, recibirás un enlace para restablecer tu contraseña."
                    )
                } else {
                    mostrarAlerta("Error", mensajeDeError(task.exception))
                }
            }
    }

    private fun mensajeDeError(e: Exception?): String = when (e) {
        is FirebaseNetworkException -> "No se pudo conectar con Firebase. Comprueba la conexión del dispositivo o del emulador e inténtalo de nuevo."
        is FirebaseTooManyRequestsException -> "Demasiados intentos. Espera unos minutos e inténtalo de nuevo."
        is FirebaseAuthInvalidUserException ->
            if (e.errorCode == "ERROR_USER_DISABLED") "Esta cuenta está deshabilitada."
            else "El correo y/o la contraseña son incorrectos."
        is FirebaseAuthInvalidCredentialsException -> "El correo y/o la contraseña son incorrectos."
        else -> "No se pudo completar la operación. Inténtalo de nuevo."
    }

    private fun setCargando(cargando: Boolean) {
        btIniciarSesion.isEnabled = !cargando
        btnForgetPassword.isEnabled = !cargando
        btIniciarSesion.text = if (cargando) "Ingresando..." else getString(R.string.btn_iniciar_sesion)
    }

    private fun irAPrincipal() {
        startActivity(Intent(this, Principal::class.java))
        finish()
    }

    private fun mostrarAlerta(title: String, message: String) {
        val vista = LayoutInflater.from(this).inflate(R.layout.alerta, null)
        val alertDialog = AlertDialog.Builder(this)
            .setView(vista)
            .setCancelable(false)
            .create()
        alertDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        vista.findViewById<TextView>(R.id.txtTitulo).text = title
        vista.findViewById<TextView>(R.id.txtMensaje).text = message
        vista.findViewById<Button>(R.id.btAceptar).setOnClickListener { alertDialog.dismiss() }
        vista.findViewById<Button>(R.id.btCancelar).visibility = View.GONE

        alertDialog.show()
    }
}