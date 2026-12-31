package com.fuchibol.app.motor

import kotlinx.serialization.json.*
import java.time.LocalDate
import kotlin.math.*

/** Réplica en Kotlin de modelo_clubes/clubes/features.py. Las pruebas de paridad comparan ambos número a número. */
class Liga(val codigo: String, o: JsonObject) {
    val pais = o.s("pais"); val nivel = o.i("nivel"); val nombre = o.s("nombre"); val region = o.s("region")
    val calendario = o.getValue("calendario").jsonPrimitive.boolean
    /** Último día con resultados dentro del modelo entrenado. */
    val cierre: Int? = o.getValue("ultima").jsonPrimitive.intOrNull
    var ultima: Int? = cierre
    var ha = o.d("ha"); var mu = o.d("mu"); var hadv = o.d("hadv")
    var smu = o.d("smu"); var shadv = o.d("shadv")
    var empates = o.d("empates"); var locales = o.d("locales")
    /** Media y localía de la liga en tiros totales y córners, o null si nunca se han contado. */
    val conteos: Array<DoubleArray?> = o.getValue("conteos").jsonArray.map { it as? JsonArray }.map { a -> a?.let { doubleArrayOf(it.d(0), it.d(1)) } }.toTypedArray()
    val plantel = LinkedHashMap<String, Int>()
    /** Torneos cortos: el cambio de temporada se detecta por la pausa, no por la fecha. */
    val torneosCortos = codigo == "ARG" || codigo == "MEX" || codigo == "COL"

    /**
     * Temporada con la que se identifica un partido, o -1 si hay que identificarlo por la fecha. En Escocia, Irlanda, Suiza y
     * otras, dos equipos se enfrentan más de una vez en la misma cancha por temporada: no se puede dar por repetido el segundo.
     */
    fun temporadaUnica(dia: Int) = if (codigo in IDA_Y_VUELTA) temporada(dia) else -1

    fun temporada(dia: Int): Int {
        if (torneosCortos) return -1
        val f = LocalDate.ofEpochDay(dia.toLong())
        return if (calendario || f.monthValue >= 7) f.year else f.year - 1
    }

    private companion object {
        /** Ligas de ida y vuelta con calendario completo de otra fuente, donde un partido puede cambiar de fecha. */
        val IDA_Y_VUELTA = setOf("E0", "E1", "SP1", "I1", "D1", "F1", "N1", "P1", "BRA")
    }
}

/** Ataque y defensa de un equipo en algo que se cuenta en cada partido: tiros totales o córners. */
class Conteo(var att: Double = 0.0, var dfn: Double = 0.0, var n: Int = 0, var temp: Int? = null) { fun copia() = Conteo(att, dfn, n, temp) }

class Club(
    var elo: Double, var att: Double, var dfn: Double, var satt: Double, var sdfn: Double, var sn: Int,
    var piH: Double, var piA: Double, var forma: Double, var empates: Double, var ultimo: Int?, var temp: Int,
    var div: String, var previos: Int, var enTemp: Int, var ptsTemp: Double, var gd5: List<Int>,
    var recientes: List<Int>,
    val conteos: List<Conteo> = listOf(Conteo(), Conteo()),
) {
    fun copia() = Club(elo, att, dfn, satt, sdfn, sn, piH, piA, forma, empates, ultimo, temp, div, previos, enTemp, ptsTemp, gd5, recientes, conteos.map { it.copia() })
}

class MotorClubes(json: JsonObject) {
    private val hp = json.getValue("hp").jsonObject.mapValues { it.value.jsonPrimitive.double }
    private val general = Lineal(json.getValue("general").jsonObject)
    private val colombia = Lineal(json.getValue("colombia").jsonObject)
    private val goles = json.vector("goles")
    private val rho = json.d("rho")
    private val hpConteo = json.getValue("conteo").jsonObject.mapValues { it.value.jsonPrimitive.double }
    val umbralEmpate = json.d("umbralEmpate")
    val ligas: Map<String, Liga> = json.getValue("ligas").jsonObject.mapValues { Liga(it.key, it.value.jsonObject) }
    val clubes = HashMap<String, Club>()
    private val h2h = HashMap<Pair<String, String>, List<IntArray>>()

