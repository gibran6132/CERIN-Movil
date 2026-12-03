package com.example.cerinmovil

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton

class RegistroUnidadActivity : AppCompatActivity() {
    private lateinit var modelo: RegistroUnidadModelo
    private val tipos = listOf("policia", "ambulancia", "bomberos")
    private val campos = listOf(R.id.edtNombreResponsable,
        R.id.edtCorreoUnidad, R.id.edtClaveUnidad, R.id.edtConfirmarClaveUnidad)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        setContentView(R.layout.actividad_registro_unidad)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.raizRegistroUnidad)) { vista, insets ->
            val area = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            vista.setPadding(area.left, area.top, area.right, area.bottom)
            WindowInsetsCompat.CONSUMED
        }
        modelo = ViewModelProvider(this)[RegistroUnidadModelo::class.java]
        findViewById<Spinner>(R.id.spTipoUnidad).adapter = ArrayAdapter(this,
            android.R.layout.simple_spinner_dropdown_item, listOf("Policía", "Ambulancia", "Bomberos"))
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    modelo.estado.value?.trabajando == true -> AlertDialog.Builder(this@RegistroUnidadActivity)
                        .setMessage("Espera a que termine el registro para salir.")
                        .setPositiveButton("Entendido", null).show()
                    modelo.estado.value?.pendiente == true -> AlertDialog.Builder(this@RegistroUnidadActivity)
                        .setTitle("Registro pendiente")
                        .setMessage("Si sales, tendrás que revisar el registro pendiente en Firebase antes de crear otra cuenta. Anota el UID y el registro que aparecen en pantalla.")
                        .setNegativeButton("Seguir aquí", null)
                        .setPositiveButton("Salir") { _, _ -> finish() }.show()
                    else -> finish()
                }
            }
        })
        findViewById<View>(R.id.btnVolverUnidades).setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        findViewById<View>(R.id.btnComprobarAdministrador).setOnClickListener { modelo.comprobarAcceso() }
        findViewById<View>(R.id.btnActualizarUnidades).setOnClickListener { modelo.cargarUnidades() }
        findViewById<View>(R.id.btnRegistrarUnidad).setOnClickListener {
            if (modelo.estado.value?.pendiente == true) modelo.reintentarVinculos()
            else confirmarRegistro()
        }
        modelo.estado.observe(this) { estado ->
            findViewById<TextView>(R.id.tvMensajeRegistroUnidad).text = estado.mensaje
            findViewById<TextView>(R.id.tvCuentaRegistroUnidad).apply {
                val usuario = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                visibility = if (!estado.administrador && !estado.trabajando && usuario != null)
                    View.VISIBLE else View.GONE
                text = usuario?.let { "Cuenta: ${it.email}\nUID: ${it.uid}\nComparte estos datos con quien configura el acceso de CERIN." }.orEmpty()
            }
            findViewById<View>(R.id.progresoRegistroUnidad).visibility =
                if (estado.trabajando) View.VISIBLE else View.GONE
            findViewById<View>(R.id.tarjetaAltaUnidad).visibility =
                if (estado.administrador) View.VISIBLE else View.GONE
            findViewById<View>(R.id.seccionListaUnidades).visibility =
                if (estado.administrador) View.VISIBLE else View.GONE
            findViewById<View>(R.id.btnComprobarAdministrador).isEnabled = !estado.trabajando && !estado.pendiente
            campos.forEach { findViewById<View>(it).isEnabled = !estado.trabajando && !estado.pendiente }
            findViewById<View>(R.id.spTipoUnidad).isEnabled = !estado.trabajando && !estado.pendiente
            findViewById<MaterialButton>(R.id.btnRegistrarUnidad).apply {
                isEnabled = estado.administrador && !estado.trabajando
                text = if (estado.pendiente) "Reintentar vínculos" else "Registrar unidad y cuenta"
            }
            if (estado.completado) {
                campos.forEach { findViewById<EditText>(it).text.clear() }
            }
        }
        modelo.unidades.observe(this) { mostrarTabla(it) }
    }

    override fun onStart() {
        super.onStart()
        modelo.comprobarAcceso()
    }

    private fun texto(id: Int) = findViewById<EditText>(id).text.toString()

    private fun confirmarRegistro() {
        val datos = AltaUnidad(texto(R.id.edtNombreResponsable).trim(),
            texto(R.id.edtCorreoUnidad).trim().lowercase(java.util.Locale.ROOT),
            tipos[findViewById<Spinner>(R.id.spTipoUnidad).selectedItemPosition])
        val clave = texto(R.id.edtClaveUnidad)
        val confirmacion = texto(R.id.edtConfirmarClaveUnidad)
        try { datos.validar(); datos.validarClave(clave, confirmacion) }
        catch (error: IllegalArgumentException) {
            findViewById<TextView>(R.id.tvMensajeRegistroUnidad).text = error.message
            return
        }
        AlertDialog.Builder(this).setTitle("Registrar unidad")
            .setMessage("Se creará una unidad de tipo ${datos.tipo} y una cuenta para ${datos.correo}. Su nombre se asignará automáticamente con el siguiente consecutivo disponible. El administrador conservará su sesión.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Registrar") { _, _ -> modelo.registrar(datos, clave, confirmacion) }.show()
    }

    private fun mostrarTabla(unidades: List<UnidadCerin>) {
        val tabla = findViewById<TableLayout>(R.id.tablaUnidades)
        tabla.removeAllViews()
        fun agregar(valores: List<String>, encabezado: Boolean = false) {
            val fila = TableRow(this)
            valores.forEach { valor ->
                fila.addView(TextView(this).apply {
                    text = valor
                    textSize = 14f
                    setTextColor(Color.parseColor(if (encabezado) "#FFFFFF" else "#172B46"))
                    setPadding(24, 20, 24, 20)
                    setTextIsSelectable(!encabezado)
                })
            }
            if (encabezado) fila.setBackgroundColor(Color.parseColor("#123D7E"))
            tabla.addView(fila)
        }
        agregar(listOf("Unidad", "Tipo", "Estado", "ID"), true)
        unidades.forEach { agregar(listOf(it.nombre, it.tipo, it.estado.replace('_', ' '), it.id)) }
        if (unidades.isEmpty()) agregar(listOf("Sin unidades para mostrar", "", "", ""))
    }
}
