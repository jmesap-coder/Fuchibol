package com.fuchibol.app.vivo

import com.fuchibol.app.datos.normal
import kotlinx.serialization.json.*
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Un titular. [medio] es quien lo publica. */
data class Titular(val texto: String, val medio: String, val cuando: Long, val enlace: String)

/** Lo que los titulares dicen de la lesión de un jugador. [segura] si alcanza para avisar. */
data class Lesion(val jugador: String, val titulares: List<Titular>, val mejor: Titular, val segura: Boolean)

/** Encuentra en titulares en español qué jugador de un plantel se lesionó. No toca la red ni Android: LesionesTest lo prueba con titulares reales. */
object LectorLesiones {
    const val ESPN = "ESPN"
    private val herida = Regex("lesion(es|ad[oa]s?|o|a|aron|ar|arse|ando)?|fractur.*|desgarr.*|esguinces?|roturas?")
    /** Hablan de un regreso, de que no pasó nada o de algo viejo. */
    private val noEs = Regex("""\b(recuper\w*|vuelv\w*|volv\w+|vuelta|regres\w*|retorn\w*|reaparec\w*|supera\w*|sin lesi\w*|descart\w* (una |la )?lesi\w*|no sufr\w*|no (se|esta) lesi\w*|alta medica|recib\w+ el alta|listo para|disponible|luz verde|falsa alarma|para el olvido|hace (un|dos|tres) anos?|ex ?jugador|historial)\b""")
    private val firme = Regex("""\b(se (le )?lesion[oa]|se fractur\w+|sufr\w+|confirm\w+|parte medico|diagnostic\w+|baja|fuera|sal(e|io)|se retir\w+|abandon\w+|operad\w+|cirugia|quirofano|se (lo )?pierde|se perder\w+|preocup\w+)\b""")
    private val neutras = setOf("el", "la", "los", "las", "de", "del", "con", "tras", "sin", "y", "a", "al", "por", "que", "lesion", "para", "sobre", "ante", "oficial", "alerta", "atencion", "video", "ultima", "hora", "baja", "preocupacion", "asi", "como", "en", "jr", "junior")
    private val apodos = setOf("junior", "jr", "neto", "filho")

    private class Palabra(val t: String, val mayuscula: Boolean, val tramo: Int)
    private class Nombre(val completo: String) {
        val partes = normal(completo).split(Regex("[^\\p{L}0-9]+")).filter { it.isNotEmpty() }.let { l -> if (l.size > 1 && l.last() in apodos) l.dropLast(1) else l }
        val apellido = partes.lastOrNull().orEmpty()
    }

    private fun palabras(t: String): List<Palabra> {
        var tramo = 0; var fin = 0
        return Regex("[\\p{L}0-9]+").findAll(t).map { m ->
            if (t.substring(fin, m.range.first).any { it in ",;:.!?¡¿()\"“”|—–" }) tramo++
            fin = m.range.last + 1; Palabra(normal(m.value), m.value[0].isUpperCase(), tramo)
        }.toList()
    }

    /** Dónde se nombra a cada jugador. El segundo valor dice si aparece con nombre y apellido. */
    private fun nombrados(p: List<Palabra>, plantel: List<Nombre>): List<Triple<Int, Nombre, Boolean>> {
        val out = ArrayList<Triple<Int, Nombre, Boolean>>()
        for (i in p.indices) {
            val c = plantel.filter { it.apellido == p[i].t }; if (c.isEmpty() || !p[i].mayuscula) continue
            val completo = c.filter { n -> n.partes.size > 1 && (maxOf(0, i - 3) until i).any { p[it].t in n.partes.dropLast(1) && p[it].t.length > 2 && p[it].tramo == p[i].tramo } }
            if (completo.size == 1) { out += Triple(i, completo[0], true); continue }
            // solo el apellido: tiene que ser único en el plantel y no ser de otra persona ("Diego Moreno" por "Didier Moreno")
            fun ajena(j: Int) = p.getOrNull(j)?.let { it.mayuscula && it.tramo == p[i].tramo && it.t !in neutras && it.t !in c[0].partes } == true
            if (c.size == 1 && p[i].t.length >= 4 && !ajena(i - 1) && !ajena(i + 1)) out += Triple(i, c[0], false)
        }
        return out
    }

