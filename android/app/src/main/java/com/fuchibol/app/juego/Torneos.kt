package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.Torneo
import kotlin.random.Random

private val DE_TABLA = setOf("league-phase", "group-stage", "league-stage", "group-stage1a")
/** La Copa Colombia de 2025 rotuló sus grupos como primera ronda. */
internal fun deTabla(p: Partido) = p.copa!!.etapa in DE_TABLA || (p.div == "CCO" && p.copa.grupo.isNotEmpty())
private val PARTIDAS = setOf("UCL", "UEL", "UECL", "ACL", "AC2", "CAF", "FAC", "EFL", "CDR", "DFB", "CIT", "CDF", "KNV", "TDP", "SCC", "SLC")
private val SUPER = Regex("recopa|super|shield|trofeo|campe[oó]n")
private val NUMERADA = Regex("^(1st|3rd|4th|5th|fourth|fifth|sixth|seventh|eighth)(?=-round)")
private val ORDINALES = mapOf("1st" to "Primera", "3rd" to "Tercera", "4th" to "Cuarta", "5th" to "Quinta", "fourth" to "Cuarta", "fifth" to "Quinta", "sixth" to "Sexta", "seventh" to "Séptima", "eighth" to "Octava")
private val SEGUNDA = Regex("^(2nd|second)")

/** "2026-27" en las copas que cruzan el año, "2026" en las demás. */
fun nombreEdicion(cod: String, a: Int) = if (cod in PARTIDAS) "$a-${"%02d".format((a + 1) % 100)}" else "$a"

fun nombreEtapa(slug: String): String {
    val s = slug.removePrefix("copa-sudamericana-").trim('-')
    return when {
        s == "league-phase" || s == "league-stage" -> "Fase de liga"
        s.startsWith("group-stage") -> "Fase de grupos"
        s == "round-of-64" -> "Treintaidosavos"
        s == "round-2" -> "Octavos de final"
        s == "stage-1b" || s == "first-round---second-stage" -> "Fase previa a octavos"
        s == "qualifying-round" -> "Ronda previa"
        s == "knockout-round-playoffs" -> "Repechaje"
        s == "playoff-round" -> "Última ronda previa"
        s.startsWith("round-of-32") -> "Dieciseisavos"
        s.startsWith("round-of-16") -> "Octavos de final"
        s.startsWith("quarter") -> "Cuartos de final"
        s.startsWith("semi") -> "Semifinales"
        s.startsWith("3rd-place") || s == "third-place" -> "Tercer puesto"
        s == "final" || s.startsWith("finals") -> "Final"
        "preliminary" in s -> if (s.startsWith("second")) "Segunda ronda preliminar" else if (s.startsWith("first")) "Primera ronda preliminar" else "Ronda preliminar"
        NUMERADA.find(s) != null -> ORDINALES.getValue(NUMERADA.find(s)!!.value) + " ronda"
        s.startsWith("first") || s == "round-one" -> "Primera ronda"
        SEGUNDA.containsMatchIn(s) -> "Segunda ronda"
        s.startsWith("third") -> "Tercera ronda"
        "play-in" in s || s == "playoff" || s == "playoffs" -> "Repechaje"
        s == "zonal-semifinals" -> "Semifinales de zona"; s == "zonal-finals" -> "Finales de zona"
        s == "interzone-semifinals" -> "Semifinales entre zonas"; s == "interzone-final" -> "Final entre zonas"
        s.endsWith("final") || SUPER.containsMatchIn(s) -> "Final"
        else -> s.replace('-', ' ').replaceFirstChar { it.uppercase() }
    }
}

fun nombreGrupo(g: String) = when {
    g.startsWith("Group ") -> "Grupo ${g.last()}"
    g == "East Region" || g == "Group East" -> "Zona Este"; g == "West Region" || g == "Group West" -> "Zona Oeste"
    g == "USA" -> "MLS"; g == "MEX" -> "Liga MX"; else -> ""
}

