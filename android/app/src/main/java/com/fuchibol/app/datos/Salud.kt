package com.fuchibol.app.datos

import com.fuchibol.app.vivo.LectorVivo
import kotlinx.serialization.json.*
import java.io.File

/** De dónde vienen los datos, como se le muestra a la persona. */
enum class Sitio(val nombre: String, val aporta: String) {
    FOOTBALL_DATA("football-data.co.uk", "Resultados y próximos partidos de 38 ligas"),
    ESPN("ESPN", "Partidos en vivo, horas, copas y Liga BetPlay"),
    OPENFOOTBALL("openfootball", "Calendarios de la temporada"),
    DATAHUB("datahub.io", "Copia diaria de las cinco ligas grandes"),
    SELECCIONES("International results", "Partidos de selecciones");

    companion object {
        fun de(url: String) = when {
            "football-data.co.uk" in url -> FOOTBALL_DATA
            "espn.com" in url -> ESPN
            "/openfootball/" in url -> OPENFOOTBALL
            "/martj42/" in url -> SELECCIONES
            else -> DATAHUB
        }
    }
}

/** Qué pasó al pedir un archivo. */
enum class Paso {
    NUEVO, IGUAL,
    /** La fuente contestó que ese archivo no existe: suele ser una temporada que todavía no publican. */
    NO_HAY,
    /** Sin conexión, demora, error del servidor o la página de un wifi con registro. */
    SIN_RESPUESTA,
    /** No se pidió, porque el sitio ya había dejado de responder a los archivos anteriores. */
    OMITIDO,
    /** Llegó, pero ya no tiene la forma que la app sabe leer. Se conserva lo anterior. */
    CAMBIO,
    /** Llegó con muchos menos resultados que antes. Se conserva lo anterior. */
    RECORTADO;

    val llego get() = this == NUEVO || this == IGUAL
    /** Vale la pena pedirlo otra vez en unos minutos. */
    val pasajero get() = this == SIN_RESPUESTA || this == OMITIDO
}

/** Cómo está una fuente: cuándo llegó algo por última vez, cuándo se consultó, cuántos archivos tiene y cuáles fallaron. */
class Salud(val visto: Long, val intento: Long, val total: Int, val fallas: Map<String, Paso>) {
    val caida get() = total > 0 && fallas.size >= total
    val cambio get() = fallas.values.any { it == Paso.CAMBIO }
    val recorte get() = fallas.values.any { it == Paso.RECORTADO }

    /** La salud después de pedir [pasos]. Con [completo] se pidió todo; si no, solo lo que había fallado. */
    fun con(pasos: Map<String, Paso>, ahora: Long, completo: Boolean): Salud {
        val llegoAlgo = pasos.values.any { it.llego }; val n = if (completo) pasos.size else total
        // que falte un archivo es normal; que falten todos quiere decir que el sitio cambió de lugar
        val malas = pasos.filter { (_, p) -> !p.llego && (p != Paso.NO_HAY || (completo && !llegoAlgo)) }
        return Salud(if (llegoAlgo) ahora else visto, ahora, n, if (completo) malas else fallas - pasos.keys + malas)
    }

    companion object {
        const val ARCHIVO = "salud.txt"
        val NUEVA = Salud(0, 0, 0, emptyMap())

        fun leer(carpeta: File): Map<Sitio, Salud> = runCatching {
            File(carpeta, ARCHIVO).readLines().filter { it.isNotEmpty() }.associate { l ->
                val c = l.split('\t')
                Sitio.valueOf(c[0]) to Salud(c[1].toLong(), c[2].toLong(), c[3].toInt(), c[4].split(' ').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to Paso.valueOf(it.substringAfter('=')) })
            }
        }.getOrDefault(emptyMap())

        fun guardar(carpeta: File, m: Map<Sitio, Salud>) {
            val tmp = File(carpeta, "$ARCHIVO.tmp")
            tmp.writeText(m.entries.joinToString("\n") { (o, s) -> listOf(o.name, s.visto, s.intento, s.total, s.fallas.entries.joinToString(" ") { "${it.key}=${it.value}" }).joinToString("\t") })
            tmp.renameTo(File(carpeta, ARCHIVO))
        }
    }
}

