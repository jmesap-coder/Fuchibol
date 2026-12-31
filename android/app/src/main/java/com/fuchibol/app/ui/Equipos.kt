package com.fuchibol.app.ui

import com.fuchibol.app.datos.Estado

/** Nombres visibles que aparecen más de una vez en el catálogo (p. ej. los dos Liverpool). */
fun nombresDuplicados(e: Estado, claves: Collection<String>): Set<String> =
    claves.groupBy { e.nombre(it) }.filterValues { it.size > 1 }.keys

/**
 * Descripción accesible de una fila de equipo. Solo añade el lugar cuando el nombre es homónimo,
 * para que TalkBack distinga, por ejemplo, el Liverpool de Inglaterra del de Uruguay.
 */
fun descripcionEquipo(e: Estado, clave: String, duplicados: Set<String>, accion: String = "Elegir"): String {
    val nombre = e.nombre(clave)
    if (nombre !in duplicados) return "$accion $nombre"
    val lugar = e.lugar(clave)
    return if (lugar.isBlank()) "$accion $nombre" else "$accion $nombre, $lugar"
}
