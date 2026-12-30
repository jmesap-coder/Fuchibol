package com.fuchibol.app.datos

import com.fuchibol.app.motor.*
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.ZoneId

class Equipo(val clave: String, val nombre: String, val abr: String, val patron: Char, val c1: String, val c2: String)

/** Predicción hecha antes de incorporar el resultado, para medir al modelo con partidos que no conocía. */
class Registro(val partido: Partido, val p: DoubleArray, val marcador: Marcador) {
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
) {
    val ligas get() = motor.ligas
    private val porEquipo: Map<String, List<Jugado>> by lazy { indexar(jugadosClubes) }
    private val porSeleccion: Map<String, List<Jugado>> by lazy { indexar(jugadosSel) }
    private val porClave: Map<String, Partido> by lazy { partidos.associateBy { clave(it) } }

    private fun indexar(l: List<Jugado>) = HashMap<String, MutableList<Jugado>>().also { m ->
        for (j in l) { m.getOrPut(j.local) { ArrayList() } += j; m.getOrPut(j.visita) { ArrayList() } += j }
    }

    fun clave(p: Partido) = p.clave(ligas.getValue(p.div).temporadaUnica(p.dia))
    fun buscar(clave: String) = porClave[clave]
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

    fun predecir(p: Partido): Prediccion = motor.predecir(p.dia, p.div, p.local, p.visita)

    companion object {
        val ORDEN = listOf("COL", "E0", "SP1", "I1", "D1", "F1", "BRA", "ARG", "P1", "N1", "E1", "MEX", "USA", "B1", "T1", "SC0", "G1", "SP2", "I2", "D2", "F2")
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
            val paises = Json.parseToJsonElement(leer("paises.json")).jsonObject.mapValues { it.value.jsonArray.let { a -> a[0].jsonPrimitive.content to a[1].jsonPrimitive.content } }
            val porPais = motor.clubes.keys.groupBy { it.substringBefore('|') }
            val lector = Lector({ motor.ligas.getValue(it).pais }, { porPais[it].orEmpty() + fichas.keys.filter { k -> k.startsWith("$it|") } }, alias)

            fun <T> intentar(f: () -> List<T>): List<T> = runCatching(f).getOrDefault(emptyList())
            val fd = bajados.footballData.flatMap { t -> intentar { lector.footballData(t) } }.filter { it.div in motor.ligas }
            val dh = bajados.datahub.flatMap { (div, t) -> intentar { lector.footballData(t, div) } }
            val of = bajados.openfootball.flatMap { (div, t) -> intentar { lector.openfootball(t, div) } }
            val ids = Json.parseToJsonElement(leer("espn.json")).jsonObject.getValue("equipos").jsonObject.mapValues { it.value.jsonPrimitive.content }
            val esp = bajados.espn.flatMap { t -> intentar { lector.espn(t, "COL", ids) } }
            val semillas = Fuentes.SEMILLAS.flatMap { (f, div) -> lector.openfootball(leer("semilla/$f"), div) }
            val copia = Fuentes.DATAHUB.values.flatMap { lector.footballData(leer("semilla/dh_$it.csv"), it) }
            val fijo = lector.semilla(leer("semilla/historico.tsv"))
            val partidos = unir(listOf(fd, dh, esp, of, copia, semillas, fijo)) { motor.ligas.getValue(it.div).temporadaUnica(it.dia) }

            val jugados = ArrayList<Jugado>(60000); val registros = ArrayList<Registro>()
            leerHistorial(leer("historial_clubes.tsv"), jugados)
            for (p in partidos) {
                val l = motor.ligas.getValue(p.div)
                if (!p.jugado || (l.cierre != null && p.dia <= l.cierre)) continue
                val x = motor.variables(p.dia, p.div, p.local, p.visita); val pr = motor.armar(p.div, p.local, p.visita, x)
                // Colombia ajustó su regresión con estos mismos partidos: no cuentan como examen
                if (p.div != "COL" || p.dia > COLOMBIA_AJUSTE) registros += Registro(p, pr.p, pr.marcador)
                jugados += Jugado(p.div, p.dia, p.local, p.visita, p.gl!!, p.gv!!, pr.eloLocal.toInt(), pr.eloVisita.toInt())
                motor.registrar(p.dia, p.div, p.local, p.visita, p.gl, p.gv, p.tirosL, p.tirosV, p.mercado)
            }
            val js = ArrayList<Jugado>(16000); leerHistorial(leer("historial_selecciones.tsv"), js)
            bajados.selecciones?.let { incorporarSelecciones(it, sel, js) }
            return Estado(motor, sel, partidos, jugados, js, registros, fichas, paises)
        }

        private val COLOMBIA_AJUSTE = LocalDate.of(2025, 5, 31).toEpochDay().toInt()

        /** results.csv de martj42: fecha, local, visitante, goles, torneo, ciudad, país, neutral. Solo se leen las filas recientes. */
        private fun incorporarSelecciones(t: String, sel: MotorSelecciones, out: MutableList<Jugado>) {
            val desde = LocalDate.ofEpochDay(sel.cierre - 7L).toString()
            t.lineSequence().filter { it > desde && it.length > 20 && it[0].isDigit() }.map { Lector.csv(it) }.sortedBy { it[0] }.forEach { c ->
                runCatching {
                    val gl = c[3].toIntOrNull() ?: return@runCatching; val gv = c[4].toIntOrNull() ?: return@runCatching
                    val dia = LocalDate.parse(c[0]).toEpochDay().toInt(); val neutral = c[8].trim().equals("TRUE", true)
                    val sede = if (!neutral || c[7] == c[1]) 1 else if (c[7] == c[2]) -1 else 0
                    val a = sel.equipos[c[1]]?.elo?.toInt() ?: return@runCatching; val b = sel.equipos[c[2]]?.elo?.toInt() ?: return@runCatching
                    if (sel.registrar(dia, c[1], c[2], gl, gv, c[5], sede)) out += Jugado(c[5], dia, c[1], c[2], gl, gv, a, b)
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

class Bajados(val footballData: List<String> = emptyList(), val openfootball: List<Pair<String, String>> = emptyList(), val selecciones: String? = null, val datahub: List<Pair<String, String>> = emptyList(), val espn: List<String> = emptyList())
val ZONA: ZoneId get() = ZoneId.systemDefault()