class Grupo(val nombre: String, val filas: List<Fila>, val pendientes: List<Partido>)

/** Una eliminatoria a uno o dos partidos. [a] es el local del primero. */
class Eliminatoria(val a: String, val b: String, val partidos: List<Partido>, val golesA: Int, val golesB: Int, val pasa: String?, val probA: Double)

class Ronda(val etapa: String, val nombre: String, val llaves: List<Eliminatoria>)

class EnCurso(val cod: String, val edicion: Int, val grupos: List<Grupo>, val rondas: List<Ronda>, val puestos: Puestos?)

/** Ediciones con partidos, de la más nueva a la más vieja. */
fun ediciones(e: Estado, cod: String): List<Int> = e.partidos.filter { it.div == cod }.map { it.copa!!.edicion }.distinct().sortedDescending()

/** La que está en juego; la siguiente solo si empieza en menos de 45 días. */
fun edicionActual(e: Estado, cod: String, hoy: Int): Int? {
    val ps = e.partidos.filter { it.div == cod }; val l = ediciones(e, cod)
    return l.firstOrNull { x -> ps.any { it.copa!!.edicion == x && (it.jugado || it.dia - hoy < 45) } } ?: l.firstOrNull()
}

/** Grupos y llaves de una edición. Con [vivos], los grupos quedan como si los partidos en juego terminaran como van; las llaves no cambian. */
fun campana(e: Estado, cod: String, edicion: Int, vivos: List<Parcial> = emptyList()): EnCurso {
    val t = e.torneos.getValue(cod); val ps = e.partidos.filter { it.div == cod && it.copa!!.edicion == edicion }; val van = vivos.associateBy { it.partido.copa!!.id }
    val (tabla, resto) = ps.partition(::deTabla).let { (a, b) -> a.map { p -> van[p.copa!!.id]?.let { p.copy(gl = it.gl, gv = it.gv) } ?: p } to b }
    // en la Leagues Cup se cruzan las dos ligas, pero cada una tiene su tabla
    val grupoDe = agrupar(tabla)
    val porGrupo = LinkedHashMap<String, MutableList<Partido>>()
    for (p in tabla) if (cod == "LGC") for (x in setOf(p.local, p.visita).map { it.substringBefore('|') }) porGrupo.getOrPut(x) { ArrayList() } += p else porGrupo.getOrPut(grupoDe.getValue(p.local)) { ArrayList() } += p
    val grupos = porGrupo.map { (g, l) ->
        val m = LinkedHashMap<String, Fila>()
        for (p in l) for (lado in 0..1) {
            val yo = if (lado == 0) p.local else p.visita; if (cod == "LGC" && !yo.startsWith("$g|")) continue
            val f = m.getOrPut(yo) { Fila(yo) }; if (!p.jugado) continue
            if (lado == 0) f.sumar(p.gl!!, p.gv!!) else f.sumar(p.gv!!, p.gl!!)
            // empate con penales: el que gana la tanda suma un punto más
            if ((cod == "LGC" || cod == "SLC") && p.copa!!.gana == lado * 2) f.extra++
        }
        val base = m.values.sortedWith(compareBy({ -it.pts }, { -it.dif }, { -it.gf }, { e.nombre(it.clave) }))
        Grupo(nombreGrupo(g), if (t.conf == "SA") entreSi(base, l) else base, l.filter { !it.jugado })
    }.sortedBy { it.nombre }
    val rondas = resto.groupBy { it.copa!!.etapa }.map { (et, l) -> Ronda(et, nombreEtapa(et), l.groupBy { setOf(it.local, it.visita) }.values.map { x -> llave(e, t, et, x.sortedBy { p -> p.inicio ?: 0L }) { k -> resto.any { p -> p.copa!!.etapa != et && p.dia > x.maxOf { q -> q.dia } && (p.local == k || p.visita == k) } } }) }
        .sortedByDescending { r -> r.llaves.maxOf { it.partidos.last().inicio ?: 0L } }
    return EnCurso(cod, edicion, grupos, rondas, Puestos.copa(cod))
}

