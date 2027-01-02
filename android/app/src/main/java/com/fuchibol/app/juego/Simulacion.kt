package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.Prediccion
import com.fuchibol.app.motor.Torneo
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** De dónde salió un marcador: del partido de verdad, del modelo o de la persona. */
enum class Origen { REAL, SIMULADO, TUYO }

/** Un partido dentro de una simulación. */
data class Cotejo(val local: String, val visita: String, val neutral: Boolean = false, val gl: Int? = null, val gv: Int? = null, val origen: Origen? = null) {
    val jugado get() = gl != null
    fun con(a: Int, b: Int, o: Origen) = copy(gl = a, gv = b, origen = o)
}

class GrupoSim(val nombre: String, val equipos: List<String>)

/** Una fase de tabla. [base] son los puntos con los que se llega; [desde], cuántas fechas se jugaron antes de empezar a simular. */
class EtapaTabla(val nombre: String, val grupos: List<GrupoSim>, val fechas: List<List<Cotejo>>, val base: Map<String, Fila> = emptyMap(), val desde: Int = 0) {
    val porJugar get() = fechas.indexOfFirst { f -> f.any { !it.jugado } }
    fun con(i: Int, f: List<Cotejo>) = EtapaTabla(nombre, grupos, fechas.toMutableList().also { it[i] = f }, base, desde)

    fun tablas(orden: Comparator<Fila>): List<List<Fila>> {
        val m = HashMap<String, Fila>(); for (g in grupos) for (t in g.equipos) m[t] = Fila(t).also { f -> base[t]?.let { b -> f.pj = b.pj; f.g = b.g; f.e = b.e; f.p = b.p; f.gf = b.gf; f.gc = b.gc; f.extra = b.extra } }
        for (f in fechas) for (c in f) if (c.jugado) { m.getValue(c.local).sumar(c.gl!!, c.gv!!); m.getValue(c.visita).sumar(c.gv, c.gl) }
        return grupos.map { g -> g.equipos.map(m::getValue).sortedWith(orden) }
    }
}

/** Una eliminatoria. Sin [b], [a] pasa sin jugar. */
class LlaveSim(val a: String, val b: String?, val partidos: List<Cotejo>, val penales: Boolean = false, val pasa: String? = null) {
    fun goles(t: String) = partidos.filter { it.jugado }.sumOf { if (it.local == t) it.gl!! else it.gv!! }
}

class RondaSim(val nombre: String, val llaves: List<LlaveSim>) { val porJugar get() = llaves.any { it.pasa == null } }

