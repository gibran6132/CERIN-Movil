package com.example.cerinmovil

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class MenuAdapter(
    private val opciones: List<OpcionMenu>,
    private val onClick: (OpcionMenu, Int) -> Unit
) : RecyclerView.Adapter<MenuAdapter.VH>() {

    private var seleccion = 0

    fun seleccionar(posicion: Int) {
        val anterior = seleccion
        seleccion = posicion
        notifyItemChanged(anterior)
        notifyItemChanged(seleccion)
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icono: ImageView = v.findViewById(R.id.imgIcono)
        val titulo: TextView = v.findViewById(R.id.txtTitulo)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_menu, parent, false))

    override fun getItemCount() = opciones.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val op = opciones[position]
        holder.titulo.text = op.titulo
        holder.icono.setImageResource(op.icono)
        holder.itemView.setBackgroundColor(
            if (position == seleccion) Color.parseColor("#1A3F47FC") else Color.TRANSPARENT
        )
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                seleccionar(pos)
                onClick(op, pos)
            }
        }
    }
}
