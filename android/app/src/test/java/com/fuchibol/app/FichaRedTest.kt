package com.fuchibol.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Busca en la fuente partidos ya jugados de cada liga y copa, y compara el marcador. Solo corre con FUCHIBOL_RED=1, después de RedTest. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FichaRedTest {
    /** Suma los finales de ESPN de los últimos días a las fuentes de siempre: cierran lo pendiente, coinciden y no repiten partidos. */
    @Test fun finales() {
        assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        val c = ApplicationProvider.getApplicationContext<Context>(); val f = Fuentes(File(System.getProperty("java.io.tmpdir"), "fuchibol-red")); val b = f.leer(); val a = Estado.construir(::leerDato, b)
        val eq = Vivos.equivalencias(c); val ahora = System.currentTimeMillis() / 1000; fun cubre(p: Partido) = p.copa != null || eq.ruta(p.div) != null
        val antes = Finales.diasPendientes(a.partidos, ahora, ::cubre); println("FIN días pendientes $antes")
        val arch = File.createTempFile("fin", ".txt"); val g = Finales(arch); val ids = a.idsCopa; var vistos = 0
        for (i in 0..25L) { val l = Vivos.dia(Vivos.hoy().minusDays(i)); vistos += l.size; g.anotar(l) { x -> if (x.liga in eq.ligas) x.detalle == "STATUS_FULL_TIME" && x.local.id in eq.equipos && x.visita.id in eq.equipos else x.id in ids } }
        val t = arch.readText(); val e = Estado.construir(::leerDato, Bajados(b.footballData, b.openfootball, b.selecciones, b.datahub, b.espn, b.copas, t))
        println("FIN vistos=$vistos guardados=${t.lines().size} jugados ${a.partidos.count { it.jugado }} → ${e.partidos.count { it.jugado }}, partidos ${a.partidos.size} → ${e.partidos.size}, pendientes ${Finales.diasPendientes(e.partidos, ahora, ::cubre)}")
        val hoy = (ahora / 86400).toInt()
        println("FIN siguen sin marcador: ${e.partidos.filter { !it.jugado && it.dia in hoy - 10..hoy - 1 && cubre(it) }.map { "${it.div} ${it.local}-${it.visita} ${LocalDate.ofEpochDay(it.dia.toLong())} aplazado=${it.aplazado}" }}")
        val dobles = e.partidos.filter { it.jugado && it.dia > hoy - 30 }.groupBy { listOf(it.div, it.local, it.visita) }.filter { it.value.size > 1 }
        println("FIN dobles ${dobles.map { (k, v) -> "$k ${v.map { "${it.dia} ${it.gl}-${it.gv}" }}" }}"); assertTrue(dobles.isEmpty())
        // donde ya estaba el marcador, ESPN dice lo mismo
        val solo = Estado.construir(::leerDato, Bajados(finales = t)).partidos.filter { it.jugado && it.dia > hoy - 26 && it.copa == null }; var igual = 0
        for (p in solo) { val q = a.partidos.firstOrNull { it.div == p.div && it.local == p.local && it.visita == p.visita && it.jugado && kotlin.math.abs(it.dia - p.dia) <= 3 } ?: continue; if (q.gl == p.gl && q.gv == p.gv) igual++ else println("FIN distinto ${p.div} ${p.local}-${p.visita} ${p.gl}-${p.gv} / ${q.gl}-${q.gv}") }
        println("FIN iguales $igual de ${solo.size}")
    }

    @Test fun cadaLiga() {
        assumeTrue(System.getenv("FUCHIBOL_RED") == "1")
        val c = ApplicationProvider.getApplicationContext<Context>(); val dir = File(System.getProperty("java.io.tmpdir"), "fuchibol-red"); val e = Estado.construir(::leerDato, Fuentes(dir).leer())
        val hoy = LocalDate.now().toEpochDay()
        val l = e.partidos.filter { it.jugado && hoy - it.dia in 1..240 && Vivos.hayFicha(c, it) }.groupBy { it.div }.mapValues { (_, x) -> (x.takeLast(3) + x.shuffled(kotlin.random.Random(1)).take(3)).distinct() }
        println("FR sin cubrir ${e.ligas.keys.filter { d -> e.partidos.any { it.div == d } && e.partidos.none { it.div == d && Vivos.hayFicha(c, it) } }}")
        var bien = 0; var total = 0
        runBlocking {
            for ((d, ps) in l) {
                val r = ps.map { p -> async(Dispatchers.IO) { p to runCatching { Vivos.ficha(c, p) } } }.awaitAll()
                val no = r.filter { (p, f) -> f.getOrNull()?.let { x -> x.vivo.local.goles == p.gl && x.vivo.visita.goles == p.gv || p.copa?.alargue != null } != true }
                total += r.size; bien += r.size - no.size
                println("FR $d ${r.size - no.size}/${r.size} jugadas=${r.map { it.second.getOrNull()?.jugadas?.size }} datos=${r.map { it.second.getOrNull()?.datos?.size }} ${no.map { (p, f) -> "${p.local}-${p.visita} ${LocalDate.ofEpochDay(p.dia.toLong())} ${p.gl}-${p.gv} → ${f.getOrNull()?.vivo?.let { "${it.local.goles}-${it.visita.goles}" } ?: f.exceptionOrNull()}" }}")
            }
        }
        println("FR total $bien/$total"); assertTrue(bien > total * .9)
    }
}
