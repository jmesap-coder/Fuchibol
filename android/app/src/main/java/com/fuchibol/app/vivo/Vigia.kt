package com.fuchibol.app.vivo

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sigue un partido a su propio ritmo, sin esperar a los demás: si la fuente se demora con uno, los avisos de los otros salen igual.
 * Dentro del mismo partido, el detalle (pesado) se pide aparte de la versión liviana, para que tampoco la frene.
 * No sabe nada de Android, así VigiaTest puede probarlo con un reloj simulado. [seguir] debe correr en un solo hilo.
 */
class Vigia(
    private val ligera: suspend (Seguido) -> EnVivo,
    private val completa: suspend (Seguido) -> EnVivo,
    private val medido: () -> Boolean,
    /** Cuántos partidos se siguen a la vez: con muchos se espacian un poco las consultas. */
    private val cuantos: () -> Int,
    private val reloj: () -> Long,
    /** Recibe cada lectura nueva. Devuelve false cuando el partido terminó. */
    private val contar: suspend (Seguido, EnVivo) -> Boolean,
) {
    suspend fun seguir(s: Seguido): Unit = coroutineScope {
        val turno = Mutex(); var liviana: EnVivo? = null; var detalle: EnVivo? = null; var pedido: Long? = null; var trabajo: Job? = null
        var intentado = false; var fallos = 0; var sigue = true

        suspend fun revisar() = turno.withLock {
            val l = liviana.takeIf { fallos == 0 }; val d = detalle
            val x = if (l != null) fundir(l, d) else d ?: return@withLock
            // un partido que se empieza a seguir ya en juego espera su primer detalle: lo anterior no es noticia
            if (sigue && (x.estado == "pre" || intentado)) sigue = contar(s, x)
        }
        fun pedirDetalle(t: Long) {
            pedido = t
            trabajo = launch { intentar { completa(s) }.let { n -> intentado = true; if (n != null) { detalle = n; revisar() } else if (liviana != null) revisar() } }
        }

        while (sigue) {
            val t = reloj(); val conDatos = medido(); val cada = if (conDatos) 40_000L else 20_000L
            fun libre() = trabajo?.isActive != true
            if (libre() && pedido.let { it == null || t - it >= cada - 1000 }) pedirDetalle(t)
            val x = intentar { ligera(s) }
            if (x == null) fallos++ else { fallos = 0; liviana = x; revisar() }
            val d = detalle
            // apenas cambia algo se pide el detalle, que dice quién hizo el gol
            if (sigue && x != null && d != null && libre() && reloj() - (pedido ?: 0) >= 4000 && (x.local.goles != d.local.goles || x.visita.goles != d.visita.goles || x.estado != d.estado)) pedirDetalle(reloj())
            if (sigue) delay((ritmo(x, fallos, conDatos, cuantos()) - (reloj() - t)).coerceAtLeast(1000))
        }
        // terminó: un último detalle corrige autores y marcador
        trabajo?.cancel()
        intentar { completa(s) }?.let { d -> contar(s, liviana.takeIf { fallos == 0 }?.let { fundir(it, d) } ?: d) }
    }

    private suspend fun intentar(f: suspend () -> EnVivo): EnVivo? = try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    companion object {
        /** Milisegundos hasta la siguiente consulta. Tras un fallo se insiste pronto y, si sigue fallando, cada vez menos. */
        fun ritmo(x: EnVivo?, fallos: Int, conDatos: Boolean, cuantos: Int): Long = when {
            fallos > 0 -> when (fallos) { 1 -> 2_000L; 2 -> 5_000L; 3 -> 10_000L; else -> 20_000L }
            x == null || x.estado != "in" || x.detalle == "STATUS_HALFTIME" -> 15_000L
            else -> maxOf(if (conDatos) 8_000L else 5_000L, cuantos * 500L)
        }
    }
}