/**
 * Grupo de cada equipo. La fuente a veces rotula mal algún partido, así que manda el grupo que más se repite en los de cada equipo;
 * y si no trae grupos en una fase de grupos, salen de quién juega con quién, en orden de aparición.
 */
private fun agrupar(ps: List<Partido>): Map<String, String> {
    val rotulos = HashMap<String, MutableList<String>>()
    for (p in ps) for (t in listOf(p.local, p.visita)) rotulos.getOrPut(t) { ArrayList() } += p.copa!!.grupo
    val m = rotulos.mapValues { (_, l) -> l.groupingBy { it }.eachCount().maxBy { it.value }.key }
    if (ps.none { it.copa!!.etapa.startsWith("group-stage") } || m.values.any { it.startsWith("Group ") }) return m
    val out = LinkedHashMap<String, String>(); var letra = 'A'
    for (p in ps) {
        if (p.local in out) continue
        val cola = ArrayDeque(listOf(p.local)); val g = "Group ${letra++}"
        while (cola.isNotEmpty()) { val t = cola.removeFirst(); if (out.putIfAbsent(t, g) != null) continue; for (q in ps) if (q.local == t) cola += q.visita else if (q.visita == t) cola += q.local }
    }
    return out
}

/** Conmebol desempata primero por los partidos entre los igualados. */
private fun entreSi(l: List<Fila>, ps: List<Partido>): List<Fila> = l.groupBy { it.pts }.values.flatMap { g ->
    if (g.size < 2) return@flatMap g
    val c = g.map { it.clave }.toSet(); val m = c.associateWith { Fila(it) }
    for (p in ps) if (p.jugado && p.local in c && p.visita in c) { m.getValue(p.local).sumar(p.gl!!, p.gv!!); m.getValue(p.visita).sumar(p.gv, p.gl) }
    g.sortedWith(compareBy({ -m.getValue(it.clave).pts }, { -m.getValue(it.clave).dif }, { -m.getValue(it.clave).gf }, { -it.dif }, { -it.gf }))
}

private fun llave(e: Estado, t: Torneo, etapa: String, ps: List<Partido>, sigue: (String) -> Boolean): Eliminatoria {
    val a = ps.first().local; val b = ps.first().visita; var ga = 0; var gb = 0
    for (p in ps) if (p.jugado) { val (x, y) = p.copa!!.alargue ?: (p.gl!! to p.gv!!); if (p.local == a) { ga += x; gb += y } else { ga += y; gb += x } }
    val u = ps.last(); val faltan = ps.filter { !it.jugado }
    val pasa = if (faltan.isNotEmpty()) null else if (ga != gb) (if (ga > gb) a else b) else u.copa!!.penales?.let { (x, y) -> if ((x > y) == (u.local == a)) a else b } ?: porGolesDeVisita(ps, a, b)
        // a veces la fuente no trae la tanda: pasó el que aparece en la ronda siguiente
        ?: listOf(a, b).filter(sigue).singleOrNull()
    return Eliminatoria(a, b, ps, ga, gb, pasa, if (pasa != null || faltan.isEmpty()) (if (pasa == b) 0.0 else 1.0) else probPasar(e, t.conf, a, b, ga - gb, faltan.map { if (Torneo.neutral(t.codigo, etapa)) 0 else if (it.local == a) 1 else -1 }))
}

/** Sin penales y con el global igualado, la llave se definió por los goles de visitante, como en Concacaf y África. */
private fun porGolesDeVisita(ps: List<Partido>, a: String, b: String): String? {
    val fa = ps.filter { it.local == b }.sumOf { it.gv!! }; val fb = ps.filter { it.local == a }.sumOf { it.gv!! }
    return if (ps.size < 2 || fa == fb) null else if (fa > fb) a else b
}

