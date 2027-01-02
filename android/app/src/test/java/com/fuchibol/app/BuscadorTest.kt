package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import org.junit.Assert.*
import org.junit.Test

class BuscadorTest {
    @Test fun encuentra() {
        val e = Estado.construir(::leerDato, Bajados()); val b = Buscador(e)
        for ((q, k) in listOf("champions" to "UCL", "betplay" to "COL", "Liga española" to "SP1", "copa del rey" to "CDR", "pokal" to "DFB", "copa de alemania" to "DFB", "fa cup" to "FAC", "holanda" to "N1", "brasileirao" to "BRA", "mls" to "USA", "seleccion" to MUNDO, "ranking fifa" to MUNDO, "libertadores" to "LIB", "méxico" to "MEX", "premier" to "E0", "bundesliga" to "D1", "serie a" to "I1", "segunda españa" to "SP2", "escocia" to "SC0"))
            assertEquals(q, k, b.buscar(q).firstOrNull()?.codigo)
        assertEquals(listOf("COL", "CCO"), b.buscar("colombia").map { it.codigo }.take(2))
        val r = b.buscar("real madrid"); println("BUSCAR " + r.map { it.codigo + ":" + it.por }); assertTrue(r.map { it.codigo }.take(4).containsAll(listOf("SP1", "CDR", "UCL")) && r[0].por == "Real Madrid")
        println("BUSCAR millonarios " + b.buscar("millonarios").map { it.codigo }); println("BUSCAR barcelona " + b.buscar("barcelona").map { it.codigo + ":" + it.por })
        for (x in listOf("nacional", "nac", "america", "santa fe", "junior")) { val l = b.buscar(x); println("BUSCAR $x " + l.map { it.codigo + ":" + it.por }); assertEquals(x, "COL", l[0].codigo) }
        assertEquals("ESP", e.ligas.getValue(b.buscar("barcelona")[0].codigo).pais); assertEquals("E0", b.buscar("manchester")[0].codigo)
        assertTrue(b.buscar("zzzz").isEmpty() && b.buscar("  ").isEmpty())
        assertEquals(b.todas.size, b.grupos.sumOf { it.tablas.size }); assertEquals(b.todas.size, b.todas.map { it.codigo }.toSet().size)
        println("BUSCAR " + b.grupos.map { g -> g.lugar + g.tablas.map { it.nombre } })
    }
}
