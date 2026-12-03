package com.example.cerinmovil

import android.app.Activity
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import com.google.firebase.auth.FirebaseAuth

object SesionCerin {
    fun confirmarCierre(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.cerrar_sesion_titulo)
            .setMessage(R.string.cerrar_sesion_confirmacion)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.cerrar_sesion_titulo) { _, _ -> cerrar(activity) }
            .show()
    }

    fun cerrar(activity: Activity) {
        ServicioUnidad.detenerAntesDeSalir {
            FirebaseAuth.getInstance().signOut()
            activity.startActivity(Intent(activity, InicioSesion::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            activity.finish()
        }
    }
}
