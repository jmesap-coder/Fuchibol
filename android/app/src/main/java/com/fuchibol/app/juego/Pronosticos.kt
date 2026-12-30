package com.fuchibol.app.juego

import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.signoDe
import kotlinx.serialization.json.*

/** Un marcador del usuario junto al que daba el modelo en ese momento. */
class Pronostico(val clave: String, val div: String, val local: String, val visita: String, val dia: Int, val gl: Int, val gv: Int, val ml: Int, val mv: Int)

/** 3 puntos por el marcador exacto, 1 por acertar quién gana o el empate. */
fun puntos(gl: Int, gv: Int, real: Partido): Int = when {
    gl == real.gl && gv == real.gv -> 3
    signoDe(gl, gv) == signoDe(real.gl!!, real.gv!!) -> 1
    else -> 0
}

fun aTexto(l: Collection<Pronostico>): String = buildJsonArray {
    for (p in l) add(buildJsonArray { add(p.clave); add(p.div); add(p.local); add(p.visita); add(p.dia); add(p.gl); add(p.gv); add(p.ml); add(p.mv) })
}.toString()

fun deTexto(t: String): List<Pronostico> = runCatching {
    Json.parseToJsonElement(t).jsonArray.map { e ->
        val a = e.jsonArray
        fun s(i: Int) = a[i].jsonPrimitive.content
        fun n(i: Int) = a[i].jsonPrimitive.int
        Pronostico(s(0), s(1), s(2), s(3), n(4), n(5), n(6), n(7), n(8))
    }
}.getOrDefault(emptyList())