/** Las reglas de un torneo: con qué fases empieza, qué viene después de cada tabla y cómo se predice cada partido. */
class Formato(
    val codigo: String, val nombre: String, val nota: String?, val orden: Comparator<Fila>,
    val inicioTablas: List<EtapaTabla>, val inicioRondas: List<RondaSim>,
    /** Al completarse la tabla número i: otra tabla, una ronda, o nada si ya hay campeón. */
    val sigue: (Int, List<List<Fila>>, Random) -> Any?,
    /** Partidos por llave cuando quedan n llaves. */
    val piernas: (Int) -> Int,
    /** Arregla los que pasan antes de emparejarlos; en las europeas entran ahí los ocho primeros. */
    val cruces: (List<List<Fila>>, RondaSim) -> List<String> = { _, r -> r.llaves.map { it.pasa!! } },
    val neutral: (Int) -> Boolean = { it == 1 },
    private val prediccion: (Cotejo) -> Prediccion,
) {
    private val memoria = ConcurrentHashMap<Triple<String, String, Boolean>, Pair<Prediccion, Bombo>>()
    private fun de(c: Cotejo) = memoria.getOrPut(Triple(c.local, c.visita, c.neutral)) { prediccion(c).let { it to Bombo(it) } }
    fun predecir(c: Cotejo) = de(c).first
    fun jugar(c: Cotejo, r: Random): Cotejo = if (c.jugado) c else de(c).second.sacar(r).let { (a, b) -> c.con(a, b, Origen.SIMULADO) }

    fun ronda(l: List<Pair<String, String?>>): RondaSim {
        val n = l.size; val k = piernas(n)
        return RondaSim(nombreRonda(n), l.map { (a, b) -> if (b == null) LlaveSim(a, null, emptyList(), pasa = a) else LlaveSim(a, b, if (k == 2) listOf(Cotejo(b, a), Cotejo(a, b)) else listOf(Cotejo(a, b, neutral(n)))) })
    }

    /** Con el global igualado hay alargue y penales: el mejor conserva solo la mitad de su ventaja. */
    fun definir(l: LlaveSim, r: Random): LlaveSim {
        if (l.b == null || l.partidos.any { !it.jugado }) return l
        val a = l.goles(l.a); val b = l.goles(l.b); if (a != b) return LlaveSim(l.a, l.b, l.partidos, false, if (a > b) l.a else l.b)
        val u = predecir(l.partidos.last()).p; val pl = u[0] / (u[0] + u[2]); val pa = if (l.partidos.last().local == l.a) pl else 1 - pl
        return LlaveSim(l.a, l.b, l.partidos, true, if (r.nextDouble() < .5 + .5 * (pa - .5)) l.a else l.b)
    }

    companion object {
        fun nombreRonda(n: Int) = when { n == 1 -> "Final"; n == 2 -> "Semifinales"; n <= 4 -> "Cuartos de final"; n <= 8 -> "Octavos de final"; n <= 16 -> "Dieciseisavos"; n <= 32 -> "Treintaidosavos"; else -> "Ronda de ${2 * n}" }
    }
}

/** Una simulación en curso. No cambia: cada paso devuelve otra. */
class Simulacion(val formato: Formato, val tablas: List<EtapaTabla> = formato.inicioTablas, val rondas: List<RondaSim> = formato.inicioRondas, private val sinMas: Boolean = false) {
    val enTabla get() = rondas.isEmpty() && !sinMas
    val campeon: String? by lazy { if (sinMas) tablas.last().tablas(formato.orden).first().first().clave else rondas.lastOrNull()?.takeIf { it.llaves.size == 1 }?.llaves?.single()?.pasa }
    val empezada get() = tablas.size > formato.inicioTablas.size || rondas.size > formato.inicioRondas.size || tablas.any { t -> t.fechas.any { f -> f.any { it.origen == Origen.SIMULADO || it.origen == Origen.TUYO } } } || rondas.any { r -> r.llaves.any { l -> l.partidos.any { it.origen == Origen.SIMULADO || it.origen == Origen.TUYO } } }
    /** Lo que se juega en el próximo paso. */
    val turno: String get() = if (enTabla) tablas.last().let { "fecha ${it.desde + it.porJugar + 1}" } else rondas.last().nombre.lowercase()

    /** Juega la fecha o la ronda que sigue. Los marcadores que puso la persona se respetan. */
    fun avanzar(r: Random = Random.Default): Simulacion {
        if (campeon != null) return this
        if (enTabla) {
            val t = tablas.last(); val i = t.porJugar
            val n = if (i < 0) t else t.con(i, t.fechas[i].map { formato.jugar(it, r) }); val ts = tablas.dropLast(1) + n
            if (n.porJugar >= 0) return Simulacion(formato, ts, rondas)
            return when (val s = formato.sigue(ts.lastIndex, n.tablas(formato.orden), r)) {
                is EtapaTabla -> Simulacion(formato, ts + s, rondas); is RondaSim -> Simulacion(formato, ts, listOf(s)); else -> Simulacion(formato, ts, rondas, true)
            }
        }
        val x = rondas.last(); val y = RondaSim(x.nombre, x.llaves.map { l -> if (l.pasa != null) l else formato.definir(LlaveSim(l.a, l.b, l.partidos.map { formato.jugar(it, r) }), r) })
        if (y.llaves.size == 1) return Simulacion(formato, tablas, rondas.dropLast(1) + y)
        val pasan = formato.cruces(if (rondas.size == 1 && tablas.isNotEmpty()) tablas.last().tablas(formato.orden) else emptyList(), y)
        return Simulacion(formato, tablas, rondas.dropLast(1) + y + formato.ronda(pasan.chunked(2).map { it[0] to it.getOrNull(1) }))
    }

