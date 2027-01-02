package com.fuchibol.app.vivo

import kotlinx.serialization.json.*
import java.time.OffsetDateTime
import kotlin.math.abs

enum class Tipo { GOL, GOL_PENAL, AUTOGOL, ROJA, PENAL, SIN_PENAL, FALLADO, ANULADO, LESION }

/**
 * lado: 0 local, 1 visitante, -1 si la fuente no deja saberlo. En un autogol es el equipo que suma.
 * [nota] dice por qué se anuló un gol, o quién entró por un lesionado.
 */
data class Suceso(val tipo: Tipo, val seg: Int, val minuto: String, val lado: Int, val jugador: String = "", val nota: String = "")

/** "45'+2'" es 45,02 y "46'" es 46: así lo del descuento queda antes de lo del segundo tiempo. En segundos la fuente lo mezcla. */
fun ordenDe(minuto: String): Double? = Regex("""(\d+)'?(?:\+(\d+))?""").find(minuto)?.let { it.groupValues[1].toDouble() + (it.groupValues[2].toDoubleOrNull() ?: 0.0) / 100 }

/** ¿Este gol o fallo es el cobro del penalti [p]? */
fun Suceso.cobra(p: Suceso): Boolean {
    if (tipo != Tipo.GOL_PENAL && tipo != Tipo.FALLADO || (p.lado >= 0 && lado != p.lado)) return false
    if (seg - p.seg in 0..900) return true
    val a = ordenDe(p.minuto) ?: return false; val b = ordenDe(minuto) ?: return false
    return '+' in p.minuto && a.toInt() == b.toInt() && b >= a
}

data class Bando(val id: String, val nombre: String, val goles: Int, val penales: Int?)

/** Un partido como lo cuenta la fuente en vivo. estado: pre, in o post. */
data class EnVivo(
    val id: String, val liga: String, val inicio: Long, val estado: String, val detalle: String, val reloj: String,
    val local: Bando, val visita: Bando, val sucesos: List<Suceso>,
) {
    val terminado get() = estado == "post" && (detalle.startsWith("STATUS_FULL") || detalle.startsWith("STATUS_FINAL"))
    val minuto get() = when { detalle == "STATUS_HALFTIME" -> "Descanso"; detalle == "STATUS_SHOOTOUT" -> "Penales"; terminado -> "Final"; else -> reloj }
}

