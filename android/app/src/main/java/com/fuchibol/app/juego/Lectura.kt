package com.fuchibol.app.juego

import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Sitio
import com.fuchibol.app.datos.Salud
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.motor.Prediccion
import com.fuchibol.app.motor.Torneo
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** Un partido que se quiere predecir, venga del calendario o lo haya armado el usuario. */
data class Cruce(val local: String, val visita: String, val div: String? = null, val dia: Int? = null, val sede: Int = 1, val torneo: String = "FIFA World Cup", val partido: String? = null) {
    fun deCopa(e: Estado) = div == Torneo.AMISTOSO || div in e.torneos
}

fun Partido.cruce(e: Estado) = if (e.esSeleccion(local)) Cruce(local, visita, dia = dia, torneo = div, partido = e.clave(this)) else Cruce(local, visita, div, dia, sede = if (copa != null && Torneo.neutral(div, copa.etapa)) 0 else 1, partido = e.clave(this))

fun predecir(e: Estado, c: Cruce, hoy: LocalDate = LocalDate.now()): Prediccion {
    val h = hoy.toEpochDay().toInt()
    return if (c.deCopa(e)) e.copas.predecir(e.torneos[c.div]?.conf ?: e.copas.conf(c.local, c.visita), c.local, c.visita, c.sede == 0)
    else if (c.div != null) e.motor.predecir(c.dia ?: maxOf(h, (e.ligas.getValue(c.div).ultima ?: h) + 1), c.div, c.local, c.visita)
    else e.selecciones.predecir(c.local, c.visita, c.sede, c.torneo, c.dia ?: maxOf(h, e.selecciones.ultima + 1))
}

fun pct(x: Double): String = (x * 100).let { if (it > 0 && it < 1) "<1%" else if (it > 99 && it < 100) ">99%" else "${it.roundToInt()}%" }

/** Tres porcentajes enteros que siempre suman 100. */
fun pct3(p: DoubleArray): List<Int> {
    val b = p.map { (it * 100).toInt() }.toIntArray()
    p.indices.sortedByDescending { p[it] * 100 - b[it] }.take(100 - b.sum()).forEach { b[it]++ }
    return b.toList()
}

fun dec(x: Double, n: Int = 1) = "%.${n}f".format(java.util.Locale.ROOT, x).replace('.', ',')
private fun signo(x: Double) = (if (abs(x) < .05) "" else if (x > 0) "+" else "−") + dec(abs(x))

private fun miles(x: Int) = ((x + 5) / 10 * 10).toString().let { if (it.length > 3) it.dropLast(3) + "." + it.takeLast(3) else it }

fun titular(e: Estado, r: Prediccion): String {
    val k = r.signo; val q = "${pct3(r.p)[k]}%"
    if (k == 1) return "El empate es el resultado más probable, con $q."
    val fav = e.nombre(if (k == 0) r.local else r.visita)
    val t = when {
        r.p[k] >= 0.70 -> "$fav es amplio favorito, con $q."
        r.p[k] >= 0.55 -> "$fav es favorito, con $q."
        r.p[k] >= 0.42 -> "$fav llega con ventaja, con $q."
        else -> "Partido parejo, con leve ventaja para $fav ($q)."
    }
    return if (r.alertaEmpate) "$t El empate también es muy posible." else t
}

/** peso: -1 (todo a favor del visitante) a 1 (todo a favor del local). */
class Factor(val titulo: String, val texto: String, val peso: Double)

