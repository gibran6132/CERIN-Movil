package com.example.cerinmovil

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings

class AplicacionCerin : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG && BuildConfig.USAR_EMULADORES) {
            val opciones = FirebaseOptions.Builder(FirebaseApp.getInstance().options)
                .setProjectId("demo-cerin")
                .setApplicationId("1:1234567890:android:1234567890abcdef").build()
            FirebaseApp.getInstance().delete()
            FirebaseApp.initializeApp(this, opciones)
            FirebaseAuth.getInstance().useEmulator(BuildConfig.SERVIDOR_EMULADORES, 9099)
            FirebaseFirestore.getInstance().apply {
                useEmulator(BuildConfig.SERVIDOR_EMULADORES, 8080)
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
            }
        }
    }
}
