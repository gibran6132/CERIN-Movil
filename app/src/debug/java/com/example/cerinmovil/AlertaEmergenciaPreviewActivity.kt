package com.example.cerinmovil

import android.graphics.Color
import android.os.Bundle
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/** Solo debug: permite revisar el diseño sin recibir ni aceptar una emergencia real. */
class AlertaEmergenciaPreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContentView(R.layout.alerta_emergencia)
        fun mostrar(id: Int, texto: String) { findViewById<TextView>(id).text = texto }
        mostrar(R.id.tvAlertaEtiqueta, "VISTA PREVIA DEL DISEÑO")
        mostrar(R.id.tvAlertaFolio, "EMG · DEMOSTRACIÓN")
        mostrar(R.id.tvAlertaPrioridad, "Prioridad alta")
        mostrar(R.id.tvAlertaTipo, "Accidente de tránsito")
        mostrar(R.id.tvAlertaDescripcion, "Ejemplo visual de la información que enviará la central a la unidad.")
        mostrar(R.id.tvAlertaFecha, "Fecha y hora del reporte")
        mostrar(R.id.tvAlertaUbicacion, "Coordenadas de la emergencia")
        mostrar(R.id.tvAlertaUnidad, "Unidad de demostración")
        mostrar(R.id.tvEstadoAceptacion, "Vista previa · no hay una emergencia real")
        findViewById<MaterialButton>(R.id.btnAceptarEmergencia).apply {
            isEnabled = true
            setOnClickListener {
                mostrar(R.id.tvEstadoAceptacion, "La aceptación en Firebase se conectará en el siguiente paso.")
            }
        }
    }
}