fun factores(e: Estado, c: Cruce, r: Prediccion): List<Factor> {
    val x = r.variables; val l = e.nombre(r.local); val v = e.nombre(r.visita); val out = ArrayList<Factor>()
    fun lado(d: Double, esc: Double) = (d / esc).coerceIn(-1.0, 1.0)
    fun f(k: String) = x[k] ?: 0.0
    val club = c.div != null
    if (c.deCopa(e)) {
        val d = r.eloLocal - r.eloVisita; val (mejor, peor) = if (d >= 0) l to v else v to l
        val nacional = (e.torneos[c.div]?.conf ?: e.copas.conf(c.local, c.visita)) in e.copas.nacional
        out += Factor(if (nacional) "Nivel" else "Nivel internacional", if (abs(d) < 15) "Llegan casi iguales, contando su liga y sus copas." else "$mejor está ${abs(d).roundToInt()} puntos por encima de $peor, contando su liga y sus copas.", lado(d, 500.0))
        out += Factor("Sede", if (c.sede == 0) "Cancha neutral: nadie juega en casa." else "$l juega en casa.", c.sede * 0.35)
        val conf = e.torneos[c.div]?.conf ?: e.copas.conf(c.local, c.visita); val sube = e.copas.sube(conf, c.local, c.visita, c.sede == 0)
        if (sube >= 0.3) out += Factor("Altura", "$l juega a ${miles(e.copas.metros(c.local))} metros. $v no acostumbra jugar tan alto.", lado(sube, 3.0))
        fun ult(t: String) = e.jugados(t).sortedBy { it.dia }.takeLast(5).map { val g = it.gl - it.gv; if (it.local == t) g else -g }
        val a = ult(r.local); val b = ult(r.visita)
        // un club chico contra uno grande: vale la pena decir de dónde sale su nivel
        if (nacional) for (t in listOf(c.local, c.visita)) if (t[0] == 'x') out += Factor("Sin liga en la app", "${e.nombre(t)} no juega en una liga que siga la app. Parte del nivel típico de esos clubes en su país, ajustado con sus partidos de copa.", 0.0)
        // la forma se muestra como dato: el modelo de copas ya la cuenta dentro del nivel
        if (a.size == 5 && b.size == 5) out += Factor("Forma", "Diferencia de gol por partido en los últimos 5: $l ${signo(a.average())} y $v ${signo(b.average())}. Ya cuenta dentro del nivel.", 0.0)
        return out
    }
    val d = r.eloLocal - r.eloVisita; val (mejor, peor) = if (d >= 0) l to v else v to l
    out += Factor("Nivel", if (abs(d) < 15) "Llegan casi iguales en fuerza." else "$mejor está ${abs(d).roundToInt()} puntos por encima de $peor en el ranking de fuerza.", lado(d, if (club) 250.0 else 300.0))
    if (club) {
        val g = f("gd5_h") - f("gd5_a")
        out += Factor("Forma", "Diferencia de gol por partido en los últimos 5: $l ${signo(f("gd5_h"))} y $v ${signo(f("gd5_a"))}.", lado(f("forma_h") - f("forma_a") + 0.25 * g, 1.2))
        val liga = e.ligas.getValue(c.div!!)
        out += Factor("Localía", "En ${liga.nombre} el local gana ${pct(liga.locales)} de los partidos.", lado(f("ha"), 150.0))
    } else {
        out += Factor("Forma", "Puntos por partido en los últimos 5: $l ${dec(f("ppg5_h"))} y $v ${dec(f("ppg5_a"))}.", lado(f("ppg5_h") - f("ppg5_a") + 0.3 * (f("gd5_h") - f("gd5_a")), 1.5))
        if (f("svok_h") > 0 && f("svok_a") > 0) out += Factor("Plantel", "Sus 23 jugadores más valiosos: $l ${euros(f("lsv_h"))} y $v ${euros(f("lsv_a"))}.", lado(f("lsv_h") - f("lsv_a"), 1.5))
        out += Factor("Sede", when (c.sede) { 1 -> "$l juega en casa."; -1 -> "$v juega en casa."; else -> "Cancha neutral: nadie juega en casa." }, c.sede * 0.6)
    }
    val n = f("cruces").toInt()
    if (n > 0) out += Factor("Historial", "En ${if (n == 1) "su último cruce" else "sus últimos $n cruces"}, $l promedia ${signo(f("gd_cruces"))} de diferencia de gol.", lado(f("gd_cruces"), 3.0) * min(n, 5) / 5)
    return out.sortedByDescending { abs(it.peso) }
}

private fun euros(ln: Double): String { val v = exp(ln) / 1e6; return if (v >= 1000) "${dec(v / 1000, 2)} mil M€" else "${v.roundToInt()} M€" }

fun aviso(e: Estado, c: Cruce, r: Prediccion, hoy: LocalDate = LocalDate.now()): String? {
    val h = hoy.toEpochDay().toInt()
    if ((r.variables["previos"] ?: 99.0) < 10) return "Uno de los dos tiene muy pocos partidos registrados. Tómalo con cautela."
    if (c.deCopa(e)) {
        val nuevo = listOf(c.local, c.visita).firstOrNull { !e.copas.conoce(it) } ?: return if (c.div == Torneo.AMISTOSO && e.copas.conf(c.local, c.visita) == "FI") "Clubes de continentes distintos se enfrentan muy poco. La comparación entre ellos es menos segura." else null
        return "No hay partidos anteriores de ${e.nombre(nuevo)}. Tómalo con cautela."
    }
    if (c.div != null) {
        val u = e.ligas.getValue(c.div).ultima ?: return null
        if (h - u > 30) return "Los últimos resultados de esta liga son del ${fechaLarga(u)}. Lo que pasó después no está contado."
        if (c.div in e.atrasadas(h)) return "Faltan resultados recientes de esta liga y el pronóstico es menos preciso. Abre la app con internet para descargarlos."
    }
    return null
}

