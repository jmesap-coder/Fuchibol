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
