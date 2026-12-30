package com.fuchibol.app

import com.fuchibol.app.vivo.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** El relato y las estadísticas de partidos reales de la fuente. */
class FichaTest {
    private fun texto(id: String) = javaClass.getResource("/vivo/$id.json")!!.readText()
    private val goles = setOf(Clave.GOL, Clave.GOL_PENAL, Clave.AUTOGOL)

    private fun revisar(t: String): Ficha {
        val f = LectorFicha.leer(t); val id = f.vivo.id
        assertEquals("recortar no pierde nada $id", f, LectorFicha.leer(LectorFicha.recortar(t)))
        val g = f.jugadas.filter { it.clave in goles }
        assertEquals("goles $id", f.vivo.local.goles + f.vivo.visita.goles, g.size)
        if (g.isNotEmpty()) assertEquals("marcador $id", f.vivo.local.goles to f.vivo.visita.goles, g.last().van)
        assertTrue("autor $id", g.all { it.jugador.isNotBlank() && it.minuto.isNotBlank() && it.lado >= 0 })
        assertTrue("cambios $id", f.jugadas.filter { it.clave == Clave.CAMBIO }.all { it.jugador.isNotBlank() && it.otro.isNotBlank() && it.lado >= 0 })
        assertEquals("rojas $id", f.vivo.sucesos.count { it.tipo == Tipo.ROJA }, f.jugadas.count { it.clave == Clave.ROJA || it.clave == Clave.SEGUNDA })
        assertEquals("final $id", if (f.vivo.terminado) 1 else 0, f.jugadas.count { it.jugador == "Final" }); if (f.vivo.terminado) assertEquals("Final", f.jugadas.last().jugador)
        f.datos.firstOrNull { it.nombre == "Posesión" }?.let { assertEquals("posesión $id", 100.0, it.local + it.visita, 1.0) }
        f.jugadas.filter { it.clave != Clave.CORTE && '+' !in it.minuto }.mapNotNull { ordenDe(it.minuto) }.let { assertEquals("orden $id", it.sorted(), it) }
        assertTrue("porcentajes $id", f.datos.filter { it.porcentaje }.all { it.local in 0.0..100.0 && it.visita in 0.0..100.0 })
        return f
    }

    @Test fun reales() { for (id in listOf("401879190", "401879201", "401934688", "401937810", "401940757")) revisar(texto(id)).let { assertTrue(it.datos.size >= 14) } }

    @Test fun tanda() {
        val f = revisar(texto("401940757")); val (a, b) = f.tanda!!
        assertEquals(3, a.count { it.entro }); assertEquals(4, b.count { it.entro })
    }

    /** Con FUCHIBOL_VIVO=<carpeta de detalles> repite la revisión en todos los partidos que haya. */
    @Test fun muchosPartidos() {
        val dir = System.getenv("FUCHIBOL_VIVO"); assumeTrue(dir != null)
        val l = File(dir!!).listFiles().orEmpty().map { revisar(it.readText()) }; println("FICHAS ${l.size} · ${l.flatMap { it.jugadas }.groupingBy { it.clave }.eachCount()} · ${l.groupingBy { it.datos.size }.eachCount()}")
        for (j in l.flatMap { it.jugadas }.filter { it.clave == Clave.GOL_ANULADO || it.clave == Clave.PENAL || it.clave == Clave.SIN_PENAL }) println("  $j")
    }
}