    init {
        for ((t, v) in json.getValue("equipos").jsonObject) {
            val a = v.jsonArray
            clubes[t] = Club(a.d(0), a.d(1), a.d(2), a.d(3), a.d(4), a.i(5), a.d(6), a.d(7), a.d(8), a.d(9), a.i(10), a.i(11), a.s(12),
                a.i(13), a.i(14), a.d(15), a[16].jsonArray.map { it.jsonPrimitive.int },
                a[17].jsonArray.map { it.jsonPrimitive.int },
                a[18].jsonArray.map { it as? JsonArray }.map { q -> if (q == null) Conteo() else Conteo(q.d(0), q.d(1), q.i(2), q.i(3)) })
        }
        for (e in json.getValue("h2h").jsonArray) {
            val a = e.jsonArray
            h2h[a.s(0) to a.s(1)] = a[2].jsonArray.map { x -> intArrayOf(x.jsonArray.i(0), x.jsonArray.i(1)) }
        }
        for ((d, q) in json.getValue("planteles").jsonObject)
            for ((t, f) in q.jsonObject) ligas.getValue(d).plantel[t] = f.jsonPrimitive.int
    }

    private fun mediaLiga(l: Liga, dia: Int): Pair<Double, Int> {
        var s = 0.0; var n = 0
        for ((t, f) in l.plantel) if (dia - f < 400) clubes[t]?.let { s += it.elo; n++ }
        return (if (n > 0) s / n else 0.0) to n
    }

    /** 0 sigue igual, 1 nuevo, 2 ascendido, 3 descendido */
    private fun llega(t: String, l: Liga, temp: Int, dia: Int): Int {
        val c = clubes[t]
        if (c == null) {
            val (m, n) = mediaLiga(l, dia)
            val cp = hp.getValue("pois_cambio"); val pc = hp.getValue("pi_cambio")
            clubes[t] = Club(if (n >= 6) m - hp.getValue("elo_new_delta") else 1500.0 - 100 * (l.nivel - 1), -cp, -cp, 0.0, 0.0, 0,
                -pc, -pc, 0.0, 0.26, null, temp, l.codigo, 0, 0, 0.0, emptyList(), emptyList())
            return 1
        }
        val pausa = c.ultimo?.let { dia - it } ?: 999
        if ((temp == -1 || c.temp != temp) && pausa >= hp.getValue("gap_temporada")) {
            val (m, n) = mediaLiga(l, dia)
            if (n >= 6) c.elo = m + (c.elo - m) * (1 - hp.getValue("elo_reg"))
            val r = 1 - hp.getValue("pois_reg"); c.att *= r; c.dfn *= r
            val q = 1 - hp.getValue("sot_reg"); c.satt *= q; c.sdfn *= q
            c.enTemp = 0; c.ptsTemp = 0.0
        }
        c.temp = temp
        if (c.div == l.codigo) return 0
        val s = if (l.nivel < ligas.getValue(c.div).nivel) 1 else -1
        c.elo -= s * hp.getValue("elo_cambio")
        c.att = -s * hp.getValue("pois_cambio"); c.dfn = c.att
        c.piH = -s * hp.getValue("pi_cambio"); c.piA = c.piH
        c.satt = 0.0; c.sdfn = 0.0; c.sn = 0; c.div = l.codigo
        return if (s == 1) 2 else 3
    }

    private fun piGd(r: Double) = sign(r) * (10.0.pow(abs(r) / 3.0) - 1)

