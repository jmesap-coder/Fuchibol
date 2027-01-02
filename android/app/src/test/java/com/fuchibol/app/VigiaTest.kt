package com.fuchibol.app

import com.fuchibol.app.vivo.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

/** Varios partidos a la vez con un reloj simulado: qué tanto tarda cada aviso cuando la fuente se demora. */
@OptIn(ExperimentalCoroutinesApi::class)
class VigiaTest {
    private fun x(id: String, gl: Int, estado: String = "in", detalle: String = if (estado == "post") "STATUS_FULL_TIME" else "STATUS_FIRST_HALF") =
        EnVivo(id, "700", 0, estado, detalle, "10'", Bando("1", "A", gl, null), Bando("2", "B", 0, null), emptyList())
    private fun s(id: String) = Seguido(id, 0, "A$id", "B$id")

    /** Lleva la memoria como el servicio y anota en qué milisegundo salió cada aviso. */
    private class Libreta(val ahora: () -> Long) {
        val memorias = HashMap<String, Memoria?>(); val avisos = ArrayList<Triple<String, String, Long>>()
        fun contar(s: Seguido, x: EnVivo): Boolean { val (n, a) = comparar(memorias[s.id], x, s.local, s.visita); memorias[s.id] = n; for (v in a) if (v.nuevo) avisos += Triple(s.id, v.clave, ahora()); return x.estado != "post" }
        fun cuando(id: String, clave: String) = avisos.single { it.first == id && it.second == clave }.third
    }

    @Test fun unoColgadoNoDemoraALosDemas() = runTest {
        val l = Libreta { currentTime }; val gol = 60_000L; val ids = listOf("lento", "1", "2", "3")
        for (i in ids) l.memorias[i] = Memoria("in")
        fun goles() = if (currentTime >= gol) 1 else 0
        val v = Vigia({ if (it.id == "lento") { delay(10_000); error("sin respuesta") }; delay(200); x(it.id, goles()) },
            { if (it.id == "lento") { delay(20_000); error("sin respuesta") }; delay(600); x(it.id, goles()) }, { false }, { ids.size }, { currentTime }) { s, x -> l.contar(s, x) }
        val t = ids.map { launch { v.seguir(s(it)) } }
        advanceTimeBy(120_000); t.forEach { it.cancel() }
        for (i in listOf("1", "2", "3")) assertTrue("$i ${l.cuando(i, "gol0-0") - gol}", l.cuando(i, "gol0-0") - gol <= 5_500)
    }

    @Test fun elDetalleLentoNoFrenaElMarcador() = runTest {
        val l = Libreta { currentTime }; l.memorias["1"] = Memoria("in")
        val v = Vigia({ delay(100); x("1", if (currentTime >= 61_000) 1 else 0) }, { delay(if (currentTime > 30_000) 19_000 else 100); x("1", 0) }, { false }, { 1 }, { currentTime }) { s, x -> l.contar(s, x) }
        val t = launch { v.seguir(s("1")) }; advanceTimeBy(100_000); t.cancel()
        assertTrue("${l.cuando("1", "gol0-0")}", l.cuando("1", "gol0-0") <= 66_200); assertEquals(1, l.avisos.size)
    }

    /** Si la versión liviana no responde, el gol sale con el detalle. */
    @Test fun sinLaLivianaSirveElDetalle() = runTest {
        val l = Libreta { currentTime }; l.memorias["1"] = Memoria("in")
        val v = Vigia({ error("caída") }, { x("1", if (currentTime >= 30_000) 1 else 0) }, { false }, { 1 }, { currentTime }) { s, x -> l.contar(s, x) }
        val t = launch { v.seguir(s("1")) }; advanceTimeBy(90_000); t.cancel()
        assertTrue(l.cuando("1", "gol0-0") <= 60_000)
    }

    /** Empezado y sin memoria: los goles viejos no se avisan. Al terminar hay un solo aviso de final, aunque el detalle venga atrasado. */
    @Test fun empezadoYFinal() = runTest {
        val l = Libreta { currentTime }; var detalles = 0
        val v = Vigia({ if (currentTime >= 50_000) x("1", 2, "post") else x("1", 1) }, { detalles++; delay(3_000); x("1", 1) }, { true }, { 1 }, { currentTime }) { s, x -> l.contar(s, x) }
        val t = launch { v.seguir(s("1")) }; advanceTimeBy(200_000)
        assertTrue(t.isCompleted); assertEquals(listOf("gol0-1", "final"), l.avisos.map { it.second }); assertEquals("post", l.memorias["1"]!!.estado); assertTrue(detalles in 2..4)
    }

    @Test fun insisteYLuegoEspacia() {
        assertEquals(listOf(2_000L, 5_000L, 10_000L, 20_000L, 20_000L), (1..5).map { Vigia.ritmo(x("1", 0), it, false, 1) })
        assertEquals(5_000L, Vigia.ritmo(x("1", 0), 0, false, 4)); assertEquals(8_000L, Vigia.ritmo(x("1", 0), 0, true, 4)); assertEquals(10_000L, Vigia.ritmo(x("1", 0), 0, false, 20))
        assertEquals(15_000L, Vigia.ritmo(x("1", 0, detalle = "STATUS_HALFTIME"), 0, false, 1))
    }
}
