package com.fuchibol.app.motor

import kotlinx.serialization.json.*
import kotlin.math.*

class Torneo(val codigo: String, val nombre: String, val region: String, val conf: String, val slug: String, val nacional: Boolean = false) {
    /** Una supercopa son uno a tres partidos: sale en el calendario, pero no necesita página propia. */
    val supercopa get() = nacional && codigo !in COPAS_NACIONALES
    companion object {
        /** Partido suelto entre clubes de ligas distintas: no es un torneo real. */
        const val AMISTOSO = "INTER"
        /** Torneos cuya final se juega en cancha neutral, a partido único. */
        private val FINAL_NEUTRAL = setOf("UCL", "UEL", "UECL", "LIB", "SUD", "ACL")
        private val SEDE_FIJA = setOf("CWC", "INT", "USC")
        private val COPAS_NACIONALES = setOf("FAC", "EFL", "CDR", "DFB", "CIT", "CDF", "KNV", "TDP", "SCC", "SLC", "USO", "CDB", "CAR", "CCO")
        private val SIEMPRE_NEUTRAL = setOf("ECS", "SES", "SIT", "SFR", "SBR", "CAR", "SAR", "TCA", "SIN", "CMX")
        private val SEMIS_NEUTRAL = setOf("FAC", "SCC", "SLC")
        private val FINAL_NACIONAL = SEMIS_NEUTRAL + setOf("EFL", "CDR", "DFB", "CIT", "CDF", "KNV", "TDP", "CDB")
        /** Copas de un país en las que la llave se juega a ida y vuelta. */
        fun idaYVuelta(copa: String, etapa: String) = copa in setOf("CDB", "CCO", "SLG") || etapa == "semifinals"
        fun neutral(copa: String, etapa: String) = copa in SIEMPRE_NEUTRAL || (copa in FINAL_NACIONAL && etapa == "final") || (copa in SEMIS_NEUTRAL && etapa == "semifinals") || copa in SEDE_FIJA || (copa in FINAL_NEUTRAL && etapa == "final") || (copa == "ACL" && "final" in etapa)
    }
}

/**
 * Copas de un solo país. El club de liga entra con su Elo, que ya es común a todas las divisiones; el que viene de más abajo parte del
 * nivel típico de un club así en su país. Encima va un ajuste propio de cada club, que se sigue corrigiendo con cada resultado.
 */
class MotorNacional(json: JsonObject, private val vigente: (String) -> Club?) {
    private class Pais(val a: Double, val base: Double, val casa: Double, val nivel: Double)
    private val aprende = json.d("aprende")
    private val paises = json.getValue("paises").jsonObject.mapValues { it.value.jsonArray.let { v -> Pais(v.d(0), v.d(1), v.d(2), v.d(3)) } }
    private val ajuste = HashMap<String, Double>(); private val paisDe = HashMap<String, String>()
    init { for ((k, v) in json.getValue("clubes").jsonObject) { paisDe[k] = v.jsonArray.s(0); ajuste[k] = v.jsonArray.d(1) } }

    operator fun contains(pais: String) = pais in paises
    fun conoce(t: String) = t in ajuste
    /** País en cuyas copas juega el club, o null si no es de un país con copa. */
    fun pais(t: String): String? = paisDe[t] ?: t.substringBefore('|').takeIf { it in paises }
    fun anotar(t: String, pais: String) { paisDe[t] = pais }

    private fun fuerza(p: Pais, t: String) = (vigente(t)?.let { p.a * (it.elo - 1500) / 400 } ?: p.nivel) + (ajuste[t] ?: 0.0)
    /** En puntos de la liga de ese país. */
    fun indice(pais: String, t: String): Double = paises.getValue(pais).let { 1500 + 400 * fuerza(it, t) / it.a }

    fun goles(pais: String, local: String, visita: String, neutral: Boolean): Pair<Double, Double> {
        val p = paises.getValue(pais); val d = fuerza(p, local) - fuerza(p, visita) + if (neutral) 0.0 else p.casa
        return exp((p.base + d / 2).coerceIn(-6.0, 3.0)) to exp((p.base - d / 2).coerceIn(-6.0, 3.0))
    }

    fun registrar(pais: String, local: String, visita: String, neutral: Boolean, gl: Int, gv: Int) {
        val (lh, la) = goles(pais, local, visita, neutral); val g = aprende * ((gl - lh) - (gv - la)) / 2
        ajuste[local] = (ajuste[local] ?: 0.0) + g; ajuste[visita] = (ajuste[visita] ?: 0.0) - g
    }
}

/**
 * Compara clubes de ligas distintas. La fuerza de un club es la que tiene en su liga, más el nivel de su país, más un ajuste
 * propio que sale de cómo le ha ido en copas. A un club cuya liga no sigue la app solo le quedan los dos últimos.
 */