/** Revisa lo que llega antes de reemplazar lo que ya había: que tenga la forma conocida y que no vengan muchos menos resultados. */
object Control {
    private val FECHA = Regex("""^(\d{1,2}/\d{1,2}/\d{2,4}|\d{4}-\d{2}-\d{2})$""")

    /** ¿La app sabe leer esto? [texto] es el archivo tal como llegó. */
    fun legible(archivo: String, texto: String): Boolean = runCatching {
        when {
            archivo.startsWith("fd_") || archivo.startsWith("dh_") -> tabla(texto, proximos = archivo.startsWith("fd_proximos"))
            archivo.startsWith("of_") -> {
                val l = Json.parseToJsonElement(texto).jsonObject.getValue("matches").jsonArray
                mayoria(l) { e -> val o = e.jsonObject; FECHA.matches(o.getValue("date").jsonPrimitive.content) && o.getValue("team1").jsonPrimitive.isString && o.getValue("team2").jsonPrimitive.isString }
            }
            archivo == Fuentes.SELECCIONES -> {
                val l = texto.lineSequence(); val c = Lector.csv(l.first().trim().removePrefix("\uFEFF"))
                c.take(9) == listOf("date", "home_team", "away_team", "home_score", "away_score", "tournament", "city", "country", "neutral")
            }
            else -> marcadores(Json.parseToJsonElement(texto).jsonObject)
        }
    }.getOrDefault(false)

    /** Una lista de partidos de ESPN. Vacía es normal; con partidos que no se entienden, no. */
    fun marcadores(raiz: JsonObject): Boolean { val n = (raiz["events"] as? JsonArray ?: return false).size; return n == 0 || LectorVivo.lista(raiz).size * 2 >= n }

    private fun tabla(texto: String, proximos: Boolean): Boolean {
        val l = texto.removePrefix("\uFEFF").removePrefix("ï»¿").lineSequence().filter { it.isNotBlank() }.take(41).toList()
        val cab = Lector.csv(l.first()).map { it.trim() }; val fecha = cab.indexOf("Date")
        fun hay(vararg k: String) = k.all { it in cab }
        if (fecha < 0 || !(hay("HomeTeam", "AwayTeam") || hay("Home", "Away"))) return false
        if (!proximos && !(hay("FTHG", "FTAG") || hay("HG", "AG"))) return false
        return mayoria(l.drop(1)) { FECHA.matches(Lector.csv(it)[fecha].trim()) }
    }

    private fun <T> mayoria(l: List<T>, bien: (T) -> Boolean) = l.isEmpty() || l.count { runCatching { bien(it) }.getOrDefault(false) } * 2 >= l.size

    /** Cuántos resultados trae un archivo ya guardado. Sirve para notar si uno nuevo llegó a medias. */
    fun resultados(archivo: String, texto: String): Int = runCatching {
        when {
            archivo.startsWith("fd_proximos") -> 0
            archivo.startsWith("copa_") -> texto.lineSequence().count { it.split('\t').getOrElse(9) { "" }.isNotEmpty() }
            archivo.startsWith("ligas_") -> texto.lineSequence().count { it.count { c -> c == '\t' } > 3 }
            archivo.startsWith("of_") -> Json.parseToJsonElement(texto).jsonObject.getValue("matches").jsonArray.count { it.jsonObject["score"] != null }
            archivo.startsWith("esp_") -> LectorVivo.lista(texto).count { it.terminado }
            else -> texto.lineSequence().count { it.isNotBlank() } - 1
        }
    }.getOrDefault(0)

    private const val SEMANA = 7 * 86400_000L
    /** Perder algún partido es normal (los corrigen). Perder más del 30% no lo es, salvo que la fuente insista durante una semana. */
    fun recortado(antes: Int, ahora: Int, edad: Long) = antes >= 10 && ahora < antes * 0.7 && edad < SEMANA
}
