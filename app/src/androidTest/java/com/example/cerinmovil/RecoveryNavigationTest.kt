package com.example.cerinmovil

import android.app.Activity
import android.content.Intent
import android.view.View
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Comprueba las vistas recuperadas sin credenciales, correos ni escrituras remotas.
 * Las actividades internas se abren solo desde instrumentación, sin cambiar el manifiesto.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryNavigationTest {
    @Test
    fun pantallasYMenuSinModificarDatos() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue("La prueba requiere no tener una sesión real activa",
            FirebaseAuth.getInstance().currentUser == null)
        val abiertas = mutableListOf<Activity>()

        fun <T : Activity> abrir(clase: Class<T>): T {
            val intent = Intent(instrumentation.targetContext, clase)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val actividad = clase.cast(instrumentation.startActivitySync(intent))!!
            abiertas.add(actividad)
            instrumentation.waitForIdleSync()
            return actividad
        }

        try {
            val principal = abrir(Principal::class.java)
            instrumentation.runOnMainSync {
                assertTrue(principal.supportFragmentManager.findFragmentById(R.id.contenedor) is InicioFragment)
                principal.findViewById<View>(R.id.tvVerHistorial).performClick()
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertTrue(principal.supportFragmentManager.findFragmentById(R.id.contenedor) is ReportesFragment)
                principal.findViewById<DrawerLayout>(R.id.drawerLayout).openDrawer(GravityCompat.START, false)
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val menu = principal.findViewById<RecyclerView>(R.id.rvMenu)
                val perfil = menu.findViewHolderForAdapterPosition(2)
                assertNotNull(perfil)
                perfil!!.itemView.performClick()
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertTrue(principal.supportFragmentManager.findFragmentById(R.id.contenedor) is PerfilFragment)
                assertNotNull(principal.findViewById<View>(R.id.etCorreo))
                assertEquals(View.GONE, principal.findViewById<View>(R.id.fabBack).visibility)
                principal.findViewById<DrawerLayout>(R.id.drawerLayout).openDrawer(GravityCompat.START, false)
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val menu = principal.findViewById<RecyclerView>(R.id.rvMenu)
                menu.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertTrue(principal.supportFragmentManager.findFragmentById(R.id.contenedor) is InicioFragment)
            }

            val resumen = abrir(resumen_operativo::class.java)
            instrumentation.runOnMainSync { assertNotNull(resumen.findViewById<View>(R.id.main)) }
            val perfilActivity = abrir(perfil::class.java)
            instrumentation.runOnMainSync {
                assertNotNull(perfilActivity.findViewById<View>(R.id.ivProfilePhoto))
                assertEquals(View.VISIBLE, perfilActivity.findViewById<View>(R.id.fabBack).visibility)
                perfilActivity.findViewById<View>(R.id.fabBack).performClick()
            }
        } finally {
            instrumentation.runOnMainSync { abiertas.reversed().forEach { it.finish() } }
            instrumentation.waitForIdleSync()
        }
    }
}
