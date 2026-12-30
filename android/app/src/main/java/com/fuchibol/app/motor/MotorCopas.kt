package com.fuchibol.app.motor

import kotlinx.serialization.json.*
import kotlin.math.*

class Torneo(val codigo: String, val nombre: String, val region: String, val conf: String, val slug: String) {
    companion object {
        /** Partido suelto entre clubes de ligas distintas: no es un torneo real. */
        const val AMISTOSO = "INTER"
        /** Torneos cuya final se juega en cancha neutral, a partido único. */
        private val FINAL_NEUTRAL = setOf("UCL", "UEL", "UECL", "LIB", "SUD", "ACL")
        private val SEDE_FIJA = setOf("CWC", "INT", "USC")
        fun neutral(copa: String, etapa: String) = copa in SEDE_FIJA || (copa in FINAL_NEUTRAL && etapa == "final") || (copa == "ACL" && "final" in etapa)
    }
}

/**
 * Compara clubes de ligas distintas. La fuerza de un club es la que tiene en su liga, más el nivel de su país, más un ajuste
 * propio que sale de cómo le ha ido en copas. A un club cuya liga no sigue la app solo le quedan los dos últimos.
 */
class MotorCopas(json: JsonObject, private val clubes: MotorClubes) {
    private val a = json.d("a"); private val aprende = json.d("aprende"); private val otro = json.d("otro")
    val cierre = json.i("cierre")
    private val base = json.getValue("base").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val casa = json.getValue("casa").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val paises = json.getValue("paises").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val ajuste = HashMap<String, Double>(); private val paisDe = HashMap<String, String>()
    val torneos: Map<String, Torneo> = json.getValue("copas").jsonObject.mapValues { (k, v) -> v.jsonArray.let { Torneo(k, it.s(0), it.s(1), it.s(2), it.s(3)) } }

    init { for ((k, v) in json.getValue("clubes").jsonObject) { paisDe[k] = v.jsonArray.s(0); ajuste[k] = v.jsonArray.d(1) } }

    private fun pais(t: String) = paisDe[t] ?: t.substringBefore('|')
    /** Falso si es un club que nunca apareció en copas ni juega en una liga de la app: no hay con qué medirlo. */
    fun conoce(t: String) = t in ajuste || clubes.clubes.containsKey(t)

    fun fuerza(t: String): Double = (clubes.clubes[t]?.let { a * (it.elo - 1500) / 400 } ?: 0.0) + (paises[pais(t)] ?: otro) + (ajuste[t] ?: 0.0)

    /** La misma fuerza en puntos, para mostrarla: 400 puntos valen lo mismo que en el ranking de una liga. */
    fun indice(t: String): Double = 1000 + 400 / a * fuerza(t)

    private fun goles(conf: String, local: String, visita: String, neutral: Boolean): Pair<Double, Double> {
        val d = fuerza(local) - fuerza(visita) + if (neutral) 0.0 else casa.getValue(conf)
        val b = base.getValue(conf)
        return exp((b + d / 2).coerceIn(-6.0, 3.0)) to exp((b - d / 2).coerceIn(-6.0, 3.0))
    }

    /** Resultado a los 90 minutos. */
    fun predecir(conf: String, local: String, visita: String, neutral: Boolean): Prediccion {
        val (lh, la) = goles(conf, local, visita, neutral)
        val m = matrizMarcadores(lh, la, 0.0, null); val p = DoubleArray(3)
        for (i in 0..10) for (j in 0..10) p[signoDe(i, j)] += m[i][j]
        val s = p.sum(); for (i in 0..2) p[i] /= s
        for (f in m) for (j in f.indices) f[j] /= s
        return Prediccion(local, visita, p, lh, la, m, indice(local), indice(visita), p[1] >= clubes.umbralEmpate, emptyMap())
    }

    fun registrar(conf: String, local: String, visita: String, neutral: Boolean, gl: Int, gv: Int) {
        val (lh, la) = goles(conf, local, visita, neutral); val g = aprende * ((gl - lh) - (gv - la)) / 2
        ajuste[local] = (ajuste[local] ?: 0.0) + g; ajuste[visita] = (ajuste[visita] ?: 0.0) - g
    }

    private val regiones = mapOf("ARG" to "SA", "BRA" to "SA", "COL" to "SA", "USA" to "NA", "MEX" to "NA", "CHN" to "AS", "JPN" to "AS")
    /** Confederación de un cruce armado a mano: la de los dos si coincide; si no, la del Mundial de Clubes. */
    fun conf(a: String, b: String): String { val x = regionDe(a); return if (x == regionDe(b)) x else "FI" }
    private val porTorneo = HashMap<String, String>()
    fun anotarRegion(t: String, conf: String) { if (conf != "FI") porTorneo[t] = conf }
    private fun regionDe(t: String) = porTorneo[t] ?: regiones[pais(t)] ?: "EU"
}
