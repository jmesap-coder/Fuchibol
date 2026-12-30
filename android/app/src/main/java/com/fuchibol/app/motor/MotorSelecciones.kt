package com.fuchibol.app.motor

import kotlinx.serialization.json.*
import kotlin.math.*

/** Réplica en Kotlin de modelo_elite/futbol/features.py y sistema.py. */
class Seleccion(val clave: String, a: JsonArray) {
    val nombre = a.s(0); val bandera: String? = a[1].jsonPrimitive.contentOrNull; val fifa = a[2].jsonPrimitive.boolean; val conf = a.s(3)
    var elo = a.d(4); var att = a.d(5); var dfn = a.d(6)
    /** goles a favor, en contra, puntos, empate, residuo de Elo, Elo del rival (últimos 20) */
    var hist: List<DoubleArray> = a[7].jsonArray.map { it.jsonArray.dobles() }
    var n = a.i(8); var mundiales = a.i(9); var ultimo = a.i(10)
    val rol = a[11].jsonArray.dobles()
    var fuerte = a.d(12); var torneo = a.s(13); var enTorneo = a.i(14); var ultimoTorneo = a.i(15)
}

class MotorSelecciones(json: JsonObject) {
    private val ventaja = json.d("homeAdv"); private val tasa = json.d("goalLr"); private val escalaK = json.d("kScale")
    private var mu = json.d("mu"); private var hg = json.d("hg")
    val cierre = json.i("ultima"); var ultima = cierre
    val umbralEmpate = json.d("umbralEmpate")
    private val modelo = Lineal(json.getValue("modelo").jsonObject)
    private val goles = Lineal(json.getValue("goles").jsonObject)
    private val rho = json.getValue("goles").jsonObject.d("rho")
    private val valor = json.getValue("valor").jsonObject.mapValues { it.value.jsonArray.i(0) to it.value.jsonArray.d(1) }
    val equipos: Map<String, Seleccion> = json.getValue("equipos").jsonObject.mapValues { Seleccion(it.key, it.value.jsonArray) }
    val torneos: List<Pair<String, String>> = json.getValue("torneos").jsonArray.map { it.jsonArray.s(0) to it.jsonArray.s(1) }
    private val h2h = HashMap<Pair<String, String>, List<IntArray>>()
    /** Partidos de las últimas semanas ya incluidos en el modelo: no se procesan dos veces. */
    private val vistos = json.getValue("vistos").jsonArray.map { val a = it.jsonArray; Triple(a.i(0), a.s(1), a.s(2)) }.toHashSet()

    init {
        for (e in json.getValue("h2h").jsonArray) {
            val a = e.jsonArray
            h2h[a.s(0) to a.s(1)] = a[2].jsonArray.map { x -> intArrayOf(x.jsonArray.i(0), x.jsonArray.i(1)) }
        }
    }

    private val finales = setOf("Copa América", "UEFA Euro", "African Cup of Nations", "AFC Asian Cup", "Gold Cup",
        "CONCACAF Championship", "Oceania Nations Cup", "Confederations Cup")

    private fun importancia(t: String) = when {
        t == "FIFA World Cup" -> 5
        t in finales -> 4
        "Nations League" in t -> 3
        "qualification" in t -> 2
        t == "Friendly" -> 0
        else -> 1
    }

    private fun variables(local: String, visita: String, dia: Int, sede: Int, torneo: String): Map<String, Double> {
        val e = equipos.getValue(local); val a = equipos.getValue(visita); val imp = importancia(torneo)
        val lh = exp(mu + e.att - a.dfn + hg * sede); val la = exp(mu + a.att - e.dfn - hg * sede)
        val f = HashMap<String, Double>()
        fun b(x: Boolean) = if (x) 1.0 else 0.0
        val d = e.elo - a.elo + ventaja * sede
        f["elo_diff"] = d; f["abs_elo_diff"] = abs(d); f["elo_mean"] = (e.elo + a.elo) / 2
        f["xg_h"] = lh; f["xg_a"] = la; f["log_xg_ratio"] = ln(lh / la); f["xg_total"] = lh + la
        f["venue"] = sede.toDouble(); f["imp"] = imp.toDouble(); f["same_conf"] = b(e.conf == a.conf)
        var fase = 0
        for ((s, t, r) in listOf(Triple("h", e, sede), Triple("a", a, -sede))) {
            fun media(n: Int, g: (DoubleArray) -> Double) = t.hist.takeLast(n).let { q -> if (q.isEmpty()) Double.NaN else q.sumOf(g) / q.size }
            for (w in intArrayOf(3, 5, 10)) { f["ppg${w}_$s"] = media(w) { it[2] }; f["gd${w}_$s"] = media(w) { it[0] - it[1] } }
            f["gf10_$s"] = media(10) { it[0] }; f["ga10_$s"] = media(10) { it[1] }
            f["res10_$s"] = media(10) { it[4] }; f["oppelo10_$s"] = media(10) { it[5] }
            f["gdrol_$s"] = t.rol[1 - r]; f["resfuerte_$s"] = t.fuerte
            f["exp_$s"] = ln(1.0 + t.n); f["wc_$s"] = t.mundiales.toDouble()
            val tn = if (t.torneo == torneo && dia - t.ultimoTorneo <= 45 && imp >= 3) t.enTorneo + 1 else 1
            f["tn_$s"] = tn.toDouble(); fase = max(fase, tn)
            for (c in listOf("UEFA", "CONMEBOL", "CONCACAF", "CAF", "AFC", "OFC")) f["conf_${c}_$s"] = b(t.conf == c)
            // En el modelo original la tasación caduca a los dos meses del último corte; aquí se conserva un año.
            val v = valor[t.clave]?.takeIf { dia - it.first <= 365 }
            f["svok_$s"] = b(v != null); f["lsv_$s"] = v?.second ?: Double.NaN
        }
        f["fase_ko"] = b(imp >= 4 && fase >= 4)
        val s = if (local < visita) 1 else -1
        val q = h2h[if (s == 1) local to visita else visita to local].orEmpty().filter { dia - it[0] <= 365 * 15 }
        f["cruces"] = q.size.toDouble(); f["gd_cruces"] = if (q.isEmpty()) 0.0 else s * q.map { it[1] }.average()
        f["previos"] = min(e.n, a.n).toDouble()
        return f
    }