/** Probabilidad de que [a] elimine a [b]. sedes: 1 en casa de a, -1 en casa de b, 0 neutral. */
fun probPasar(e: Estado, conf: String, a: String, b: String, ventaja: Int, sedes: List<Int>): Double {
    var d = DoubleArray(81).also { it[(40 + ventaja).coerceIn(0, 80)] = 1.0 }
    for (s in sedes) {
        val r = if (s >= 0) e.copas.predecir(conf, a, b, s == 0) else e.copas.predecir(conf, b, a, false)
        val n = DoubleArray(81)
        for (k in d.indices) if (d[k] > 0) for (i in 0..10) for (j in 0..10) { val g = if (s >= 0) i - j else j - i; n[(k + g).coerceIn(0, 80)] += d[k] * r.matriz[i][j] }
        d = n
    }
    val gana = (41..80).sumOf { d[it] }; val empata = d[40]; val pierde = 1 - gana - empata
    // si terminan iguales, alargue y penales: el mejor conserva solo la mitad de su ventaja
    return gana + empata * (0.5 + 0.5 * ((gana + 1e-9) / (gana + pierde + 2e-9) - 0.5))
}

/** Chances en una copa: ser de los que pasan directo, seguir con vida y, en las europeas, llegar a la final y ganarla. */
class Chance(val clave: String, val puntos: Double, val directo: Double, val sigue: Double, val campeon: Double)

/** Juega lo que falta de la fase de tabla. En las copas de 36 equipos arma además el cuadro completo según los puestos. */
fun chances(e: Estado, c: EnCurso, veces: Int = 4000, semilla: Int = 7): List<Chance> {
    val t = e.torneos.getValue(c.cod); val r = Random(semilla); val out = ArrayList<Chance>()
    val directo = c.puestos?.tramos?.firstOrNull()?.hasta ?: 0
    val sigue = when (c.cod) { "UCL", "UEL", "UECL" -> 24; "SUD" -> 2; else -> directo }
    for (g in c.grupos) {
        val s = Simulador(e, g.filas, g.pendientes); val n = g.filas.size; val cd = IntArray(n); val cs = IntArray(n); val cc = IntArray(n); val sp = LongArray(n)
        val memo = HashMap<Int, Double>(); val europea = n == 36
        // a tiene la vuelta en casa
        fun duelo(a: Int, b: Int): Int { val p = memo.getOrPut(a * 100 + b) { probPasar(e, t.conf, g.filas[a].clave, g.filas[b].clave, 0, listOf(-1, 1)) }; return if (r.nextDouble() < p) a else b }
        repeat(veces) {
            val o = s.jugar(r)
            for (k in 0 until n) { val i = o[k]; sp[i] += s.pts[i].toLong(); if (k < directo) cd[i]++; if (k < sigue) cs[i]++ }
            if (europea) {
                val w = IntArray(8) { duelo(o[8 + it], o[23 - it]) }; val q = IntArray(8) { duelo(o[it], w[7 - it]) }
                val sf = intArrayOf(duelo(q[0], q[7]), duelo(q[3], q[4]), duelo(q[1], q[6]), duelo(q[2], q[5]))
                val x = duelo(sf[0], sf[1]); val y = duelo(sf[2], sf[3])
                cc[if (r.nextDouble() < memo.getOrPut(-(x * 100 + y) - 1) { probPasar(e, t.conf, g.filas[x].clave, g.filas[y].clave, 0, listOf(0)) }) x else y]++
            }
        }
        val v = veces.toDouble(); for (i in 0 until n) out += Chance(g.filas[i].clave, sp[i] / v, cd[i] / v, cs[i] / v, if (europea) cc[i] / v else -1.0)
    }
    return out
}