    /** Jugadores a los que el titular da por lesionados, y si los nombra completos. */
    private fun lesionados(t: String, plantel: List<Nombre>): Map<String, Boolean> {
        if (noEs.containsMatchIn(normal(t))) return emptyMap()
        val p = palabras(t); val n = nombrados(p, plantel); if (n.isEmpty()) return emptyMap()
        val out = HashMap<String, Boolean>()
        for (i in p.indices) if (herida.matches(p[i].t)) {
            // la lesión es del nombrado más cerca; cruzar una coma aleja
            fun lejos(j: Int) = kotlin.math.abs(i - j) + 4 * kotlin.math.abs(p[i].tramo - p[j].tramo)
            val (j, quien, completo) = n.minBy { lejos(it.first) }
            if (lejos(j) <= 16) out[quien.completo] = completo || out[quien.completo] == true
            // "lesiones de Courtois y Endrick"
            if (p[i].t == "lesiones") for ((k, q, c) in n) if (k > i && p[k].tramo == p[i].tramo && k - i <= 6) out[q.completo] = c || out[q.completo] == true
        }
        return out
    }

    /**
     * Junta los titulares por jugador. Basta con uno de ESPN que lo afirme, con dos medios distintos, o con uno que nombre al jugador completo y a su equipo.
     */
    fun buscar(titulares: List<Titular>, plantel: List<String>, equipo: String): List<Lesion> {
        val nombres = plantel.map(::Nombre); val club = normal(equipo); val m = LinkedHashMap<String, MutableList<Pair<Titular, Boolean>>>()
        for (t in titulares) for ((j, completo) in lesionados(t.texto, nombres)) m.getOrPut(j) { ArrayList() } += t to completo
        return m.map { (j, l) ->
            fun afirma(t: Titular) = firme.containsMatchIn(normal(t.texto))
            fun conClub(t: Titular) = club in normal(t.texto)
            val segura = l.any { (t, _) -> t.medio == ESPN && afirma(t) } || l.any { (t, c) -> c && conClub(t) && afirma(t) } ||
                // con el puro apellido y sin el club podría ser un tocayo
                (l.map { it.first.medio }.distinct().size >= 2 && l.any { (t, c) -> c || conClub(t) })
            Lesion(j, l.map { it.first }, l.maxWith(compareBy<Pair<Titular, Boolean>> { afirma(it.first) }.thenBy { it.first.medio == ESPN }.thenBy { it.second }.thenBy { it.first.cuando }).first, segura)
        }
    }

    fun plantel(texto: String): List<String> = Json.parseToJsonElement(texto).jsonObject["athletes"].lista().mapNotNull { it.obj().s("displayName") }

    fun espn(texto: String): List<Titular> = Json.parseToJsonElement(texto).jsonObject.getValue("articles").jsonArray.mapNotNull { a ->
        runCatching { Titular(a.obj().s("headline")!!, ESPN, OffsetDateTime.parse(a.obj().s("published")!!).toEpochSecond(), a.obj()?.get("links").obj()?.get("web").obj().s("href").orEmpty()) }.getOrNull()
    }

    private fun claro(t: String) = t.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
    fun google(xml: String): List<Titular> {
        check("<rss" in xml) { "no es una lista de noticias" }
        fun de(x: String, k: String) = Regex("<$k[^>]*>(.*?)</$k>", RegexOption.DOT_MATCHES_ALL).find(x)?.groupValues?.get(1)?.let(::claro).orEmpty()
        return Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val x = m.groupValues[1]; val medio = de(x, "source")
            // Google agrega el medio al final del titular
            runCatching { Titular(de(x, "title").removeSuffix(" - $medio"), if (medio.startsWith("ESPN")) ESPN else medio, ZonedDateTime.parse(de(x, "pubDate"), DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond(), de(x, "link")) }.getOrNull()
        }.toList()
    }
}