    fun terminar(r: Random = Random.Default): Simulacion { var s = this; while (s.campeon == null) s = s.avanzar(r); return s }

    /** Pone (o quita, con nulos) el marcador de la persona en un partido de la fecha o ronda que sigue. */
    fun fijar(c: Cotejo, gl: Int?, gv: Int?): Simulacion {
        val n = if (gl == null || gv == null) c.copy(gl = null, gv = null, origen = null) else c.con(gl, gv, Origen.TUYO)
        fun cambiar(l: List<Cotejo>) = l.map { if (it == c) n else it }
        if (enTabla) { val t = tablas.last(); val i = t.porJugar; if (i < 0) return this; val j = t.fechas.indexOfFirst { c in it }; return if (j < i) this else Simulacion(formato, tablas.dropLast(1) + t.con(j, cambiar(t.fechas[j])), rondas) }
        val x = rondas.last(); return Simulacion(formato, tablas, rondas.dropLast(1) + RondaSim(x.nombre, x.llaves.map { if (it.pasa == null) LlaveSim(it.a, it.b, cambiar(it.partidos)) else it }))
    }

    /** Qué tan seguido es campeón cada uno si se juega [veces] veces lo que falta desde aquí. */
    fun favoritos(veces: Int = 1000, semilla: Int = 11, seguir: () -> Boolean = { true }): List<Pair<String, Double>> = panorama(veces, semilla, seguir).filter { it.campeon > 0 }.map { it.clave to it.campeon }

    /** Cuántos puestos de la tabla en juego dan algo y cómo se llama. Nulo si después viene otra ronda: ahí lo que cuenta es pasar. */
    private val cupo: Tramo? by lazy { Puestos.liga(formato.codigo)?.tramos?.firstOrNull { it.directo && (it.zona == Zona.ORO || it.zona == Zona.SUBE || it.zona == Zona.SIGUE) } }
    /** Qué significa [Porvenir.avanza] en este momento, o nulo si no hay nada que contar. */
    val meta: String? get() = if (!enTabla || campeon != null) null else if (Puestos.copa(formato.codigo) != null || tablas.last().grupos.size > 1) "Pasa" else cupo?.texto?.removeSuffix(" League")

    /** Lo que le espera a cada equipo: con qué frecuencia es campeón y con qué frecuencia alcanza la [meta]. */
    fun panorama(veces: Int = 1000, semilla: Int = 11, seguir: () -> Boolean = { true }): List<Porvenir> {
        campeon?.let { return listOf(Porvenir(it, 1.0, null)) }
        val r = Random(semilla); val m = HashMap<String, Int>(); val av = HashMap<String, Int>(); var n = 0; val i = tablas.lastIndex; val conMeta = meta != null; val corte = if (meta == "Pasa") null else cupo?.hasta
        while (n < veces && seguir()) {
            val f = terminar(r); m.merge(f.campeon!!, 1, Int::plus); n++
            if (conMeta) (if (corte != null) f.tablas[i].tablas(formato.orden).first().take(corte).map { it.clave } else f.rondas.firstOrNull()?.llaves.orEmpty().flatMap { listOfNotNull(it.a, it.b) } + (if (formato.codigo in DIRECTO_A_OCTAVOS) f.tablas[i].tablas(formato.orden).first().take(8).map { it.clave } else emptyList()))
                .distinct().forEach { av.merge(it, 1, Int::plus) }
        }
        return (m.keys + av.keys).map { Porvenir(it, (m[it] ?: 0).toDouble() / n, if (conMeta) (av[it] ?: 0).toDouble() / n else null) }.sortedWith(compareBy({ -it.campeon }, { -(it.avanza ?: 0.0) }))
    }