    /** Variables previas al partido. Modifica el estado solo por altas y cambios de temporada. */
    fun variables(dia: Int, div: String, local: String, visita: String): Map<String, Double> {
        val l = ligas.getValue(div); val temp = l.temporada(dia)
        val eh = llega(local, l, temp, dia); val ea = llega(visita, l, temp, dia)
        val h = clubes.getValue(local); val a = clubes.getValue(visita)
        val lh = exp(l.mu + l.hadv + h.att - a.dfn); val la = exp(l.mu + a.att - h.dfn)
        val hayTiros = !l.smu.isNaN() && h.sn >= 8 && a.sn >= 8
        val logSot = if (hayTiros) (l.shadv + h.satt - a.sdfn) - (a.satt - h.sdfn) else 0.0
        // tiros totales y córners: la fuerza se acerca a la media al empezar cada temporada
        val conteos = (0..1).map { k ->
            val ch = h.conteos[k]; val ca = a.conteos[k]
            for (c in listOf(ch, ca)) { if (c.temp != null && c.temp != temp) { val r = 1 - hpConteo.getValue("reg"); c.att *= r; c.dfn *= r }; c.temp = temp }
            l.conteos[k]?.takeIf { ch.n >= hpConteo.getValue("nmin") && ca.n >= hpConteo.getValue("nmin") }?.let { (it[1] + ch.att - ca.dfn) - (ca.att - ch.dfn) }
        }
        fun descanso(c: Club) = c.ultimo?.let { min(dia - it, 30) }?.toDouble() ?: 30.0
        fun n30(c: Club) = c.recientes.count { dia - it <= 30 }.toDouble()
        val (dir, sg) = par(local, visita)
        val cruces = h2h[dir].orEmpty().filter { dia - it[0] < 5 * 365 }
        val gdCruces = if (cruces.isEmpty()) 0.0 else sg * cruces.map { it[1] }.average()
        fun g5(c: Club) = if (c.gd5.isEmpty()) 0.0 else c.gd5.average()
        fun ppg(c: Club) = c.ptsTemp / c.enTemp
        val eloD = (h.elo - a.elo + l.ha) / 400; val logLam = ln(lh / la); val minTemp = min(h.enTemp, a.enTemp)
        fun b(x: Boolean) = if (x) 1.0 else 0.0
        return mapOf(
            "elo_d" to eloD, "abs_elo_d" to abs(eloD), "log_lam" to logLam, "lam_tot" to lh + la, "abs_log_lam" to abs(logLam),
            "sot_ok" to b(hayTiros), "log_sot" to logSot, "pi_gd" to piGd(h.piH) - piGd(a.piA), "forma_d" to h.forma - a.forma,
            "gd5_d" to g5(h) - g5(a), "ppg_d" to if (minTemp >= 3) ppg(h) - ppg(a) else 0.0,
            "drawr" to (h.empates + a.empates) / 2, "rest_d" to ln(1 + descanso(h)) - ln(1 + descanso(a)), "n30_d" to n30(h) - n30(a),
            "lg_draw" to l.empates, "lg_home" to l.locales, "lg_goles" to 2 * exp(l.mu),
            "h2h_gd" to gdCruces.coerceIn(-3.0, 3.0) * min(cruces.size, 6) / 6, "inicio_temp" to b(minTemp < 5),
            "asc_d" to b(eh == 2) - b(ea == 2) + b(ea == 3) - b(eh == 3), "nivel" to l.nivel.toDouble(), "sam" to b(l.region == "SAM"),
            "sh_ok" to b(conteos[0] != null), "log_sh" to (conteos[0] ?: 0.0), "co_ok" to b(conteos[1] != null), "log_co" to (conteos[1] ?: 0.0),
            // para explicar la predicción
            "lam_h" to lh, "lam_a" to la, "elo_h" to h.elo, "elo_a" to a.elo, "ha" to l.ha, "forma_h" to h.forma, "forma_a" to a.forma,
            "gd5_h" to g5(h), "gd5_a" to g5(a), "cruces" to cruces.size.toDouble(), "gd_cruces" to gdCruces,
            "previos" to min(h.previos, a.previos).toDouble(),
        )
    }

    private fun par(a: String, b: String) = if (a < b) (a to b) to 1 else (b to a) to -1

    fun probabilidades(div: String, x: Map<String, Double>) = (if (div == "COL") colombia else general).probabilidades(x)

    /** Predice sin alterar el estado: lo que cambie por altas o cambios de temporada se restaura al terminar. */
    @Synchronized
    fun predecir(dia: Int, div: String, local: String, visita: String): Prediccion {
        val l = ligas.getValue(div); val h = clubes[local]?.copia(); val a = clubes[visita]?.copia()
        try {
            return armar(div, local, visita, variables(dia, div, local, visita))
        } finally {
            if (h == null) clubes.remove(local) else clubes[local] = h
            if (a == null) clubes.remove(visita) else clubes[visita] = a
        }
    }

    fun armar(div: String, local: String, visita: String, x: Map<String, Double>): Prediccion {
        val p = probabilidades(div, x)
        val f = doubleArrayOf(1.0, ln(x.getValue("lam_h")), ln(x.getValue("lam_a")), x.getValue("elo_d"), x.getValue("pi_gd"),
            x.getValue("log_sot"), x.getValue("sot_ok"))
        var gh = 0.0; var ga = 0.0
        for (k in f.indices) { gh += f[k] * goles[k]; ga += f[k] * goles[k + f.size] }
        val lh = exp(gh); val la = exp(ga)
        return Prediccion(local, visita, p, lh, la, matrizMarcadores(lh, la, rho, p), x.getValue("elo_h"), x.getValue("elo_a"),
            p[1] >= umbralEmpate, x)
    }

