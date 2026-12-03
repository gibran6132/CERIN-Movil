package com.example.cerinmovil

import androidx.fragment.app.Fragment

data class OpcionMenu(
    val titulo: String,
    val icono: Int,
    val destino: () -> Fragment
)
