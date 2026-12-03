package com.example.cerinmovil

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.example.cerinmovil.MenuAdapter

class Principal : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var menuAdapter: MenuAdapter
    private lateinit var tvSeccion: TextView
    private lateinit var opciones: List<OpcionMenu>
    private var indiceActual = 0
    private var escuchaPerfil: com.google.firebase.firestore.ListenerRegistration? = null
    private var escuchaUnidad: com.google.firebase.firestore.ListenerRegistration? = null
    private var ultimaAsignacion: String? = null
    private var revisionUnidad = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContentView(R.layout.principal)
        ultimaAsignacion = savedInstanceState?.getString("ultimaAsignacion")

        // Barra superior + botón hamburguesa
        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false) // usamos nuestros TextView

        drawerLayout = findViewById(R.id.drawerLayout)
        val areaPrincipal = findViewById<View>(R.id.areaSeguraPrincipal)
        ViewCompat.setOnApplyWindowInsetsListener(areaPrincipal) { vista, insets ->
            val areaSegura = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            vista.setPadding(areaSegura.left, areaSegura.top, areaSegura.right, areaSegura.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(areaPrincipal)
        val toggle = ActionBarDrawerToggle(
            this, drawerLayout, toolbar,
            R.string.abrir_menu, R.string.cerrar_menu
        )
        toggle.drawerArrowDrawable.color = Color.WHITE
        drawerLayout.addDrawerListener(toggle)
        toggle.syncState()

        tvSeccion = findViewById(R.id.tvSeccion)
        findViewById<TextView>(R.id.txtUsuario).text =
            FirebaseAuth.getInstance().currentUser?.email ?: ""

        // Secciones del menú (el orden define el índice)
        opciones = listOf(
            OpcionMenu("Panel de control", R.drawable.ic_home) { InicioFragment() },
            OpcionMenu("Reportes", R.drawable.ic_report) { ReportesFragment() },
            OpcionMenu("Perfil", R.drawable.ic_person) { PerfilFragment() },
            OpcionMenu("Mi unidad", R.drawable.ic_ubicacion_emergencia) { UnidadFragment() }
        )

        menuAdapter = MenuAdapter(opciones) { opcion, indice ->
            mostrar(opcion, indice)
            drawerLayout.closeDrawers()
        }
        findViewById<RecyclerView>(R.id.rvMenu).apply {
            layoutManager = LinearLayoutManager(this@Principal)
            adapter = menuAdapter
        }

        // Primera vez: carga Inicio. Si se rota la pantalla, solo restaura el estado visual
        if (savedInstanceState == null) {
            mostrar(opciones[0], 0)
        } else {
            indiceActual = savedInstanceState.getInt("indice", 0)
            tvSeccion.text = opciones[indiceActual].titulo
            menuAdapter.seleccionar(indiceActual)
        }

        findViewById<View>(R.id.btnAdministrarUnidades).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, RegistroUnidadActivity::class.java))
        }

        findViewById<TextView>(R.id.btnCerrarSesion).setOnClickListener {
            SesionCerin.cerrar(this)
        }

        // "Atrás" cierra el menú si está abierto
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(Gravity.START)) {
                    drawerLayout.closeDrawers()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onStart() {
        super.onStart()
        val usuario = FirebaseAuth.getInstance().currentUser ?: return
        val version = ++revisionUnidad
        escuchaPerfil = RepositorioCerin().observarPerfil(usuario) { resultado ->
            if (version != revisionUnidad) return@observarPerfil
            escuchaUnidad?.remove()
            resultado.onSuccess { perfil ->
                findViewById<TextView>(R.id.txtRolUsuario).text = perfil.rol.replace('_', ' ')
                findViewById<View>(R.id.btnAdministrarUnidades).visibility =
                    // Los perfiles antiguos pueden abrir el apartado para revisar su acceso.
                    // El alta comprueba nuevamente el vínculo y rol canónico en servidor.
                    if (perfil.rol.trim().equals("administrador", ignoreCase = true)) View.VISIBLE else View.GONE
                if (perfil.rol == "unidad" && !perfil.unidadId.isNullOrBlank()) {
                    escuchaUnidad = RepositorioAsignaciones().observarUnidad(perfil.unidadId) { respuesta ->
                        if (version != revisionUnidad) return@observarUnidad
                        respuesta.onSuccess { unidad ->
                            val id = unidad.asignacionActivaId
                            if (id != null && id != ultimaAsignacion) {
                                window.decorView.post {
                                    if (version == revisionUnidad && !isFinishing) {
                                        ultimaAsignacion = id
                                        startActivity(Intent(this, AtencionActivity::class.java)
                                            .putExtra("asignacionID", id))
                                    }
                                }
                            }
                        }
                    }
                }
            }.onFailure {
                findViewById<View>(R.id.btnAdministrarUnidades).visibility = View.GONE
            }
        }
    }

    override fun onStop() {
        revisionUnidad++
        escuchaPerfil?.remove()
        escuchaUnidad?.remove()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("indice", indiceActual)
        outState.putString("ultimaAsignacion", ultimaAsignacion)
    }

    /** Lo pueden llamar los Fragments para navegar a otra sección. */
    fun navegarA(indice: Int) {
        menuAdapter.seleccionar(indice)
        mostrar(opciones[indice], indice)
    }

    private fun mostrar(opcion: OpcionMenu, indice: Int) {
        indiceActual = indice
        tvSeccion.text = opcion.titulo
        supportFragmentManager.beginTransaction()
            .replace(R.id.contenedor, opcion.destino())
            .commit()
    }
}