    /** Incorpora un resultado. Debe llamarse después de [variables] para el mismo partido. */
    fun registrar(dia: Int, div: String, local: String, visita: String, gl: Int, gv: Int, tirosL: Int?, tirosV: Int?, remates: Pair<Int, Int>? = null, corners: Pair<Int, Int>? = null) {
        val l = ligas.getValue(div); val h = clubes.getValue(local); val a = clubes.getValue(visita); val gd = gl - gv
        val e = 1 / (1 + 10.0.pow(-(h.elo + l.ha - a.elo) / 400)); val s = if (gd > 0) 1.0 else if (gd == 0) 0.5 else 0.0
        val k = hp.getValue("elo_k"); val mult = if (gd != 0) ln(1.0 + abs(gd)) + 1 else 1.0
        val delta = k * mult * (s - e); h.elo += delta; a.elo -= delta; l.ha += hp.getValue("elo_ha_eta") * k * (s - e)
        val lh = exp(l.mu + l.hadv + h.att - a.dfn); val la = exp(l.mu + a.att - h.dfn)
        val eta = hp.getValue("pois_eta"); val rh = gl - lh; val ra = gv - la
        h.att += eta * rh; a.dfn -= eta * rh; a.att += eta * ra; h.dfn -= eta * ra
        val el = hp.getValue("pois_eta_liga"); l.mu += el * (rh + ra) / 2; l.hadv += el * (rh - ra) / 2
        if (tirosL != null && tirosV != null) {
            val smu = if (l.smu.isNaN()) ln(4.0) else l.smu
            val sh = exp(smu + l.shadv + h.satt - a.sdfn); val sa = exp(smu + a.satt - h.sdfn)
            val es = hp.getValue("sot_eta") / 4; val th = tirosL - sh; val ta = tirosV - sa
            h.satt += es * th; a.sdfn -= es * th; a.satt += es * ta; h.sdfn -= es * ta
            l.smu = smu + el / 4 * (th + ta) / 2; l.shadv += el / 4 * (th - ta) / 2; h.sn++; a.sn++
        }
        for ((i, v) in listOf(remates, corners).withIndex()) {
            if (v == null) continue
            val q = l.conteos[i] ?: doubleArrayOf(ln(max((v.first + v.second) / 2.0, 1.0)), 0.1).also { l.conteos[i] = it }; val ch = h.conteos[i]; val ca = a.conteos[i]
            val mh = exp(q[0] + q[1] + ch.att - ca.dfn); val ma = exp(q[0] + ca.att - ch.dfn)
            val rh2 = (v.first - mh) / max(mh, 1.0); val ra2 = (v.second - ma) / max(ma, 1.0); val et = hpConteo.getValue("eta"); val el2 = hpConteo.getValue("eta_l")
            ch.att += et * rh2; ca.dfn -= et * rh2; ca.att += et * ra2; ch.dfn -= et * ra2
            q[0] += el2 * (rh2 + ra2) / 2; q[1] += el2 * (rh2 - ra2) / 2; ch.n++; ca.n++
        }
        val err = gd - (piGd(h.piH) - piGd(a.piA)); val dh = hp.getValue("pi_lam") * 3 * log10(1 + abs(err)) * sign(err)
        val gam = hp.getValue("pi_gam"); h.piH += dh; h.piA += gam * dh; a.piA -= dh; a.piH -= gam * dh
        val ph = if (gd > 0) 3 else if (gd == 0) 1 else 0; val pa = if (gd < 0) 3 else if (gd == 0) 1 else 0
        val al = hp.getValue("forma_alpha")
        h.forma = (1 - al) * h.forma + al * (ph - 3 * e); a.forma = (1 - al) * a.forma + al * (pa - (3 - 3 * e))
        val x = if (gd == 0) 1.0 else 0.0
        h.empates = 0.95 * h.empates + 0.05 * x; a.empates = 0.95 * a.empates + 0.05 * x
        val la2 = hp.getValue("liga_alpha")
        l.empates = (1 - la2) * l.empates + la2 * x; l.locales = (1 - la2) * l.locales + la2 * (if (gd > 0) 1.0 else 0.0)
        for ((t, c, g, p) in listOf(Fila(local, h, gd, ph), Fila(visita, a, -gd, pa))) {
            c.ultimo = dia; c.recientes = (c.recientes + dia).takeLast(12); c.previos++; c.enTemp++; c.ptsTemp += p
            c.gd5 = (c.gd5 + g).takeLast(5); l.plantel[t] = dia
        }
        val (dir, sg) = par(local, visita); h2h[dir] = (h2h[dir].orEmpty() + intArrayOf(dia, sg * gd)).takeLast(6)
        l.ultima = max(l.ultima ?: 0, dia)
    }

    private data class Fila(val t: String, val c: Club, val gd: Int, val pts: Int)
}
