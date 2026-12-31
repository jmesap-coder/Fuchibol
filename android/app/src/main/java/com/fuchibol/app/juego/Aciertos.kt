package com.fuchibol.app.juego

import com.fuchibol.app.datos.*
import java.time.YearMonth

/** Un pronóstico ya resuelto, del modelo o de la persona. */
class Resuelto(val div: String, val mes: YearMonth, val acierto: Boolean, val exacto: Boolean)

/** Cuántos salieron. [div] nulo es el total. */
class Cuenta(val div: String?, val partidos: Int, val aciertos: Int, val exactos: Int) {
    val parte get() = if (partidos == 0) 0.0 else aciertos.toDouble() / partidos
    val parteExactos get() = if (partidos == 0) 0.0 else exactos.toDouble() / partidos
}

class Recuento(val total: Cuenta, val ligas: List<Cuenta>, val copas: List<Cuenta>)

private fun cuenta(div: String?, l: List<Resuelto>) = Cuenta(div, l.size, l.count { it.acierto }, l.count { it.exacto })

/** Recuento de un mes, o de todo si [mes] es nulo, en total y por liga o torneo, con las competencias en el orden de siempre. */
fun recuento(e: Estado, l: List<Resuelto>, mes: YearMonth?): Recuento {
    val x = if (mes == null) l else l.filter { it.mes == mes }
    val por = x.groupBy { it.div }.map { (d, y) -> cuenta(d, y) }.sortedWith(compareBy({ Estado.orden(it.div!!) }, { -it.partidos }, { it.div }))
    return Recuento(cuenta(null, x), por.filter { it.div in e.ligas }, por.filter { it.div !in e.ligas })
}

/** Partidos jugados después de entrenar el modelo, con lo que decía antes de cada uno. */
fun resueltosModelo(e: Estado): List<Resuelto> = e.registros.map { Resuelto(it.partido.div, YearMonth.from(it.partido.fechaLocal(ZONA)), it.acierto, it.exacto) }

/** Los pronósticos de la persona que ya se definieron. */
fun resueltosPropios(e: Estado, l: Collection<Pronostico>): List<Resuelto> = l.mapNotNull { p ->
    val r = e.buscar(p.clave)?.takeIf { it.jugado } ?: return@mapNotNull null
    val n = puntos(p.gl, p.gv, r); Resuelto(p.div, YearMonth.from(r.fechaLocal(ZONA)), n > 0, n == 3)
}