    /** Cuántos puestos subió (positivo) o bajó cada equipo con la última fecha jugada en la tabla [k]. */
    fun movimientos(k: Int): Map<String, Int> {
        val t = tablas[k]; val u = t.fechas.indexOfLast { f -> f.isNotEmpty() && f.all { it.jugado } }; if (u < 0) return emptyMap()
        if (t.fechas[u].none { it.origen == Origen.SIMULADO || it.origen == Origen.TUYO }) return emptyMap()
        val antes = t.con(u, t.fechas[u].map { it.copy(gl = null, gv = null, origen = null) }).tablas(formato.orden); val ahora = t.tablas(formato.orden)
        return antes.zip(ahora).flatMap { (x, y) -> y.mapIndexed { i, f -> f.clave to x.indexOfFirst { it.clave == f.clave } - i } }.toMap()
    }
}

/** En las copas europeas los ocho primeros esperan en octavos y no juegan el repechaje. */
private val DIRECTO_A_OCTAVOS = setOf("UCL", "UEL", "UECL")

class Porvenir(val clave: String, val campeon: Double, val avanza: Double?)

/** Reparte partidos en fechas sin que nadie juegue dos veces en la misma, respetando el orden en que vienen. */
fun enFechas(l: List<Cotejo>): List<List<Cotejo>> {
    val ultima = HashMap<String, Int>(); val out = ArrayList<MutableList<Cotejo>>()
    for (c in l) { val i = maxOf(ultima[c.local] ?: -1, ultima[c.visita] ?: -1) + 1; while (out.size <= i) out += ArrayList<Cotejo>(); out[i] += c; ultima[c.local] = i; ultima[c.visita] = i }
    return out
}

/** Todos contra todos por el método del círculo, alternando la localía. */
fun todosContraTodos(eq: List<String>, vueltas: Int, neutral: Boolean = false): List<List<Cotejo>> {
    val l = (if (eq.size % 2 == 1) eq + "" else eq).toMutableList(); val n = l.size; val ida = ArrayList<List<Cotejo>>()
    for (f in 0 until n - 1) {
        ida += (0 until n / 2).mapNotNull { i -> val a = l[i]; val b = l[n - 1 - i]; if (a.isEmpty() || b.isEmpty()) null else if ((if (i == 0) f else i) % 2 == 0) Cotejo(a, b, neutral) else Cotejo(b, a, neutral) }
        l.add(1, l.removeAt(n - 1))
    }
    return (0 until vueltas).flatMap { v -> if (v % 2 == 0) ida else ida.map { f -> f.map { Cotejo(it.visita, it.local, neutral) } } }
}

/** Orden de un cuadro sembrado: el 1 y el 2 solo se cruzan en la final. */
fun sembrado(n: Int): List<Int> { var l = listOf(0); while (l.size < n) l = l.flatMap { listOf(it, 2 * l.size - 1 - it) }; return l }

/** Un torneo que se puede simular. [hoy] sigue desde los resultados reales; [cero] lo juega entero. */
class Simulable(val codigo: String, val nombre: String, val lugar: String, val bandera: String?, val hoy: Boolean, val cero: Boolean)

const val MUNDIAL = "SIM48"
const val PROPIO = "PROPIO"

class Torneador(private val e: Estado) {
    private val dia = LocalDate.now().toEpochDay().toInt()

    private val vistos = java.util.concurrent.ConcurrentHashMap<String, Simulable>()

    /** Lo que se puede simular de un torneo, o nulo si no se puede. */
    fun uno(cod: String): Simulable? = vistos[cod] ?: when (cod) {
        PROPIO -> Simulable(PROPIO, "Tu torneo", "Elige los equipos", null, false, true)
        MUNDIAL -> Simulable(MUNDIAL, "Mundial de 48", "Selecciones", null, false, true)
        in e.ligas -> e.ligas.getValue(cod).takeIf { it.ultima != null && e.plantel(cod).size >= 8 }?.let { Simulable(cod, it.nombre, e.paisDe(it).second, e.paisDe(it).first, liga(cod, true) != null, true) }
        else -> e.torneos[cod]?.takeIf { !it.supercopa && (cod in CON_TABLA || it.nacional) }?.let { t ->
            val h = runCatching { copa(cod, true) }.getOrNull() != null; val c = runCatching { copa(cod, false) }.getOrNull() != null
            if (h || c) Simulable(cod, t.nombre, e.paisDe(cod)?.second ?: Buscador.INTERNACIONAL, e.banderaDe(cod), h, c) else null }
    }?.also { vistos[cod] = it }

