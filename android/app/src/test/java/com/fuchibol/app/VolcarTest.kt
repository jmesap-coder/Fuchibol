package com.fuchibol.app

import com.fuchibol.app.datos.*
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Vuelca la fuerza de cada club antes de cada partido. La usa herramientas/copas.py para ajustar el modelo de copas. */
class VolcarTest {
    @Test fun volcar() {
        val destino = System.getenv("FUCHIBOL_VOLCAR"); Assume.assumeTrue(destino != null)
        val e = Estado.construir({ File("src/main/assets/datos/$it").readText() }, Fuentes(File(System.getenv("FUCHIBOL_BAJADO") ?: "/nada")).leer())
        File(destino!!).printWriter().use { w -> for (j in e.jugadosClubes) w.println("${j.comp}\t${j.dia}\t${j.local}\t${j.visita}\t${j.gl}\t${j.gv}\t${j.eloL}\t${j.eloV}") }
        File("$destino.actual").printWriter().use { w -> for ((k, c) in e.motor.clubes) w.println("$k\t${c.elo}\t${c.ultimo}\t${c.div}") }
    }
}
