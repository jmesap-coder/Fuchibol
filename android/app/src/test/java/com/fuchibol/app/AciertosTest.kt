package com.fuchibol.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AciertosTest {
    private val e by lazy { val a = ApplicationProvider.getApplicationContext<App>(); kotlinx.coroutines.runBlocking { a.repo.cargar() }; a.repo.estado.value!! }

    @Test fun elTotalEsLaSumaDeMesesYDeCompetencias() {
        val l = resueltosModelo(e); assertTrue(l.size > 500)
        val todo = recuento(e, l, null); assertEquals(l.size, todo.total.partidos); assertEquals(e.registros.count { it.acierto }, todo.total.aciertos); assertEquals(e.registros.count { it.exacto }, todo.total.exactos)
        val meses = l.map { it.mes }.distinct().map { recuento(e, l, it) }
        assertEquals(todo.total.aciertos, meses.sumOf { it.total.aciertos })
        for (r in meses + todo) { val x = r.ligas + r.copas; assertEquals(r.total.partidos, x.sumOf { it.partidos }); assertEquals(r.total.aciertos, x.sumOf { it.aciertos }); assertEquals(r.total.exactos, x.sumOf { it.exactos }); assertTrue(x.all { it.exactos <= it.aciertos && it.aciertos <= it.partidos }) }
    }

    @Test fun losPropiosCuentanSoloLosCerrados() {
        fun p(x: Partido, a: Int, b: Int) = Pronostico(e.clave(x), x.div, x.local, x.visita, x.dia, a, b, 0, 0)
        val j = e.partidos.last { it.jugado && it.div == "E0" && it.gl != it.gv }; val k = e.partidos.last { it.jugado && it.div == "SP1" && it.gl != it.gv }; val f = e.partidos.first { !it.jugado && it.div == "E0" }
        val r = recuento(e, resueltosPropios(e, listOf(p(j, j.gl!!, j.gv!!), p(k, k.gv!!, k.gl!!), p(f, 1, 0))), null)
        assertEquals(2, r.total.partidos); assertEquals(1, r.total.aciertos); assertEquals(1, r.total.exactos)
        assertEquals(listOf("E0" to 1, "SP1" to 0), r.ligas.map { it.div to it.aciertos }.sortedBy { it.first })
    }
}
