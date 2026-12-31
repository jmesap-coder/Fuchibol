package com.fuchibol.app

import com.fuchibol.app.vivo.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class OncesTest {
    private fun j(i: Int, puesto: String) = Jugador("$i", "J$i", "J$i", "$i", puesto)
    private fun once(vararg p: String, f: String) = Once(f, p.mapIndexed { i, x -> j(i, x) }, emptyList())

    @Test fun cuotas() {
        assertEquals(.6, LectorOnces.implicita("-150")!!, 1e-9); assertEquals(.4, LectorOnces.implicita("+150")!!, 1e-9); assertEquals(.5, LectorOnces.implicita("EVEN")!!, 1e-9); assertNull(LectorOnces.implicita("OFF"))
        val o = kotlinx.serialization.json.Json.parseToJsonElement("""{"pickcenter":[null,{"provider":{"name":"X"},"homeTeamOdds":{"moneyLine":-195},"drawOdds":{"moneyLine":340.0},"awayTeamOdds":{"moneyLine":550},"moneyline":{"home":{"open":{"odds":"-150"}},"draw":{"open":{"odds":"+290"}},"away":{"open":{"odds":"OFF"}}}}]}""") as kotlinx.serialization.json.JsonObject
        val q = LectorOnces.cuotas(o)!!; assertEquals(1.0, q.ahora.sum(), 1e-9); assertEquals(.6343, q.ahora[0], .0005); assertNull(q.abrio)
    }
    @Test fun lineas() {
        val o = once("G", "CD-L", "CD-R", "LB", "RB", "AM", "LM", "RM", "F", "AM-L", "AM-R", f = "4-2-3-1")
        assertEquals(listOf(listOf("G"), listOf("LB", "CD-L", "CD-R", "RB"), listOf("LM", "RM"), listOf("AM-L", "AM", "AM-R"), listOf("F")), o.lineas.map { l -> l.map { it.puesto } })
        val x = once("G", "CD", "CD-L", "CD-R", "CM-L", "CM-R", "LM", "RM", "F", "CF-L", "CF-R", f = "3-4-2-1"); assertEquals(listOf(listOf("LM", "CM-L", "CM-R", "RM"), listOf("CF-L", "CF-R"), listOf("F")), x.lineas.drop(2).map { l -> l.map { it.puesto } })
    }
    @Test fun ausentes() {
        val a = once(*Array(11) { "F" }, f = ""); val b = a.copy(titulares = a.titulares.drop(1) + j(50, "F")); val c = LectorOnces.costumbre(listOf(a, a, a, b, b))!!
        assertEquals(listOf("0"), c.ausentes(b).map { it.id }); assertEquals(3, c.ausentes(b).single().veces); assertTrue(c.ausentes(a).isEmpty()); assertNull(LectorOnces.costumbre(listOf(a, a)))
    }
    /** En partidos reales el dibujo siempre tiene a los once, cada uno una vez, y recortar no cambia nada. */
    @Test fun reales() {
        val l = File(System.getenv("FUCHIBOL_VIVO") ?: return).listFiles()!!.filter { it.extension == "json" }; var n = 0
        for (x in l) { val f = LectorFicha.leer(x.readText()); for (o in listOfNotNull(f.onces.first, f.onces.second)) { n++; assertEquals(11, o.lineas.flatten().toSet().size); assertEquals("G", o.lineas[0].single().puesto) }; f.cuotas?.let { assertEquals(1.0, it.ahora.sum(), 1e-9) } }
        println("ONCES $n en ${l.size} partidos")
    }
}