/** Lo que se recuerda entre una revisión y otra. Los tiempos van en segundos. */
class MemoriaLesiones(
    /** Jugador -> última vez que se habló de su lesión. */
    val vistas: MutableMap<String, Long> = HashMap(),
    /** Jugador -> cuándo se avisó que salió lesionado de un partido. */
    val partidos: MutableMap<String, Long> = HashMap(),
    /** "equipo>fuente" -> última respuesta. La primera solo sirve para saber qué había antes. */
    val consultas: MutableMap<String, Long> = HashMap(),
    val planteles: MutableMap<String, Pair<Long, List<String>>> = HashMap(),
    var pausa: Long = 0,
) {
    /** Recibe los titulares de una fuente y devuelve las lesiones que hay que avisar. */
    fun nuevas(clave: String, fuente: String, titulares: List<Titular>, equipo: String, ahora: Long): List<Lesion> {
        val plantel = planteles[clave]?.second.orEmpty(); val estreno = consultas.put("$clave>$fuente", ahora) == null
        if (estreno) { for (l in LectorLesiones.buscar(titulares, plantel, equipo)) vistas[normal(l.jugador)] = ahora; return emptyList() }
        val out = ArrayList<Lesion>()
        for (l in LectorLesiones.buscar(titulares.filter { ahora - it.cuando < FRESCO }, plantel, equipo)) {
            val k = normal(l.jugador); val antes = vistas[k]
            if (antes != null && ahora - antes < OLVIDO) { vistas[k] = ahora; continue }
            // si ya se contó en el partido, solo es noticia lo que se sepa después: el diagnóstico
            val j = partidos[k]; val m = if (j == null || ahora - j > 7 * 86400) l else LectorLesiones.buscar(l.titulares.filter { it.cuando > j + DIAGNOSTICO }, plantel, equipo).firstOrNull { it.jugador == l.jugador } ?: continue
            if (m.segura) { vistas[k] = ahora; out += m }
        }
        return out
    }

    fun limpiar(equipos: Set<String>, ahora: Long) {
        // dejar de seguir un equipo y volver a seguirlo empieza de cero
        consultas.keys.retainAll { it.substringBefore('>') in equipos }; planteles.keys.retainAll(equipos)
        vistas.values.removeAll { ahora - it > OLVIDO }; partidos.values.removeAll { ahora - it > 7 * 86400 }
    }

    fun texto() = buildJsonObject {
        fun mapa(m: Map<String, Long>) = JsonObject(m.mapValues { JsonPrimitive(it.value) })
        put("v", mapa(vistas)); put("j", mapa(partidos)); put("c", mapa(consultas)); put("x", pausa)
        put("p", JsonObject(planteles.mapValues { (_, v) -> buildJsonArray { add(v.first); v.second.forEach { add(it) } } }))
    }.toString()

    companion object {
        const val FRESCO = 3 * 86400L
        /** Sin noticias por este tiempo, la siguiente cuenta como otra lesión. */
        const val OLVIDO = 21 * 86400L
        const val DIAGNOSTICO = 6 * 3600L
        fun de(t: String?) = runCatching {
            val o = Json.parseToJsonElement(t!!).jsonObject; fun mapa(k: String) = HashMap(o.getValue(k).jsonObject.mapValues { it.value.jsonPrimitive.long })
            MemoriaLesiones(mapa("v"), mapa("j"), mapa("c"), HashMap(o.getValue("p").jsonObject.mapValues { (_, v) -> v.jsonArray.let { a -> a[0].jsonPrimitive.long to a.drop(1).map { it.jsonPrimitive.content } } }), o.getValue("x").jsonPrimitive.long)
        }.getOrElse { MemoriaLesiones() }
    }
}
