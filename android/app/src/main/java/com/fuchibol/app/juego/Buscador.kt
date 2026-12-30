package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.normal

/** Tabla del ranking de selecciones, que no es una liga ni una copa. */
const val MUNDO = "MUNDO"

/** Una tabla que se puede abrir. [lugar] es el país, o "Internacional"; [por], el equipo buscado que juega ahí. */
class Destino(val codigo: String, val nombre: String, val lugar: String, val bandera: String?, val por: String? = null)

class Region(val lugar: String, val bandera: String?, val tablas: List<Destino>)

/** Encuentra tablas por su nombre, su país, otros nombres comunes o un equipo que las juega. */
class Buscador(private val e: Estado) {
    val todas: List<Destino> = listOf(Destino(MUNDO, "Selecciones", INTERNACIONAL, null)) +
        (e.ligas.values.filter { it.ultima != null }.sortedWith(compareBy({ Estado.orden(it.codigo) }, { it.pais }, { it.nivel })).map { it.codigo } +
            e.torneos.values.filter { t -> !t.supercopa && e.partidos.any { it.div == t.codigo } }.map { it.codigo }).sortedBy { Estado.orden(it) }
            .map { k -> val p = e.paisDe(k); Destino(k, e.competencia(k), p?.second ?: INTERNACIONAL, p?.first) }
    private val porCodigo = todas.associateBy { it.codigo }
    operator fun get(k: String) = porCodigo[k]

    /** Primero lo internacional; después cada país, con sus ligas por división y luego sus copas. */
    val grupos: List<Region> = todas.groupBy { it.lugar }.map { (l, ts) -> Region(l, ts.firstNotNullOfOrNull { it.bandera }, ts.sortedBy { t -> e.ligas[t.codigo]?.nivel ?: 9 }) }.sortedByDescending { it.lugar == INTERNACIONAL }

    private val textos = todas.associate { it.codigo to palabras("${it.nombre} ${it.lugar} ${OTROS[it.codigo].orEmpty()} ${if (it.lugar == INTERNACIONAL) "" else GENTILICIOS[it.lugar].orEmpty()}") }

    /** Copas que cada equipo jugó en el último año. */
    private val copasDe: Map<String, Set<String>> by lazy {
        val hoy = e.partidos.filter { it.jugado }.maxOfOrNull { it.dia } ?: 0; val m = HashMap<String, MutableSet<String>>()
        for (p in e.partidos) if (p.copa != null && p.dia > hoy - 300 && p.div in porCodigo) for (t in listOf(p.local, p.visita)) m.getOrPut(t) { LinkedHashSet() } += p.div
        m
    }
    private val equipos: List<Pair<String, List<String>>> by lazy { (todas.filter { it.codigo in e.ligas }.flatMap { e.plantel(it.codigo) } + copasDe.keys).distinct().map { it to palabras(e.nombre(it) + " " + it.substringAfter('|')) } }

    fun buscar(texto: String): List<Destino> {
        val q = palabras(texto).filter { it !in VACIAS }; if (q.isEmpty()) return emptyList()
        fun cumple(p: List<String>) = q.all { x -> p.any { it.startsWith(x) } }
        val directas = todas.filter { cumple(textos.getValue(it.codigo)) }.sortedBy { t -> if (cumple(palabras(t.nombre)) || cumple(palabras(t.lugar))) 0 else 1 }   // al buscar un país, la liga va antes que la copa
        val out = LinkedHashMap<String, Destino>(); for (t in directas) out[t.codigo] = t
        if (q.sumOf { it.length } >= 3) for ((k, _) in equipos.filter { cumple(it.second) }.sortedBy { (k, _) -> e.ligaDe(k)?.let { Estado.orden(it.codigo) } ?: 100 }.take(12))   // primero el de la liga más seguida
            for (d in listOfNotNull(e.ligaDe(k)?.codigo) + copasDe[k].orEmpty().sortedBy { Estado.orden(it) }) porCodigo[d]?.let { t -> out.putIfAbsent(d, Destino(d, t.nombre, t.lugar, t.bandera, e.nombre(k))) }
        return out.values.toList()
    }

    companion object {
        const val INTERNACIONAL = "Internacional"
        private val VACIAS = setOf("de", "la", "el", "del", "los", "las", "tabla", "tablas", "posiciones")
        private fun palabras(s: String) = normal(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        /** Otros nombres con los que la gente busca cada torneo. */
        private val OTROS = mapOf(MUNDO to "ranking fifa mundial paises mundo", "UCL" to "champions liga campeones uefa europa orejona ucl", "UEL" to "uefa uel europa", "UECL" to "conferencia uefa uecl europa", "LIB" to "conmebol sudamerica", "SUD" to "conmebol sudamerica",
            "CCC" to "concacaf champions cup", "CWC" to "fifa club world cup mundialito", "COL" to "dimayor primera a", "CCO" to "copa betplay dimayor", "E0" to "epl primera", "E1" to "efl segunda", "E2" to "tercera", "E3" to "cuarta", "EC" to "quinta national", "EFL" to "copa liga efl league cup",
            "FAC" to "copa", "SP1" to "liga primera laliga", "SP2" to "segunda", "D1" to "primera", "D2" to "segunda bundesliga", "DFB" to "dfb pokal", "I1" to "calcio scudetto primera", "I2" to "segunda", "CIT" to "copa italia", "F1" to "primera", "F2" to "segunda", "CDF" to "coupe france",
            "N1" to "primera", "KNV" to "knvb beker holanda", "TDP" to "taca portugal", "P1" to "primera liga", "BRA" to "brasileirao brasileiro serie a", "CDB" to "copa", "ARG" to "liga profesional primera", "MEX" to "liga mx", "USA" to "mls eeuu usa", "USO" to "copa eeuu usa", "SCC" to "scottish cup", "SLC" to "scottish league cup")
        private val GENTILICIOS = mapOf("Inglaterra" to "inglesa ingles england", "España" to "espanola espanol spain", "Italia" to "italiana italiano", "Alemania" to "alemana aleman germany", "Francia" to "francesa frances", "Portugal" to "portuguesa portugues",
            "Países Bajos" to "holanda holandesa neerlandesa", "Colombia" to "colombiana colombiano", "Argentina" to "argentino", "Brasil" to "brasilena brasileno brazil", "México" to "mexicana mexicano", "Estados Unidos" to "eeuu usa estadounidense", "Escocia" to "escocesa escoces",
            "Bélgica" to "belga", "Turquía" to "turca", "Grecia" to "griega", "Suiza" to "suiza", "Suecia" to "sueca", "Noruega" to "noruega", "Dinamarca" to "danesa", "Polonia" to "polaca", "Rusia" to "rusa", "Japón" to "japonesa", "China" to "china", "Austria" to "austriaca", "Rumania" to "rumana", "Irlanda" to "irlandesa", "Finlandia" to "finlandesa")
    }
}