class MotorCopas(json: JsonObject, private val clubes: MotorClubes, nacional: JsonObject) {
    private val a = json.d("a"); private val aprende = json.d("aprende"); private val otro = json.d("otro")
    val cierre = json.i("cierre")
    private val base = json.getValue("base").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val casa = json.getValue("casa").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val paises = json.getValue("paises").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val ajuste = HashMap<String, Double>(); private val paisDe = HashMap<String, String>()
    val torneos: Map<String, Torneo> = json.getValue("copas").jsonObject.mapValues { (k, v) -> v.jsonArray.let { Torneo(k, it.s(0), it.s(1), it.s(2), it.s(3)) } } +
        nacional.getValue("copas").jsonObject.mapValues { (k, v) -> v.jsonArray.let { Torneo(k, it.s(0), "", it.s(1), it.s(2), true) } }
    /** Clubes que al cerrar los datos ya no jugaban en una liga seguida: su Elo quedó viejo y no se usa, salvo que vuelvan. */
    private val viejos = listOf(json, nacional).flatMap { o -> o.getValue("viejos").jsonArray.map { it.jsonPrimitive.content } }.toSet()
    private fun vigente(t: String): Club? = clubes.clubes[t]?.takeIf { t !in viejos || (it.ultimo ?: 0) > cierre }
    val nacional = MotorNacional(nacional, ::vigente)
    private val altura = json["altura"]?.jsonObject
    private val efectoAltura = altura?.d("efecto") ?: 0.0; private val desdeAltura = altura?.d("desde") ?: 0.0
    private val km = altura?.getValue("km")?.jsonObject?.mapValues { it.value.jsonPrimitive.double }.orEmpty()

    /** Kilómetros que sube el visitante por encima de lo que acostumbra, contados desde los 1.500 m. Solo se midió en las copas de la Conmebol. */
    fun sube(conf: String, local: String, visita: String, neutral: Boolean): Double =
        if (conf != "SA" || neutral) 0.0 else maxOf(0.0, (km[local] ?: 0.0) - maxOf(km[visita] ?: 0.0, desdeAltura))
    /** Altura en metros de la ciudad del club. */
    fun metros(t: String): Int = ((km[t] ?: 0.0) * 1000).roundToInt()

    init { for ((k, v) in json.getValue("clubes").jsonObject) { paisDe[k] = v.jsonArray.s(0); ajuste[k] = v.jsonArray.d(1) } }

    private fun pais(t: String) = paisDe[t] ?: nacional.pais(t) ?: t.substringBefore('|')
    /** Falso si es un club que nunca apareció en copas ni juega en una liga de la app: no hay con qué medirlo. */
    fun conoce(t: String) = t in ajuste || clubes.clubes.containsKey(t) || nacional.conoce(t)

    fun fuerza(t: String): Double {
        // el que solo se conoce por la copa de su país se compara con los clubes de su liga y de ahí pasa a la escala internacional
        if (t !in ajuste && vigente(t) == null) nacional.pais(t)?.let { p -> return a * (nacional.indice(p, t) - 1500) / 400 + (paises[p] ?: otro) }
        return (vigente(t)?.let { a * (it.elo - 1500) / 400 } ?: 0.0) + (paises[pais(t)] ?: otro) + (ajuste[t] ?: 0.0)
    }

    /** La misma fuerza en puntos, para mostrarla: 400 puntos valen lo mismo que en el ranking de una liga. */
    fun indice(t: String): Double = 1000 + 400 / a * fuerza(t)
    /** En la escala que corresponde: la de su liga en las copas de un país, la internacional en las demás. */
    fun indice(conf: String, t: String): Double = if (conf in nacional) nacional.indice(conf, t) else indice(t)

    private fun goles(conf: String, local: String, visita: String, neutral: Boolean): Pair<Double, Double> {
        if (conf in nacional) return nacional.goles(conf, local, visita, neutral)
        val d = fuerza(local) - fuerza(visita) + (if (neutral) 0.0 else casa.getValue(conf)) + efectoAltura * sube(conf, local, visita, neutral)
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
        return Prediccion(local, visita, p, lh, la, m, indice(conf, local), indice(conf, visita), p[1] >= clubes.umbralEmpate, emptyMap())
    }

    fun registrar(conf: String, local: String, visita: String, neutral: Boolean, gl: Int, gv: Int) {
        if (conf in nacional) return nacional.registrar(conf, local, visita, neutral, gl, gv)
        val (lh, la) = goles(conf, local, visita, neutral); val g = aprende * ((gl - lh) - (gv - la)) / 2
        ajuste[local] = (ajuste[local] ?: 0.0) + g; ajuste[visita] = (ajuste[visita] ?: 0.0) - g
    }

    private val regiones = mapOf("ARG" to "SA", "BRA" to "SA", "COL" to "SA", "USA" to "NA", "MEX" to "NA", "CHN" to "AS", "JPN" to "AS")
    /** Cómo se mide un cruce armado a mano: por la copa del país si son del mismo, por la confederación si coincide, o por el Mundial de Clubes. */
    fun conf(a: String, b: String): String { nacional.pais(a)?.let { if (it == nacional.pais(b)) return it }; val x = regionDe(a); return if (x == regionDe(b)) x else "FI" }
    private val porTorneo = HashMap<String, String>()
    fun anotarRegion(t: String, conf: String) { if (conf in nacional) nacional.anotar(t, conf) else if (conf != "FI") porTorneo[t] = conf }
    private fun regionDe(t: String) = porTorneo[t] ?: regiones[pais(t)] ?: "EU"
}