    val lista: List<Simulable> by lazy { listOf(PROPIO, MUNDIAL).mapNotNull(::uno) + (e.torneos.keys + e.ligas.keys).mapNotNull(::uno).sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.lugar })) }

    fun formato(cod: String, hoy: Boolean, propios: List<String> = emptyList(), r: Random = Random.Default): Formato? = when (cod) {
        MUNDIAL -> mundial(r); PROPIO -> propio(propios); in e.ligas -> liga(cod, hoy, r); else -> copa(cod, hoy, r)
    }

    /** Cuadro de eliminación directa con los equipos que elija la persona, en cancha neutral. Vale mezclar clubes de cualquier liga. */
    fun propio(eq: List<String>): Formato? = if (eq.size < 2 || eq.size and (eq.size - 1) != 0 || eq.toSet().size != eq.size) null else { lateinit var f: Formato
        val sel = e.esSeleccion(eq[0])
        f = Formato(PROPIO, "Tu torneo", "Eliminación directa a un partido, en cancha neutral.", comun, emptyList(), listOf(RondaSim(Formato.nombreRonda(eq.size / 2), eq.chunked(2).map { LlaveSim(it[0], it[1], listOf(Cotejo(it[0], it[1], true))) })),
            { _, _, _ -> null }, { 1 }, neutral = { true }) { c -> predecir(e, if (sel) Cruce(c.local, c.visita, sede = 0) else Cruce(c.local, c.visita, Torneo.AMISTOSO, sede = 0)) }
        f }

    /** Doce grupos sorteados con las 48 selecciones de mayor fuerza, en cuatro bombos. Pasan dos por grupo y los ocho mejores terceros. */
    private fun mundial(r: Random): Formato {
        val m = e.selecciones; val l = m.equipos.values.filter { it.fifa && m.ultima - it.ultimo < 700 }.sortedByDescending { it.elo }.take(48).map { it.clave }
        val bombos = l.chunked(12).map { it.shuffled(r) }; val grupos = (0 until 12).map { i -> GrupoSim("Grupo ${'A' + i}", bombos.map { it[i] }) }
        val porGrupo = grupos.map { todosContraTodos(it.equipos, 1, true) }; lateinit var f: Formato
        f = Formato(MUNDIAL, "Mundial de 48", "Grupos sorteados entre las 48 selecciones más fuertes según el modelo. No es el sorteo de un mundial real.", comun,
            listOf(EtapaTabla("Fase de grupos", grupos, (0 until 3).map { i -> porGrupo.flatMap { it[i] } })), emptyList(),
            { _, t, _ -> val por = { k: Int -> t.map { it[k] }.sortedWith(comun).map { it.clave } }; val s = por(0) + por(1) + por(2).take(8); f.ronda(sembrado(32).map { s[it] }.chunked(2).map { it[0] to it[1] }) },
            { 1 }, neutral = { true }) { c -> m.predecir(c.local, c.visita, 0, "FIFA World Cup") }
        return f
    }

    private fun liga(cod: String, hoy: Boolean, r: Random = Random.Default): Formato? {
        val l = e.ligas.getValue(cod); val t = tabla(e, cod)
        // la tabla ya dejó por fuera a los que solo jugaron un repechaje contra equipos de otra división
        val eq = e.plantel(cod).let { p ->
            // quien solo jugó la promoción de ascenso no es de esta liga
            val tope = t.filas.maxOfOrNull { it.pj } ?: 0; val x = t.filas.filter { tope < 10 || it.pj * 3 >= tope }.map { it.clave }.toSet(); if (x.size in 8 until p.size && p.containsAll(x)) x.toList() else p }; val corta = cod in UNA_VUELTA
        val grupos: List<GrupoSim>; val fechas: List<List<Cotejo>>; var base = emptyMap<String, Fila>(); var desde = 0
        if (hoy) {
            if ((cod !in DOBLE && !corta) || t.soloRegular || t.filas.isEmpty() || t.hasta!! < dia - 75) return null
            val n = t.filas.size; val hechos = HashSet<Pair<String, String>>(); for (j in t.jugados) { hechos += j.local to j.visita; if (corta) hechos += j.visita to j.local }
            // primero lo que ya está en el calendario, en su orden; lo que falte se completa
            val orden = LinkedHashSet<Pair<String, String>>(); for (p in t.pendientes) if (corta && (p.visita to p.local) in orden || (p.local to p.visita) in hechos) continue else orden += p.local to p.visita
            val claves = t.filas.map { it.clave }; for (f in todosContraTodos(claves, if (corta) 1 else 2)) for (c in f) { val k = c.local to c.visita; if (k !in hechos && k !in orden && !(corta && (c.visita to c.local) in orden)) orden += k }
            val total = if (corta) n * (n - 1) / 2 else n * (n - 1); if (orden.isEmpty() || t.filas.maxOf { it.pj } > (if (corta) n else 2 * (n - 1))) return null
            if (kotlin.math.abs(orden.size + t.jugados.size - total) > n) return null
            fechas = enFechas(orden.map { Cotejo(it.first, it.second) }); grupos = listOf(GrupoSim("", claves)); base = t.filas.associateBy { it.clave }; desde = t.filas.minOf { it.pj }
        } else {
            grupos = when (cod) {
                "USA" -> eq.groupBy { Puestos.zonaDe(cod, it) }.toSortedMap().map { GrupoSim(it.key, it.value) }
                "ARG" -> eq.shuffled(r).let { x -> x.chunked((x.size + 1) / 2).mapIndexed { i, y -> GrupoSim("Zona ${'A' + i}", y) } }
                else -> listOf(GrupoSim("", eq))
            }
            val por = grupos.map { todosContraTodos(it.equipos.shuffled(r), if (corta || cod == "ARG") 1 else 2) }
            fechas = (0 until por.maxOf { it.size }).map { i -> por.flatMap { it.getOrNull(i).orEmpty() } }
        }
        val nota = when {
            cod == "COL" -> "Ocho pasan a cuadrangulares y los dos ganadores juegan la final a ida y vuelta."
            cod == "MEX" -> "Los ocho primeros juegan la liguilla, a ida y vuelta. No incluye el repechaje."
            cod == "ARG" -> "Dos zonas sorteadas. Pasan ocho de cada una a octavos, a un partido."
            cod == "USA" -> "Ida y vuelta dentro de cada conferencia. Pasan ocho de cada una, a un partido."
            cod in DOBLE -> null
            else -> "Formato simplificado: todos contra todos, ida y vuelta, y gana el primero."
        }
        lateinit var f: Formato
        f = Formato(cod, l.nombre, nota, orden(cod), listOf(EtapaTabla(if (cod == "COL") "Todos contra todos" else "Tabla", grupos, fechas, base, desde)), emptyList(), { i, ts, x -> when {
            cod == "COL" && i == 0 -> { val p = ts[0].take(8).map { it.clave }; val s = listOf(2, 4, 6).map { k -> p.subList(k, k + 2).shuffled(x) }; val g = (0..1).map { k -> GrupoSim("Cuadrangular ${'A' + k}", listOf(p[k]) + s.map { it[k] }) }
                val c = g.map { todosContraTodos(it.equipos, 2) }; EtapaTabla("Cuadrangulares", g, (0 until 6).map { k -> c.flatMap { it[k] } }) }
            cod == "COL" -> f.ronda(listOf(ts[0][0].clave to ts[1][0].clave))
            cod == "MEX" -> f.ronda(sembrado(8).map { ts[0][it].clave }.chunked(2).map { it[0] to it[1] })
            cod == "ARG" || cod == "USA" -> { val a = ts[0].take(8).map { it.clave }; val b = ts[1].take(8).map { it.clave }; if (cod == "USA") f.ronda((sembrado(8).map { a[it] } + sembrado(8).map { b[it] }).chunked(2).map { it[0] to it[1] }) else f.ronda(sembrado(8).mapIndexed { k, s -> if (k % 2 == 0) a[s] to b[7 - s] else b[7 - s] to a[s] }) }
            else -> null
        } }, { if (cod == "COL" || cod == "MEX") 2 else 1 }, neutral = { cod == "ARG" && it <= 2 }) { c -> e.motor.predecir(maxOf(dia, (l.ultima ?: dia) + 1), cod, c.local, c.visita) }
        return f
    }

    private fun copa(cod: String, hoy: Boolean, r: Random = Random.Default): Formato? {
        val t = e.torneos[cod] ?: return null; val eds = ediciones(e, cod); if (eds.isEmpty()) return null
        fun cotejo(p: Partido) = Cotejo(p.local, p.visita, Torneo.neutral(cod, p.copa!!.etapa)).let { c -> if (p.jugado) (p.copa.alargue ?: (p.gl!! to p.gv!!)).let { (a, b) -> c.con(a, b, Origen.REAL) } else c }
        val piernas = { n: Int -> if (Torneo.neutral(cod, "final") && n == 1) 1 else if (cod in SIEMPRE_DOS) 2 else if (n == 2 && cod in SEMIS_DOBLES) 2 else 1 }
        val neutral = { n: Int -> Torneo.neutral(cod, if (n == 1) "final" else if (n == 2) "semifinals" else "round-of-16") }
        val pred = { c: Cotejo -> e.copas.predecir(t.conf, c.local, c.visita, c.neutral) }
        val europea = cod in setOf("UCL", "UEL", "UECL")
        val x = if (hoy) edicionActual(e, cod, dia)?.let { campana(e, cod, it) } ?: return null
            else eds.map { campana(e, cod, it) }.firstOrNull { c -> if (cod in CON_TABLA) c.grupos.size == (if (europea) 1 else 8) && c.grupos.all { it.filas.size == (if (europea) 36 else 4) } else c.rondas.any { it.llaves.size in 8..16 } } ?: return null
        val nombre = "${t.nombre} ${nombreEdicion(cod, x.edicion)}"
        val tablas = x.grupos.isNotEmpty() && cod in CON_TABLA && (!hoy || x.grupos.any { it.pendientes.isNotEmpty() })
        lateinit var f: Formato
        if (tablas) {
            if (europea && x.grupos.single().filas.size != 36 || !europea && x.grupos.any { it.filas.size != 4 }) return null
            val todos = e.partidos.filter { p -> p.div == cod && p.copa!!.edicion == x.edicion && x.grupos.any { g -> g.filas.any { it.clave == p.local } && g.filas.any { it.clave == p.visita } } && (p.copa.etapa.startsWith("group-stage") || p.copa.etapa.startsWith("league-")) }
            val etapa = EtapaTabla(if (europea) "Fase de liga" else "Fase de grupos", x.grupos.map { g -> GrupoSim(g.nombre, g.filas.map { it.clave }) }, enFechas((if (hoy) x.grupos.flatMap { it.pendientes }.sortedBy { it.inicio } else todos.sortedBy { it.inicio }).map { Cotejo(it.local, it.visita) }),
                if (hoy) x.grupos.flatMap { it.filas }.associateBy { it.clave } else emptyMap(), if (hoy) x.grupos.flatMap { it.filas }.minOf { it.pj } else 0)
            f = Formato(cod, nombre, if (europea) "Los ocho primeros van a octavos y del 9 al 24 juegan el repechaje." else if (cod == "SUD") "El primero de cada grupo pasa a octavos y el segundo juega un repechaje con los demás segundos. No incluye a los que vienen de la Libertadores." else "Pasan dos por grupo. Los cruces se arman según los puntos.", comun, listOf(etapa), emptyList(), { _, g, _ ->
                if (europea) f.ronda((0 until 8).map { g[0][8 + it].clave to g[0][23 - it].clave }).let { RondaSim("Repechaje", it.llaves) }
                else { val s = listOf(0, 1).flatMap { k -> g.map { it[k] }.sortedWith(comun).map { it.clave } }; f.ronda(sembrado(16).map { s[it] }.chunked(2).map { it[0] to it[1] }) }
            }, piernas, cruces = { g, y -> val w = y.llaves.map { it.pasa!! }; if (europea && g.isNotEmpty() && y.nombre == "Repechaje") sembrado(8).flatMap { listOf(g[0][it].clave, w[7 - it]) } else w }, neutral = neutral, prediccion = pred)
            return f
        }
        // solo llaves: la ronda más reciente con partidos por jugar, o la primera de 8 a 16 llaves si se juega desde cero
        val ronda = if (hoy) x.rondas.firstOrNull { y -> y.llaves.any { it.pasa == null } }?.takeIf { it === x.rondas.first() } else x.rondas.filter { it.llaves.size in 8..16 }.maxByOrNull { it.llaves.size }
        if (ronda == null || ronda.llaves.size > 64 || (hoy && !entera(ronda))) return null
        val previa = europea && ronda.etapa == "knockout-round-playoffs"; if (previa && !hoy) return null
        val ls = ronda.llaves.let { if (hoy) it.shuffled(r) else it.shuffled(r).take(if (it.size >= 16) 16 else 8) }.map { l -> val ps = l.partidos.map { p -> cotejo(p).let { c -> if (hoy) c else c.copy(gl = null, gv = null, origen = null) } }
            LlaveSim(l.a, l.b, ps, false, if (hoy) l.pasa else null) }
        val directos = if (previa) x.grupos.single().filas.take(8).map { it.clave } else emptyList()
        f = Formato(cod, nombre, if (hoy) "Sigue desde los partidos reales. Los cruces siguientes se sortean al azar." else "Se juega desde ${Formato.nombreRonda(ls.size).lowercase()}. Los cruces siguientes se sortean al azar.", comun, emptyList(), listOf(RondaSim(ronda.nombre, ls)), { _, _, _ -> null }, piernas,
            cruces = { _, y -> val w = y.llaves.map { it.pasa!! }; if (previa && y.nombre == ronda.nombre) sembrado(8).flatMap { listOf(directos[it], w[7 - it]) } else w }, neutral = neutral, prediccion = pred)
        return f
    }

    /** Falso si la fuente todavía no publica todas las llaves de esa ronda: faltarían equipos en el cuadro. */
    private fun entera(x: Ronda): Boolean { val n = x.llaves.size; return when (x.nombre) { "Final" -> n == 1; "Semifinales" -> n == 2; "Cuartos de final" -> n == 4; "Octavos de final", "Repechaje" -> n == 8; "Dieciseisavos" -> n == 16; else -> n >= 8 && n and (n - 1) == 0 } }

    companion object {
        private val comun: Comparator<Fila> = compareBy({ -it.pts }, { -it.dif }, { -it.gf }, { it.clave })
        private val CON_TABLA = setOf("UCL", "UEL", "UECL", "LIB", "SUD")
        private val SIEMPRE_DOS = setOf("UCL", "UEL", "UECL", "LIB", "SUD", "CCC", "CDB", "CCO")
        private val SEMIS_DOBLES = setOf("EFL", "CDR", "CIT", "TDP")
        /** Ligas que se definen por la tabla, todos contra todos a ida y vuelta. */
        private val DOBLE = setOf("E0", "E1", "E2", "E3", "EC", "SP1", "SP2", "I1", "I2", "D1", "D2", "F1", "F2", "N1", "P1", "T1", "BRA", "NOR", "SWE", "POL", "RUS", "CHN")
        private val UNA_VUELTA = setOf("COL", "MEX")
    }
}