/** Hasta qué día conoce resultados el pronóstico. En copas entre ligas distintas no hay una sola fecha. */
fun alcance(e: Estado, c: Cruce): String? = (if (c.deCopa(e)) null else if (c.div != null) e.ligas.getValue(c.div).ultima else e.selecciones.ultima)?.let { "Calculado con resultados hasta el ${fechaLarga(it)}." }

private val ES = java.util.Locale("es", "CO")
private val LARGA = java.time.format.DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", ES)
private val CORTA = java.time.format.DateTimeFormatter.ofPattern("d MMM yy", ES)
fun fechaLarga(dia: Int): String = LocalDate.ofEpochDay(dia.toLong()).format(LARGA)
fun fechaCorta(dia: Int): String = LocalDate.ofEpochDay(dia.toLong()).format(CORTA).replace(".", "")

private val HORA = java.time.format.DateTimeFormatter.ofPattern("HH:mm", ES)
/** "hoy, 14:05", "ayer, 09:30" o "el 28 de diciembre". */
fun cuando(t: Long, ahora: Long = System.currentTimeMillis(), zona: java.time.ZoneId = ZONA): String {
    val f = java.time.Instant.ofEpochMilli(t).atZone(zona); val dias = java.time.temporal.ChronoUnit.DAYS.between(f.toLocalDate(), java.time.Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate())
    return when { dias <= 0L -> "hoy, ${f.format(HORA)}"; dias == 1L -> "ayer, ${f.format(HORA)}"; else -> "el " + fechaLarga(f.toLocalDate().toEpochDay().toInt()).substringBeforeLast(" de ") }
}

/** Cómo está una fuente, para Ajustes. [bien] es falso cuando hay algo que la persona debería saber. */
class Parte(val bien: Boolean, val texto: String)
fun parte(o: Sitio, s: Salud?, ahora: Long = System.currentTimeMillis()): Parte {
    if (s == null || s.intento == 0L) return Parte(true, "Todavía no se ha consultado.")
    val ultimo = if (s.visto == 0L) "Se usan los datos que trae la app." else "Lo último llegó ${cuando(s.visto, ahora)}."
    return when {
        s.cambio -> Parte(false, "Cambió la forma de sus datos y la app no los puede leer. Se siguen usando los anteriores.")
        s.caida -> Parte(false, "No respondió. $ultimo ${falta(o)}")
        s.recorte -> Parte(false, "Mandó menos resultados que antes. Se conservan los que ya estaban.")
        s.fallas.isNotEmpty() -> Parte(true, "Casi todo llegó ${cuando(s.visto, ahora)}. Lo que falta se vuelve a pedir solo.")
        else -> Parte(true, "Al día. Respondió ${cuando(s.visto, ahora)}.")
    }
}

private fun falta(o: Sitio) = when (o) {
    Sitio.FOOTBALL_DATA -> "Casi todas las ligas siguen al día con ESPN; pueden atrasarse Polonia, Rumania, Suiza, Finlandia, Irlanda y la tercera y cuarta de Escocia."
    Sitio.ESPN -> "Pueden faltar los partidos en vivo, las copas, las horas y la Liga BetPlay."
    Sitio.OPENFOOTBALL -> "Pueden faltar algunos partidos del calendario."
    Sitio.DATAHUB -> "Las ligas grandes siguen al día con las otras fuentes."
    Sitio.SELECCIONES -> "Los partidos de selecciones pueden estar atrasados."
}

/** Una línea para Partidos cuando los datos están viejos o ESPN, la fuente de las horas y los marcadores, no responde. Nula si todo va bien. */
fun frescura(revisado: Long, salud: Map<Sitio, Salud>, ahora: Long = System.currentTimeMillis()): String? {
    val espn = salud[Sitio.ESPN]
    return when {
        revisado > 0 && ahora - revisado > 24 * 3600_000L -> "La última actualización fue ${cuando(revisado, ahora)}. Desliza hacia abajo para traer lo nuevo."
        espn != null && espn.cambio -> "La app no puede leer los datos nuevos de ESPN. Pueden faltar horas y marcadores."
        espn != null && espn.caida -> "ESPN no responde. Pueden faltar horas y marcadores en vivo."
        else -> null
    }
}
