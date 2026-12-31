package com.fuchibol.app.datos

import com.fuchibol.app.vivo.EnVivo
import java.io.File
import java.time.*

/**
 * Marcadores finales vistos en la fuente en vivo. Cierran un partido apenas termina, sin esperar a las fuentes de resultados, que tardan días.
 * Cuando esas llegan mandan ellas (traen tiros y cuotas), y como el estado se rehace completo, ningún partido se cuenta dos veces.
 * Cada línea: id, liga en la fuente, inicio, id local, id visitante, goles a los 90 y final con alargue o penales.
 */
class Finales(private val archivo: File) {
    private val marca = File(archivo.parentFile, "finales.dias")
    private val lineas: LinkedHashMap<String, String> by lazy { LinkedHashMap<String, String>().also { m -> if (archivo.exists()) for (l in archivo.readLines()) if (l.isNotEmpty()) m[l.substringBefore('\t')] = l } }
    /** Días que se pidieron cuando ya no quedaba nada por jugarse. */
    private val listos: MutableSet<Long> by lazy { (if (marca.exists()) marca.readLines().mapNotNull { it.toLongOrNull() } else emptyList()).toMutableSet() }

    /** Guarda los que ya terminaron y [sirve] acepta. Devuelve si hay algo que no se sabía. */
    @Synchronized fun anotar(l: List<EnVivo>, sirve: (EnVivo) -> Boolean): Boolean {
        val nuevas = l.filter { it.terminado && sirve(it) }.map(::linea).filter { lineas[it.substringBefore('\t')] != it }
        if (nuevas.isEmpty()) return false
        for (x in nuevas) lineas[x.substringBefore('\t')] = x
        val limite = System.currentTimeMillis() / 1000 - 150 * 86400L; lineas.values.removeAll { it.split('\t')[2].toLong() < limite }
        escribir(archivo, lineas.values.joinToString("\n")); return true
    }

    @Synchronized fun diaListo(d: LocalDate) = d.toEpochDay() in listos
    @Synchronized fun marcarDia(d: LocalDate) { listos += d.toEpochDay(); listos.removeAll { it < d.toEpochDay() - 40 }; escribir(marca, listos.joinToString("\n")) }

    private fun escribir(f: File, t: String) { f.parentFile?.mkdirs(); val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeText(t); tmp.renameTo(f) }

    companion object {
        const val ARCHIVO = "finales.txt"
        private val NUEVA_YORK = ZoneId.of("America/New_York")

        fun linea(x: EnVivo): String { val (a, b, f) = Lector.noventa(x); return listOf(x.id, x.liga, x.inicio, x.local.id, x.visita.id, a, b, f).joinToString("\t") }

        /** Días de la fuente (hora de Nueva York) con partidos que ya debieron terminar y siguen sin marcador. */
        fun diasPendientes(partidos: List<Partido>, ahora: Long, cubre: (Partido) -> Boolean): List<LocalDate> {
            val hoy = (ahora / 86400).toInt()
            return partidos.asSequence().filter { !it.jugado && it.dia in hoy - 10..hoy + 1 && cubre(it) }
                .filter { p -> p.inicio?.let { it < ahora - 100 * 60 } ?: (p.dia < hoy) }
                .map { p -> p.inicio?.let { Instant.ofEpochSecond(it).atZone(NUEVA_YORK).toLocalDate() } ?: LocalDate.ofEpochDay(p.dia.toLong()) }.distinct().sortedDescending().toList()
        }
    }
}