internal fun JsonElement?.obj() = this as? JsonObject
internal fun JsonElement?.lista() = (this as? JsonArray).orEmpty()
internal fun JsonObject?.s(k: String) = (this?.get(k) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject?.b(k: String) = (this?.get(k) as? JsonPrimitive)?.booleanOrNull == true

/** Lee los marcadores públicos de ESPN: la lista de partidos de un día y el detalle de uno. */
object LectorVivo {
    private val anulaPenal = Regex("""VAR Decision: No Penalty (.+?)\.?$""")
    private val anulaGol = Regex("""GOAL OVERTURNED BY VAR: (.+?) \((.+?)\) """)
    private val cambio = Regex("""Substitution, (.+?)\. (.+) replaces (.+?)( because of an injury)?\.?$""")
    private val atendido = Regex("""Delay in match because of an injury (.+?) \(""")
    private val infracciones = listOf("Fuera de lugar" to Regex("""Offside, .+?\. (.+) is caught offside"""), "Mano" to Regex("""Handball by (.+?) \("""), "Falta" to Regex("""Foul by (.+?) \("""))

    /** La fuente no dice por qué se anuló un gol, pero anota al lado la infracción del mismo equipo. Devuelve "Fuera de lugar de Fulano", o nada. */
    fun motivo(relato: List<JsonElement>, seg: Int, equipo: String): String {
        for ((nombre, r) in infracciones) {
            val desde = if (nombre == "Falta") 20 else 25; val hasta = if (nombre == "Falta") 5 else 25
            relato.mapNotNull { x ->
                val t = x.obj()?.get("time").obj().s("value")?.toDoubleOrNull()?.toInt() ?: return@mapNotNull null
                val s = x.obj().s("text").orEmpty(); val m = r.find(s)?.takeIf { "($equipo)" in s || s.startsWith("Offside, $equipo.") } ?: return@mapNotNull null
                if (t - seg in -desde..hasta) kotlin.math.abs(t - seg) to m.groupValues[1] else null
            }.minByOrNull { it.first }?.let { return "$nombre de ${it.second}" }
        }
        return ""
    }

    private val pitaPenal = Regex("""Penalty conceded by .+? \((.+?)\) """)

    fun lista(texto: String): List<EnVivo> = lista(Json.parseToJsonElement(texto).jsonObject)

    fun lista(raiz: JsonObject): List<EnVivo> = raiz["events"].lista().mapNotNull { e ->
        val o = e.jsonObject; runCatching { partido(o.s("id")!!, o.s("uid").orEmpty(), o["competitions"].lista().first().jsonObject, o["status"].obj()) }.getOrNull()
    }

    /** La versión liviana de un partido (2 KB): marcador, goles y tarjetas, sin penaltis pitados ni fallados. */
    fun uno(texto: String): EnVivo { val o = Json.parseToJsonElement(texto).jsonObject; return partido(o.s("id")!!, o.s("uid").orEmpty(), o["competitions"].lista().first().jsonObject, o["status"].obj()) }

    fun detalle(texto: String): EnVivo {
        val o = Json.parseToJsonElement(texto).jsonObject; val h = o.getValue("header").jsonObject; val c = h["competitions"].lista().first().jsonObject
        val base = partido(h.s("id")!!, "l:" + h["league"].obj().s("id"), c, c["status"].obj())
        val l = ladoDe(c); val out = ArrayList<Suceso>()
        for (x in o["keyEvents"].lista()) suceso(x.jsonObject, l)?.let(out::add)
        val nombres = nombres(c)
        val relato = o["commentary"].lista(); val dolidos = ArrayList<Pair<String, Int>>()
        for (x in relato) {
            val m = x.jsonObject; val t = m.s("text") ?: continue; val r = m["time"].obj()
            val seg = r.s("value")?.toDoubleOrNull()?.toInt() ?: 0; val min = r.s("displayValue").orEmpty()
            pitaPenal.find(t)?.let { val culpable = quien(it.groupValues[1], nombres); out += Suceso(Tipo.PENAL, seg, min, if (culpable < 0) -1 else 1 - culpable) }
            atendido.find(t)?.let { dolidos += it.groupValues[1] to seg }
            anulaGol.find(t)?.let { out += Suceso(Tipo.ANULADO, seg, min, quien(it.groupValues[2], nombres), it.groupValues[1], motivo(relato, seg, it.groupValues[2])) }
            anulaPenal.find(t)?.let { out += Suceso(Tipo.SIN_PENAL, seg, min, quien(it.groupValues[1], nombres)) }
        }
        // sale lesionado quien la fuente dice, o a quien cambian poco después de atenderlo en la cancha
        for (x in relato) {
            val r = x.obj()?.get("time").obj(); val seg = r.s("value")?.toDoubleOrNull()?.toInt() ?: 0
            val (equipo, entra, sale, dicho) = cambio.find(x.obj().s("text").orEmpty())?.destructured ?: continue
            if (dicho.isNotEmpty() || dolidos.any { it.first == sale && seg - it.second in -60..240 }) out += Suceso(Tipo.LESION, seg, r.s("displayValue").orEmpty(), quien(equipo, nombres), sale, entra)
        }
        return base.copy(sucesos = out.sortedBy { it.seg })
    }

    private fun partido(id: String, uid: String, c: JsonObject, st: JsonObject?): EnVivo {
        fun bando(k: String): Bando {
            val x = c["competitors"].lista().first { it.jsonObject.s("homeAway") == k }.jsonObject; val t = x["team"].obj()
            return Bando(t.s("id")!!, t.s("displayName").orEmpty(), x.s("score")?.toDoubleOrNull()?.toInt() ?: 0, x.s("shootoutScore")?.toDoubleOrNull()?.toInt())
        }
        val l = ladoDe(c); val tipo = st?.get("type").obj()
        return EnVivo(id, Regex("""l:(\d+)""").find(uid)?.groupValues?.get(1).orEmpty(), OffsetDateTime.parse(c.s("date")).toEpochSecond(), tipo.s("state") ?: "pre", tipo.s("name").orEmpty(),
            st.s("displayClock").orEmpty(), bando("home"), bando("away"), c["details"].lista().mapNotNull { suceso(it.jsonObject, l) }.sortedBy { it.seg })
    }

    fun ladoDe(c: JsonObject) = c["competitors"].lista().associate { it.jsonObject["team"].obj().s("id") to if (it.jsonObject.s("homeAway") == "home") 0 else 1 }

    private fun suceso(o: JsonObject, lados: Map<String?, Int>): Suceso? {
        if (o.b("shootout")) return null
        val t = o["type"].obj(); val id = t.s("id"); val texto = t.s("text").orEmpty()
        val tipo = when {
            o.b("ownGoal") || id == "97" -> Tipo.AUTOGOL
            o.b("scoringPlay") -> if (o.b("penaltyKick") || id == "98") Tipo.GOL_PENAL else Tipo.GOL
            o.b("redCard") || id == "93" -> Tipo.ROJA
            texto == "Penalty - Saved" || texto == "Penalty - Missed" -> Tipo.FALLADO
            else -> return null
        }
        val r = o["clock"].obj()
        val j = o["athletesInvolved"].lista().firstOrNull().obj() ?: o["participants"].lista().firstOrNull().obj()?.get("athlete").obj()
        return Suceso(tipo, r.s("value")?.toDoubleOrNull()?.toInt() ?: 0, r.s("displayValue").orEmpty(), lados[o["team"].obj().s("id")] ?: -1, j.s("displayName").orEmpty())
    }

    fun nombres(c: JsonObject) = listOf("home", "away").map { k ->
        val t = c["competitors"].lista().first { it.jsonObject.s("homeAway") == k }.jsonObject["team"].obj()
        listOf("displayName", "name", "location", "nickname", "shortDisplayName").mapNotNull { t.s(it) }.flatMap { palabras(it) }.toSet()
    }

    private fun palabras(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^a-z0-9 ]"), "").split(' ').filter { it.length > 1 }.toSet()

    /** El relato escribe los nombres a su manera ("Junior" por "Atlético Junior"): gana el que comparte más palabras. */
    fun quien(n: String, ns: List<Set<String>>): Int {
        val p = palabras(n); val a = p.count { it in ns[0] }; val b = p.count { it in ns[1] }
        return if (a == b) -1 else if (a > b) 0 else 1
    }
}

/**
 * Junta la lectura liviana, que se pide cada pocos segundos, con el último detalle, que trae los penaltis pero se pide menos.
 * El marcador es el más alto de los dos: un gol se cuenta apenas lo tenga cualquiera, y solo baja cuando los dos lo quitan.
 */
fun fundir(ligera: EnVivo, detalle: EnVivo?): EnVivo {
    if (detalle == null) return ligera
    fun paso(x: EnVivo) = when (x.estado) { "pre" -> 0; "in" -> 1; else -> 2 }
    fun marcan(x: EnVivo) = x.sucesos.count { it.tipo in MARCAN }
    val x = if (paso(detalle) > paso(ligera)) detalle else ligera
    val sucesos = if (marcan(ligera) > marcan(detalle)) (ligera.sucesos + detalle.sucesos.filter { it.tipo !in MARCAN }).sortedBy { it.seg } else detalle.sucesos
    fun bando(a: Bando, b: Bando) = a.copy(goles = maxOf(a.goles, b.goles), penales = listOfNotNull(a.penales, b.penales).maxOrNull())
    return x.copy(local = bando(ligera.local, detalle.local), visita = bando(ligera.visita, detalle.visita), sucesos = sucesos)
}
private val MARCAN = setOf(Tipo.GOL, Tipo.GOL_PENAL, Tipo.AUTOGOL, Tipo.ROJA)

/** Lecturas seguidas con menos goles que hacen falta para creer que lo anularon. */
const val LECTURAS_ANULADO = 3

/** Lo que ya se contó de un partido, para no repetir avisos aunque el teléfono reinicie el seguimiento. */
data class Memoria(
    val estado: String, val goles: List<List<String>> = listOf(emptyList(), emptyList()), val rojas: Set<String> = emptySet(),
    val penales: List<Penal> = emptyList(), val fallados: List<Penal> = emptyList(), val bajas: Int = 0, val tanda: Boolean = false,
    val anulados: List<Anulado> = emptyList(), val lesionados: Set<String> = emptySet(),
) {
    data class Penal(val lado: Int, val seg: Int, val anulado: Boolean = false)

    /** Un gol que se avisó y luego quitaron. [seg] es el momento que da el relato, o -1 si todavía no lo cuenta. */
    data class Anulado(val lado: Int, val goles: Int, val minuto: Double?, val seg: Int = -1, val motivo: String = "")

    fun texto() = buildJsonObject {
        fun pen(l: List<Penal>) = buildJsonArray { l.forEach { add(buildJsonArray { add(it.lado); add(it.seg); add(it.anulado) }) } }
        put("e", estado); put("g", buildJsonArray { goles.forEach { l -> add(buildJsonArray { l.forEach { add(it) } }) } }); put("r", buildJsonArray { rojas.forEach { add(it) } })
        put("p", pen(penales)); put("f", pen(fallados)); put("b", bajas); put("t", tanda)
        put("a", buildJsonArray { anulados.forEach { add(buildJsonArray { add(it.lado); add(it.goles); add(it.minuto); add(it.seg); add(it.motivo) }) } }); put("l", buildJsonArray { lesionados.forEach { add(it) } })
    }.toString()

    companion object {
        fun de(t: String?): Memoria? = runCatching {
            val o = Json.parseToJsonElement(t!!).jsonObject
            fun pen(k: String) = o.getValue(k).jsonArray.map { it.jsonArray.let { a -> Penal(a[0].jsonPrimitive.int, a[1].jsonPrimitive.int, a[2].jsonPrimitive.boolean) } }
            Memoria(o.getValue("e").jsonPrimitive.content, o.getValue("g").jsonArray.map { l -> l.jsonArray.map { it.jsonPrimitive.content } }, o.getValue("r").jsonArray.map { it.jsonPrimitive.content }.toSet(),
                pen("p"), pen("f"), o.getValue("b").jsonPrimitive.int, o.getValue("t").jsonPrimitive.boolean,
                // lo guardado por una versión anterior no trae estas dos
                o["a"].lista().map { it.jsonArray.let { a -> Anulado(a[0].jsonPrimitive.int, a[1].jsonPrimitive.int, a[2].jsonPrimitive.doubleOrNull, a[3].jsonPrimitive.int, a[4].jsonPrimitive.content) } }, o["l"].lista().map { it.jsonPrimitive.content }.toSet())
        }.getOrNull()
    }
}

enum class Clase(val bit: Int) { GOL(1), PENAL(2), ROJA(4), PITAZO(8), LESION(32) }

/** nuevo = false corrige sin sonido un aviso ya mostrado (por ejemplo, cuando la fuente confirma quién hizo el gol). lado es el equipo del que habla, o -1. */
data class Aviso(val clave: String, val clase: Clase, val titulo: String, val texto: String, val nuevo: Boolean = true, val lado: Int = -1, val jugador: String = "")

/** Compara lo que dice la fuente con lo ya contado y devuelve los avisos que faltan. */
fun comparar(antes: Memoria?, x: EnVivo, nl: String = x.local.nombre, nv: String = x.visita.nombre): Pair<Memoria, List<Aviso>> {
    val out = ArrayList<Aviso>(); val nombre = listOf(nl, nv); val marcador = "$nl ${x.local.goles} - ${x.visita.goles} $nv"
    val ahora = listOf(x.local.goles, x.visita.goles)
    fun relato(lado: Int, n: Int): String {
        val s = x.sucesos.filter { it.lado == lado && (it.tipo == Tipo.GOL || it.tipo == Tipo.GOL_PENAL || it.tipo == Tipo.AUTOGOL) }.getOrNull(n) ?: return ""
        return listOf(s.jugador + when (s.tipo) { Tipo.GOL_PENAL -> " (de penalti)"; Tipo.AUTOGOL -> " (en contra)"; else -> "" }, s.minuto).filter { it.isNotBlank() }.joinToString(", ")
    }
    // La primera vez que se ve un partido ya empezado se toma nota sin avisar: lo anterior no es noticia.
    val callado = antes == null && x.estado != "pre"
    val m = antes ?: Memoria(x.estado)

    if (m.estado == "pre" && x.estado == "in") out += Aviso("inicio", Clase.PITAZO, "Empezó el partido", "$nl - $nv")

    // goles anulados: el motivo puede llegar después que el marcador
    val anulados = m.anulados.toMutableList()
    fun anulado(a: Memoria.Anulado, nuevo: Boolean): Memoria.Anulado {
        val s = if (a.seg >= 0) x.sucesos.firstOrNull { it.tipo == Tipo.ANULADO && it.lado == a.lado && it.seg == a.seg } else x.sucesos.lastOrNull { e ->
            e.tipo == Tipo.ANULADO && e.lado == a.lado && anulados.none { it.lado == e.lado && it.seg == e.seg } && (a.minuto == null || (ordenDe(e.minuto) ?: a.minuto).let { abs(it.toInt() - a.minuto.toInt()) <= 10 })
        }
        val b = if (s == null) a else a.copy(seg = s.seg, motivo = s.nota.ifEmpty { "Lo anuló el VAR" } + (if (s.jugador.isEmpty()) "" else "\nLo había hecho ${s.jugador}, ${s.minuto}"))
        if (nuevo || b.motivo != a.motivo) out += Aviso("anulado${a.lado}-${a.goles}-${anulados.count { it.lado == a.lado && it !== a }}", Clase.GOL, "Gol anulado a ${nombre[a.lado]}", listOf(b.motivo, marcador).filter { it.isNotEmpty() }.joinToString("\n"), nuevo, a.lado)
        return b
    }
    for (i in anulados.indices) anulados[i] = anulado(anulados[i], false)

    // goles: manda el marcador; el autor puede llegar unos segundos después
    val menos = (0..1).any { ahora[it] < m.goles[it].size }; val confirmada = menos && m.bajas >= LECTURAS_ANULADO - 1
    val goles = (0..1).map { l ->
        val ya = m.goles[l]
        if (ahora[l] < ya.size) {
            if (!confirmada) return@map ya
            anulados += anulado(Memoria.Anulado(l, ya.size, ordenDe(x.reloj)), true)
        }
        // después de un gol anulado el siguiente es otro aviso: con la misma clave reemplazaría al anterior sin sonar
        val serie = anulados.count { it.lado == l }.let { if (it == 0) "" else "-$it" }
        (0 until ahora[l]).map { n ->
            val r = relato(l, n); val previo = ya.getOrNull(n)
            if (previo == null) out += Aviso("gol$l-$n$serie", Clase.GOL, "¡Gol de ${nombre[l]}!", listOf(marcador, r.ifEmpty { x.reloj }).filter { it.isNotBlank() }.joinToString("\n"))
            else if (r.isNotEmpty() && r != previo) out += Aviso("gol$l-$n$serie", Clase.GOL, "¡Gol de ${nombre[l]}!", "$marcador\n$r", nuevo = false)
            r.ifEmpty { previo.orEmpty() }
        }
    }

    val rojas = m.rojas.toMutableSet()
    for (s in x.sucesos) if (s.tipo == Tipo.ROJA && rojas.add("${s.lado}|${s.jugador.ifEmpty { s.minuto }}") && !(s.jugador.isNotEmpty() && "${s.lado}|${s.minuto}" in m.rojas)) // si ya se avisó sin nombre, no se repite
        out += Aviso("roja${s.lado}-${s.jugador}", Clase.ROJA, if (s.lado < 0) "Tarjeta roja" else "Tarjeta roja para ${nombre[s.lado]}", listOf(s.jugador, s.minuto).filter { it.isNotBlank() }.joinToString(", ") + "\n" + marcador)

    val lesionados = m.lesionados.toMutableSet()
    for (s in x.sucesos) if (s.tipo == Tipo.LESION && lesionados.add("${s.lado}|${s.jugador}"))
        out += Aviso("lesion${s.lado}-${s.jugador}", Clase.LESION, "Se lesionó ${s.jugador}", listOf(if (s.lado < 0) "" else "Sale de ${nombre[s.lado]}", s.minuto).filter { it.isNotBlank() }.joinToString(", ") + (if (s.nota.isEmpty()) "" else ". Entra ${s.nota}") + "\n" + marcador, lado = s.lado, jugador = s.jugador)

    val penales = m.penales.toMutableList(); val fallados = m.fallados.toMutableList()
    for (s in x.sucesos) when (s.tipo) {
        Tipo.PENAL -> if (penales.none { it.lado == s.lado && abs(it.seg - s.seg) < 360 && !(it.anulado && s.seg > it.seg + 60) }) {
            penales += Memoria.Penal(s.lado, s.seg)
            // si ya se cobró cuando nos enteramos, basta con el aviso del gol o del fallo
            val cobrado = x.sucesos.any { it.cobra(s) }
            if (!cobrado) out += Aviso("penal${s.lado}-${s.seg / 60}", Clase.PENAL, if (s.lado < 0) "¡Penalti!" else "¡Penalti para ${nombre[s.lado]}!", "$marcador\n${s.minuto}")
        }
        Tipo.SIN_PENAL -> {
            val i = penales.indexOfLast { it.lado == s.lado && !it.anulado && s.seg - it.seg in 0..720 }
            val cobrado = i >= 0 && x.sucesos.any { (it.tipo == Tipo.GOL_PENAL || it.tipo == Tipo.FALLADO) && it.lado == s.lado && it.seg in penales[i].seg..s.seg }
            if (i >= 0 && !cobrado) { penales[i] = penales[i].copy(anulado = true); out += Aviso("sinpenal${s.lado}-${s.seg / 60}", Clase.PENAL, "El VAR anuló el penalti", "Era para ${nombre[s.lado]}.\n$marcador") }
        }
        Tipo.FALLADO -> if (fallados.none { it.lado == s.lado && abs(it.seg - s.seg) < 120 }) {
            fallados += Memoria.Penal(s.lado, s.seg)
            out += Aviso("fallo${s.lado}-${s.seg / 60}", Clase.PENAL, if (s.lado < 0) "Penalti fallado" else "${nombre[s.lado]} falló el penalti", listOf(s.jugador, s.minuto).filter { it.isNotBlank() }.joinToString(", ") + "\n" + marcador)
        }
        else -> {}
    }

    val tanda = m.tanda || x.detalle == "STATUS_SHOOTOUT"
    if (tanda && !m.tanda) out += Aviso("tanda", Clase.PENAL, "Se define en penales", marcador)
    if (x.terminado && m.estado != "post") {
        val pl = x.local.penales; val pv = x.visita.penales
        out += Aviso("final", Clase.PITAZO, "Final: $marcador", if (pl != null && pv != null && pl != pv) "${if (pl > pv) nl else nv} gana ${maxOf(pl, pv)}-${minOf(pl, pv)} en los penales." else when { ahora[0] > ahora[1] -> "Ganó $nl."; ahora[0] < ahora[1] -> "Ganó $nv."; else -> "Empataron." })
    }
    val nueva = Memoria(x.estado, goles, rojas, penales, fallados, if (menos && !confirmada) m.bajas + 1 else 0, tanda, anulados, lesionados)
    return nueva to if (callado) emptyList() else out
}