    private fun lambda(f: Map<String, Double>, yo: String, otro: String, signo: Int): Double {
        val x = HashMap<String, Double>()
        for (c in goles.cols) x[c] = when {
            c == "log_xg" -> ln(f.getValue("xg_$yo"))
            c == "elo_d" -> signo * f.getValue("elo_diff") / 400
            c == "venue" -> signo * f.getValue("venue")
            c.endsWith("_own") -> f.getValue(c.dropLast(4) + "_" + yo)
            c.endsWith("_opp") -> f.getValue(c.dropLast(4) + "_" + otro)
            else -> f.getValue(c)
        }
        return exp(goles.puntajes(x)[0])
    }

    /** sede: 1 en casa del primero, -1 en casa del segundo, 0 cancha neutral. */
    @Synchronized
    fun predecir(local: String, visita: String, sede: Int, torneo: String, dia: Int = ultima + 1): Prediccion {
        val f = variables(local, visita, dia, sede, torneo); val p = modelo.probabilidades(f)
        val m = matrizMarcadores(lambda(f, "h", "a", 1), lambda(f, "a", "h", -1), rho, p)
        var gh = 0.0; var ga = 0.0
        for (i in 0..10) for (j in 0..10) { gh += i * m[i][j]; ga += j * m[i][j] }
        return Prediccion(local, visita, p, gh, ga, m, equipos.getValue(local).elo, equipos.getValue(visita).elo, p[1] >= umbralEmpate, f)
    }

    fun registrar(dia: Int, local: String, visita: String, gl: Int, gv: Int, torneo: String, sede: Int): Boolean {
        val e = equipos[local]; val a = equipos[visita]
        if (e == null || a == null || dia < cierre - 7 || !vistos.add(Triple(dia, local, visita))) return false
        val imp = importancia(torneo); val gd = gl - gv; val g = abs(gd)
        val we = 1 / (1 + 10.0.pow(-(e.elo - a.elo + ventaja * sede) / 400)); val s = if (gd > 0) 1.0 else if (gd == 0) 0.5 else 0.0
        val mult = if (g <= 1) 1.0 else if (g == 2) 1.5 else 1.75 + (g - 3) / 8.0
        val delta = escalaK * doubleArrayOf(20.0, 30.0, 40.0, 40.0, 50.0, 60.0)[imp] * mult * (s - we)
        val e0 = e.elo; val a0 = a.elo
        val lh = exp(mu + e.att - a.dfn + hg * sede); val la = exp(mu + a.att - e.dfn - hg * sede)
        val lr = tasa * if (imp == 0) 0.6 else 1.0; val eh = min(gl, 8) - lh; val ea = min(gv, 8) - la
        e.att += lr * eh; a.dfn -= lr * eh; a.att += lr * ea; e.dfn -= lr * ea
        mu += 0.002 * (eh + ea); hg += 0.002 * sede * (eh - ea)
        fun poner(t: Seleccion, gf: Int, gc: Int, sc: Double, esp: Double, rival: Double, rol: Int) {
            t.hist = (t.hist + doubleArrayOf(gf.toDouble(), gc.toDouble(), if (sc != 0.5) 3 * sc else 1.0, if (gf == gc) 1.0 else 0.0, sc - esp, rival)).takeLast(20)
            t.rol[1 - rol] = 0.85 * t.rol[1 - rol] + 0.15 * (gf - gc)
            if (esp < 0.4) t.fuerte = 0.85 * t.fuerte + 0.15 * (sc - esp)
            t.n++; if (torneo == "FIFA World Cup") t.mundiales++
            if (t.torneo == torneo && dia - t.ultimoTorneo <= 45) t.enTorneo++ else { t.torneo = torneo; t.enTorneo = 1 }
            t.ultimoTorneo = dia; t.ultimo = dia
        }
        poner(e, gl, gv, s, we, a0, sede); poner(a, gv, gl, 1 - s, 1 - we, e0, -sede)
        e.elo += delta; a.elo -= delta
        val k = if (local < visita) local to visita else visita to local
        h2h[k] = (h2h[k].orEmpty() + intArrayOf(dia, if (local < visita) gd else -gd)).takeLast(5)
        ultima = max(ultima, dia)
        return true
    }
}
