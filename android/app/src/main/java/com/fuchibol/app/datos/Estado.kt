package com.fuchibol.app.datos

import com.fuchibol.app.motor.*
import kotlinx.serialization.json.*
import kotlin.math.abs
import java.time.LocalDate
import java.time.ZoneId

class Equipo(val clave: String, val nombre: String, val abr: String, val patron: Char, val c1: String, val c2: String, val pais: String = "")

/**
 * Predicción hecha antes de incorporar el resultado, para medir al modelo con partidos que no conocía.
 * [despues]: el partido ya estaba en el entrenamiento y la predicción se reconstruyó aparte, con un modelo que solo vio lo anterior (herramientas/previos.py).
 */
class Registro(val partido: Partido, val p: DoubleArray, val marcador: Marcador, val despues: Boolean = false) {
    val acierto get() = signoDe(partido.gl!!, partido.gv!!) == p.indices.maxBy { p[it] }
    val exacto get() = marcador.local == partido.gl && marcador.visita == partido.gv
}

/** Todo lo que la app sabe en un momento dado: modelos al día, partidos y fichas. Se construye de una vez y no cambia. */
class Estado(
    val motor: MotorClubes,
    val selecciones: MotorSelecciones,
    val partidos: List<Partido>,
    val jugadosClubes: List<Jugado>,
    val jugadosSel: List<Jugado>,
    val registros: List<Registro>,
    private val fichas: Map<String, Equipo>,
    val paises: Map<String, Pair<String, String>>,
    val copas: MotorCopas,
    private val jugadosCopa: List<Jugado>,
    private val registrosSel: List<Registro> = emptyList(),
    leerPrevios: () -> String = { "" },
) {
    private val previos: String by lazy { runCatching(leerPrevios).getOrDefault("") }
    private val jugadosPorCruce: Map<String, List<Partido>> by lazy { partidos.filter { it.jugado }.groupBy { "${it.local}>${it.visita}" } }

    /** El partido de un resultado de las listas. Si es de antes de lo que la app sigue (o de selecciones), se arma con lo que dice el resultado. */
    fun partidoDe(j: Jugado): Partido = jugadosPorCruce["${j.local}>${j.visita}"]?.filter { it.div == j.comp && abs(it.dia - j.dia) <= 3 && it.gl == j.gl && it.gv == j.gv }?.minByOrNull { abs(it.dia - j.dia) }
        ?: Partido(j.comp, j.dia, null, j.local, j.visita, j.gl, j.gv)
    /** Un partido jugado que no está en [partidos], por equipos y día. */
    fun pasado(local: String, visita: String, dia: Int): Partido? = jugados(local).filter { it.local == local && it.visita == visita && abs(it.dia - dia) <= 1 }.minByOrNull { abs(it.dia - dia) }?.let(::partidoDe)

    /** Lo que decía el modelo antes de un partido ya jugado, sin conocer el resultado. Nulo si no hay con qué saberlo. */
    fun registroDe(p: Partido): Registro? = (if (esSeleccion(p.local)) registrosSel else registros).firstOrNull { it.partido == p } ?: previo(p)

    private fun previo(p: Partido): Registro? {
        if (!p.jugado) return null
        val t = previos; val k = "\t${p.local}\t${p.visita}\t"; var i = t.indexOf(k)
        while (i >= 0) {
            val c = t.substring(t.lastIndexOf('\n', i) + 1, t.indexOf('\n', i).let { if (it < 0) t.length else it }).split('\t')
            if (c[0] == p.div && abs(c[1].toInt() - p.dia) <= 1) {
                val a = c[4].toInt() / 1000.0; val b = c[5].toInt() / 1000.0; val (x, y) = c[6].split('-').map { it.toInt() }
                return Registro(p, doubleArrayOf(a, b, 1 - a - b), Marcador(x, y, 0.0), true)
            }
            i = t.indexOf(k, i + 1)
        }
        return null
    }

    val torneos get() = copas.torneos
    val idsCopa: Set<String> by lazy { partidos.mapNotNull { it.copa?.id }.toSet() }
    val ligas get() = motor.ligas
    private val porEquipo: Map<String, List<Jugado>> by lazy { indexar(jugadosClubes + jugadosCopa) }
    private val porSeleccion: Map<String, List<Jugado>> by lazy { indexar(jugadosSel) }
    private val porClave: Map<String, Partido> by lazy { partidos.associateBy { clave(it) } }

    private fun indexar(l: List<Jugado>) = HashMap<String, MutableList<Jugado>>().also { m ->
        for (j in l) { m.getOrPut(j.local) { ArrayList() } += j; m.getOrPut(j.visita) { ArrayList() } += j }
    }

    fun clave(p: Partido) = p.clave(ligas[p.div]?.temporadaUnica(p.dia) ?: -1)
    /** Donde el mismo cruce se repite en el año, la clave lleva el día: si la fuente lo corrió un poco, sigue siendo el mismo partido. */
    fun buscar(clave: String): Partido? = porClave[clave] ?: clave.substringAfterLast('|').toIntOrNull()?.takeIf { it > 10000 }?.let { d ->
        val base = clave.substringBeforeLast('|'); listOf(1, -1, 2, -2, 3, -3).firstNotNullOfOrNull { porClave["$base|${d + it}"] }
    }
    fun esSeleccion(clave: String) = '|' !in clave
    fun jugados(clave: String): List<Jugado> = (if (esSeleccion(clave)) porSeleccion else porEquipo)[clave].orEmpty()
    fun nombre(clave: String) = selecciones.equipos[clave]?.nombre ?: equipo(clave).nombre
    fun bandera(clave: String) = selecciones.equipos[clave]?.bandera

    fun equipo(clave: String): Equipo = fichas[clave] ?: run {
        val n = clave.substringAfter('|')
        val letras = normal(n).uppercase().filter { it.isLetter() || it == ' ' }.trim()
        Equipo(clave, n, letras.replace(" ", "").take(3), 'N', "", "")
    }

    fun ligaDe(clave: String): Liga? = motor.clubes[clave]?.div?.let { ligas[it] }
    /** Clubes que han jugado copas y cuya liga no sigue la app. */
    val soloCopas: List<String> by lazy { jugadosCopa.takeLast(6000).flatMap { listOf(it.local, it.visita) }.toSet().filter { it !in motor.clubes }.sortedBy { nombre(it) } }
    fun lugar(clave: String): String = ligaDe(clave)?.let { nombreLiga(it) } ?: equipo(clave).pais
    /** Nombre de una liga o de una copa. */
    fun competencia(div: String): String = torneos[div]?.nombre ?: ligas.getValue(div).nombre
    /** País de una liga o de una copa nacional; las internacionales no tienen. */
    fun paisDe(div: String): Pair<String, String>? = (ligas[div]?.pais ?: torneos[div]?.takeIf { it.nacional }?.conf)?.let { paises[it] }
    fun banderaDe(div: String) = paisDe(div)?.first
    fun paisDe(l: Liga) = paises.getValue(l.pais)
    fun nombreLiga(l: Liga) = "${l.nombre} · ${paisDe(l).second}"

    /** Equipos que compiten hoy en una liga: los que jugaron cerca del último resultado conocido. */
    fun plantel(div: String): List<String> {
        val l = ligas.getValue(div); val u = l.ultima ?: return emptyList()
        val conCalendario = partidos.filter { it.div == div && !it.jugado }.flatMap { listOf(it.local, it.visita) }.toSet()
        val recientes = l.plantel.filter { (t, f) -> u - f <= 75 && motor.clubes[t]?.div == div }.keys
        // un calendario a medias (solo la primera fecha) no puede dejar equipos por fuera
        val claves = if (conCalendario.size >= 10 && conCalendario.size >= recientes.size) conCalendario else recientes + conCalendario
        return claves.filter { it in motor.clubes }.sortedBy { nombre(it) }
    }

    /** Ligas con cinco o más partidos que ya debieron jugarse y siguen sin marcador: la descarga no está llegando. */
    fun atrasadas(hoy: Int): Set<String> = partidos.filter { !it.jugado && !it.aplazado && it.copa == null && it.dia in hoy - 30..hoy - 4 }.groupingBy { it.div }.eachCount().filter { it.value >= 5 }.keys

    fun predecir(p: Partido): Prediccion = if (p.copa != null) copas.predecir(torneos.getValue(p.div).conf, p.local, p.visita, Torneo.neutral(p.div, p.copa.etapa)) else motor.predecir(p.dia, p.div, p.local, p.visita)

    companion object {
        val ORDEN = listOf("UCL", "LIB", "COL", "CCO", "SLG", "UEL", "SUD", "E0", "FAC", "EFL", "ECS", "SP1", "CDR", "SES", "I1", "CIT", "SIT", "D1", "DFB", "SAL", "F1", "CDF", "SFR", "BRA", "CDB", "SBR", "ARG", "CAR", "SAR", "TCA", "SIN", "P1", "TDP", "N1", "KNV", "SNE", "E1", "UECL", "MEX", "CMX", "USA", "USO", "B1", "T1", "SC0", "SCC", "SLC", "G1", "SP2", "I2", "D2", "F2")
        fun orden(div: String) = ORDEN.indexOf(div).let { if (it < 0) 99 else it }

        /** Construye el estado: modelo entrenado + todo resultado posterior, en orden. */
        fun construir(leer: (String) -> String, bajados: Bajados): Estado {
            val motor = MotorClubes(Json.parseToJsonElement(leer("clubes.json")).jsonObject)
            val sel = MotorSelecciones(Json.parseToJsonElement(leer("selecciones.json")).jsonObject)
            val filas = Json.parseToJsonElement(leer("equipos.json")).jsonArray.map { it.jsonArray }
            val alias = HashMap<String, String>(); val fichas = HashMap<String, Equipo>()
            for (f in filas) {
                val k = f[0].jsonPrimitive.content
                fichas[k] = Equipo(k, f[1].jsonPrimitive.content, f[2].jsonPrimitive.content, f[3].jsonPrimitive.content[0], f[4].jsonPrimitive.content, f[5].jsonPrimitive.content)
                for (a in f[6].jsonArray) alias[k.substringBefore('|') + "|" + a.jsonPrimitive.content] = k
            }
            val copas = MotorCopas(Json.parseToJsonElement(leer("copas.json")).jsonObject.also { o ->
                for ((k, v) in o.getValue("colores").jsonObject) v.jsonArray.let { a ->
                    fun s(i: Int) = a[i].jsonPrimitive.content
                    fichas[k] = Equipo(k, k.substringAfter('|'), s(0), if (s(2).isEmpty()) 'S' else 'L', s(1), s(2))
                }
                for ((_, v) in o.getValue("equipos").jsonObject) v.jsonArray.let { a ->
                    fun s(i: Int) = a[i].jsonPrimitive.content
                    fichas[s(0)] = Equipo(s(0), s(0).substringAfter('|'), s(1), if (s(2).isEmpty()) 'N' else if (s(3).isEmpty()) 'S' else 'L', s(2), s(3), s(4))
                }
            }, motor, Json.parseToJsonElement(leer("nacionales.json")).jsonObject.also { o ->
                for ((k, v) in o.getValue("fichas").jsonObject) v.jsonArray.let { a ->
                    fun s(i: Int) = a[i].jsonPrimitive.content
                    fichas[k] = Equipo(k, s(0), s(1), if (s(2).isEmpty()) 'N' else if (s(3).isEmpty()) 'S' else 'L', s(2), s(3))
                }
                val de = Json.parseToJsonElement(leer("paises.json")).jsonObject; val clubes = o.getValue("clubes").jsonObject
                for ((_, v) in o.getValue("equipos").jsonObject) v.jsonArray.let { a ->
                    fun s(i: Int) = a[i].jsonPrimitive.content
                    fichas[s(0)] = Equipo(s(0), s(0).substringAfter('|'), s(1), if (s(2).isEmpty()) 'N' else if (s(3).isEmpty()) 'S' else 'L', s(2), s(3), de.getValue(clubes.getValue(s(0)).jsonArray[0].jsonPrimitive.content).jsonArray[1].jsonPrimitive.content)
                }
            })
            val paises = Json.parseToJsonElement(leer("paises.json")).jsonObject.mapValues { it.value.jsonArray.let { a -> a[0].jsonPrimitive.content to a[1].jsonPrimitive.content } }
            val porPais = motor.clubes.keys.groupBy { it.substringBefore('|') }
            val lector = Lector({ motor.ligas.getValue(it).pais }, { porPais[it].orEmpty() + fichas.keys.filter { k -> k.startsWith("$it|") } }, alias)

            fun <T> intentar(f: () -> List<T>): List<T> = runCatching(f).getOrDefault(emptyList())
            val fd = bajados.footballData.flatMap { t -> intentar { lector.footballData(t) } }.filter { it.div in motor.ligas }
            val dh = bajados.datahub.flatMap { (div, t) -> intentar { lector.footballData(t, div) } }
            val of = bajados.openfootball.flatMap { (div, t) -> intentar { lector.openfootball(t, div) } }
            val ids = equivalencias(leer)
            val copa = LinkedHashMap<String, Partido>()
            val semillaCopas = lector.copasSemilla(leer("copas.tsv")) + lector.copasSemilla(leer("nacionales.tsv")); val eloAntes = semillaCopas.associate { it.first.copa!!.id to it.second }
            for ((p, _) in semillaCopas) copa[p.copa!!.id] = p
            for (p in bajados.copas.flatMap { (c, t) -> intentar { lector.copa(t, c, ids) } }) if (copa[p.copa!!.id]?.jugado != true && !(copas.torneos.getValue(p.div).nacional && deAficionados(p))) copa[p.copa.id] = p
            val deEspn = Json.parseToJsonElement(leer("espn.json")).jsonObject.getValue("ligas").jsonObject.mapValues { it.value.jsonArray[1].jsonPrimitive.content }
            val (finCopa, fin) = intentar { lector.finales(bajados.finales, ids, deEspn, copa) }.partition { it.copa != null }
            for (p in finCopa) if (copa.getValue(p.copa!!.id).let { !it.jugado }) copa[p.copa.id] = p
            val hoy = LocalDate.now().toEpochDay().toInt()
            for (p in copa.values) torneoDe(copas, p).let { copas.anotarRegion(p.local, it); copas.anotarRegion(p.visita, it) }
            val esp = bajados.espn.flatMap { t -> intentar { lector.espn(t, "COL", ids) } }
            val semillas = Fuentes.SEMILLAS.flatMap { (f, div) -> lector.openfootball(leer("semilla/$f"), div) }
            val copia = lector.footballData(leer("semilla/resultados.csv")).filter { it.div in motor.ligas }
            val fijo = lector.semilla(leer("semilla/historico.tsv"))
            val (deLigas, horas) = bajados.ligas.flatMap { (div, t) -> intentar { lector.liga(t, div, ids) } }.filter { motor.clubes[it.local]?.div == it.div && motor.clubes[it.visita]?.div == it.div }.partition { it.jugado }
            val deLiga = conHoras(unir(listOf(fd, copia, dh, esp, deLigas, fin.sortedBy { it.dia }, of, semillas, fijo)) { motor.ligas.getValue(it.div).temporadaUnica(it.dia) }, horas, hoy) { motor.ligas.getValue(it.div).temporadaUnica(it.dia) }

            val jugados = ArrayList<Jugado>(60000); val registros = ArrayList<Registro>()
            leerHistorial(leer("historial_clubes.tsv"), jugados)
            val partidos = (deLiga + copa.values.filter { it.jugado || it.dia >= hoy - 3 }).sortedWith(compareBy({ it.dia }, { it.inicio ?: 0L }, { it.div }))
            val deCopa = ArrayList<Jugado>(7000)
            for (p in partidos) {
                if (p.copa != null) {
                    if (!p.jugado) continue
                    val conf = torneoDe(copas, p); val neutral = Torneo.neutral(p.div, p.copa.etapa)
                    if (p.dia > copas.cierre) { val pr = copas.predecir(conf, p.local, p.visita, neutral); registros += Registro(p, pr.p, pr.marcador) }
                    // la fuerza que se guarda es la de su liga, o la internacional si no tiene
                    fun fuerza(t: String, antes: Int?) = antes ?: motor.clubes[t]?.elo?.toInt() ?: copas.indice(conf, t).toInt()
                    val e = eloAntes[p.copa.id]
                    deCopa += Jugado(p.div, p.dia, p.local, p.visita, p.gl!!, p.gv!!, fuerza(p.local, e?.first), fuerza(p.visita, e?.second))
                    if (p.dia > copas.cierre) copas.registrar(conf, p.local, p.visita, neutral, p.gl, p.gv)
                    continue
                }
                val l = motor.ligas.getValue(p.div)
                if (!p.jugado || (l.cierre != null && p.dia <= l.cierre)) continue
                val x = motor.variables(p.dia, p.div, p.local, p.visita); val pr = motor.armar(p.div, p.local, p.visita, x)
                // Colombia ajustó su regresión con estos mismos partidos: no cuentan como examen
                if (p.div != "COL" || p.dia > COLOMBIA_AJUSTE) registros += Registro(p, pr.p, pr.marcador)
                jugados += Jugado(p.div, p.dia, p.local, p.visita, p.gl!!, p.gv!!, pr.eloLocal.toInt(), pr.eloVisita.toInt())
                motor.registrar(p.dia, p.div, p.local, p.visita, p.gl, p.gv, p.tirosL, p.tirosV, p.remates, p.corners)
            }
            val js = ArrayList<Jugado>(16000); leerHistorial(leer("historial_selecciones.tsv"), js)
            val deSel = ArrayList<Registro>(); bajados.selecciones?.let { incorporarSelecciones(it, sel, js, deSel) }
            return Estado(motor, sel, partidos, jugados, js, registros, fichas, paises, copas, deCopa, deSel) { leer("previos.tsv") }
        }

        /** Rondas previas entre dos clubes sin liga seguida: son cientos de partidos al año y no se muestran. Es la misma regla de nacionales.py. */
        private val PREVIAS = listOf("first", "second", "seventh", "eighth", "qualifying", "1st", "2nd", "preliminary", "sixth")
        private fun deAficionados(p: Partido) = p.local[0] == 'x' && p.visita[0] == 'x' && p.copa!!.grupo.isEmpty() && PREVIAS.any { p.copa.etapa.startsWith(it) }

        private fun torneoDe(m: MotorCopas, p: Partido) = m.torneos.getValue(p.div).conf

        /** Id de la fuente -> equipo de la app, contando los clubes que solo aparecen en copas. */
        fun equivalencias(leer: (String) -> String): Map<String, String> =
            listOf("nacionales.json", "copas.json").map { f -> Json.parseToJsonElement(leer(f)).jsonObject.getValue("equipos").jsonObject.mapValues { it.value.jsonArray[0].jsonPrimitive.content } }.reduce { a, b -> a + b } +
                Json.parseToJsonElement(leer("espn.json")).jsonObject.getValue("equipos").jsonObject.mapValues { it.value.jsonPrimitive.content }

        private val COLOMBIA_AJUSTE = LocalDate.of(2025, 5, 31).toEpochDay().toInt()

        /** results.csv de martj42: fecha, local, visitante, goles, torneo, ciudad, país, neutral. Solo se leen las filas recientes. */
        private fun incorporarSelecciones(t: String, sel: MotorSelecciones, out: MutableList<Jugado>, registros: MutableList<Registro>) {
            val desde = LocalDate.ofEpochDay(sel.cierre - 7L).toString()
            t.lineSequence().filter { it > desde && it.length > 20 && it[0].isDigit() }.map { Lector.csv(it) }.sortedBy { it[0] }.forEach { c ->
                runCatching {
                    val gl = c[3].toIntOrNull() ?: return@runCatching; val gv = c[4].toIntOrNull() ?: return@runCatching
                    val dia = LocalDate.parse(c[0]).toEpochDay().toInt(); val neutral = c[8].trim().equals("TRUE", true)
                    val sede = if (!neutral || c[7] == c[1]) 1 else if (c[7] == c[2]) -1 else 0
                    val a = sel.equipos[c[1]]?.elo?.toInt() ?: return@runCatching; val b = sel.equipos[c[2]]?.elo?.toInt() ?: return@runCatching
                    val antes = if (dia > sel.cierre) runCatching { sel.predecir(c[1], c[2], sede, c[5], dia) }.getOrNull() else null
                    if (sel.registrar(dia, c[1], c[2], gl, gv, c[5], sede)) {
                        out += Jugado(c[5], dia, c[1], c[2], gl, gv, a, b)
                        antes?.let { registros += Registro(Partido(c[5], dia, null, c[1], c[2], gl, gv), it.p, it.marcador) }
                    }
                }
            }
        }

        private fun leerHistorial(t: String, out: MutableList<Jugado>) {
            for (l in t.lineSequence()) {
                if (l.isEmpty()) continue
                val c = l.split('\t'); out += Jugado(c[0], c[1].toInt(), c[2], c[3], c[4].toInt(), c[5].toInt(), c[6].toInt(), c[7].toInt())
            }
        }
    }
}

class Bajados(val footballData: List<String> = emptyList(), val openfootball: List<Pair<String, String>> = emptyList(), val selecciones: String? = null, val datahub: List<Pair<String, String>> = emptyList(), val espn: List<String> = emptyList(), val copas: List<Pair<String, String>> = emptyList(), val finales: String = "", val ligas: List<Pair<String, String>> = emptyList())
val ZONA: ZoneId get() = ZoneId.systemDefault()
