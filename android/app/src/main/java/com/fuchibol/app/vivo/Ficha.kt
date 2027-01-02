package com.fuchibol.app.vivo

import kotlinx.serialization.json.*

enum class Clave { GOL, GOL_PENAL, AUTOGOL, GOL_ANULADO, PENAL, SIN_PENAL, FALLADO, AMARILLA, SEGUNDA, ROJA, CAMBIO, CORTE }

/**
 * Una línea del relato. lado: 0 local, 1 visitante, -1 para los dos. En un cambio, [jugador] entra y [otro] sale; en un gol, [otro] dio la asistencia.
 * [nota] es el motivo de un gol anulado, o que quien sale está lesionado. [van] es el marcador después de un gol o en un corte (descanso, final).
 */
data class Jugada(val clave: Clave, val seg: Int, val minuto: String, val lado: Int, val jugador: String = "", val otro: String = "", val van: Pair<Int, Int>? = null, val nota: String = "")

/** Una estadística de los dos equipos. Los porcentajes van de 0 a 100. */
data class Dato(val grupo: String, val nombre: String, val local: Double, val visita: Double, val porcentaje: Boolean = false)

data class Cobro(val jugador: String, val entro: Boolean)

/** Todo lo que se sabe de un partido: relato, estadísticas, tanda de penales, onces confirmados y cuotas. */
data class Ficha(val vivo: EnVivo, val jugadas: List<Jugada>, val datos: List<Dato>, val tanda: Pair<List<Cobro>, List<Cobro>>?, val onces: Pair<Once?, Once?> = null to null, val cuotas: Cuotas? = null) {
    val hayOnces get() = onces.first != null || onces.second != null
}

object LectorFicha {
    private val anulado = Regex("""GOAL OVERTURNED BY VAR: (.+?) \((.+?)\) """)
    private val cortes = mapOf("halftime" to "Descanso", "end-regular-time" to "Final de los 90 minutos", "halftime-extra-time" to "Descanso del alargue", "end-extra-time" to "Final del alargue")

    private val finDe = mapOf("Descanso" to 45.99, "Final de los 90 minutos" to 90.99, "Descanso del alargue" to 105.99, "Final del alargue" to 120.99)

    /** De todo lo que manda la fuente (unos 350 KB) se guarda solo lo que se usa. */
    fun recortar(texto: String): String {
        val o = Json.parseToJsonElement(texto).jsonObject
        return buildJsonObject {
            for (k in listOf("header", "keyEvents", "shootout")) o[k]?.let { put(k, it) }
            put("rosters", LectorOnces.recortar(o)); put("pickcenter", LectorOnces.recortarCuotas(o))
            putJsonObject("boxscore") { put("teams", o["boxscore"].obj()?.get("teams") ?: JsonArray(emptyList())) }
            put("commentary", JsonArray(o["commentary"].lista().filter { x -> x.obj().s("text").orEmpty().let { t -> UTILES.any { it in t } } }.map { JsonObject(it.jsonObject.filterKeys { k -> k == "text" || k == "time" }) }))
        }.toString()
    }

    private val UTILES = listOf("VAR", "Penalty conceded", "Offside, ", "Handball by", "Foul by", "Delay in match because of an injury", "Substitution, ")

    fun leer(texto: String): Ficha {
        val vivo = LectorVivo.detalle(texto); val o = Json.parseToJsonElement(texto).jsonObject
        val c = o.getValue("header").jsonObject["competitions"].lista().first().jsonObject; val lados = LectorVivo.ladoDe(c); val nombres = LectorVivo.nombres(c)
        val l = ArrayList<Jugada>()
        for (x in o["keyEvents"].lista()) runCatching { jugada(x.jsonObject, lados) }.getOrNull()?.let(l::add)
        /** Lo que solo está en el relato escrito entra después de lo último ocurrido hasta ese minuto. */
        fun orden(j: Jugada) = if (j.clave == Clave.CORTE) finDe[j.jugador] else ordenDe(j.minuto)
        fun meter(j: Jugada) { val n = ordenDe(j.minuto) ?: 999.0; l.add(l.indexOfLast { (orden(it) ?: 0.0) <= n } + 1, j) }
        for (x in o["commentary"].lista()) {
            val t = x.obj().s("text") ?: continue; val r = x.obj()?.get("time").obj(); val seg = r.s("value")?.toDoubleOrNull()?.toInt() ?: 0; val min = r.s("displayValue").orEmpty()
            anulado.find(t)?.let { val j = Jugada(Clave.GOL_ANULADO, seg, min, LectorVivo.quien(it.groupValues[2], nombres), it.groupValues[1], nota = LectorVivo.motivo(o["commentary"].lista(), seg, it.groupValues[2])); if (j !in l) meter(j) }
        }
        for (x in o["commentary"].lista()) {
            val t = x.obj().s("text") ?: continue; val r = x.obj()?.get("time").obj(); val seg = r.s("value")?.toDoubleOrNull()?.toInt() ?: 0
            if (t.startsWith("VAR Decision: No Goal") && l.none { it.clave == Clave.GOL_ANULADO && kotlin.math.abs(it.seg - seg) < 360 }) meter(Jugada(Clave.GOL_ANULADO, seg, r.s("displayValue").orEmpty(), -1))
        }
        // un penalti pitado solo se cuenta aparte si no se cobró: si no, ya está el gol o el fallo
        for (s in vivo.sucesos) when (s.tipo) {
            Tipo.PENAL -> {
                val quitado = vivo.sucesos.any { it.tipo == Tipo.SIN_PENAL && it.lado == s.lado && it.seg - s.seg in 0..720 }
                val cobrado = vivo.sucesos.any { it.cobra(s) }
                if (!quitado && !cobrado && l.none { it.clave == Clave.PENAL && it.lado == s.lado && kotlin.math.abs(it.seg - s.seg) < 360 }) meter(Jugada(Clave.PENAL, s.seg, s.minuto, s.lado))
            }
            Tipo.SIN_PENAL -> meter(Jugada(Clave.SIN_PENAL, s.seg, s.minuto, s.lado))
            else -> {}
        }
        // los cambios del descanso vienen como del 45: son del 46
        val mitad = l.indexOfFirst { it.clave == Clave.CORTE && it.jugador == "Descanso" }
        if (mitad >= 0) for (i in mitad + 1 until l.size) if (l[i].minuto == "45'") l[i] = l[i].copy(minuto = "46'")
        var a = 0; var b = 0
        val jugadas = l.map { j ->
            if (j.clave == Clave.GOL || j.clave == Clave.GOL_PENAL || j.clave == Clave.AUTOGOL) { if (j.lado == 0) a++ else if (j.lado == 1) b++; j.copy(van = a to b) } else if (j.clave == Clave.CORTE) j.copy(van = a to b) else j
        }.toMutableList()
        // con el partido terminado, el último corte es el final
        if (vivo.terminado) {
            val i = jugadas.indexOfLast { it.clave == Clave.CORTE && it.jugador.startsWith("Final") }
            if (i >= 0 && jugadas.drop(i + 1).none { it.clave != Clave.CORTE }) jugadas[i] = jugadas[i].copy(jugador = "Final") else jugadas += Jugada(Clave.CORTE, 9999, "", -1, "Final", van = vivo.local.goles to vivo.visita.goles)
        }
        val onces = LectorOnces.onces(o)
        return Ficha(vivo, jugadas, datos(o["boxscore"].obj()?.get("teams").lista()), tanda(o["shootout"].lista(), lados), onces[vivo.local.id] to onces[vivo.visita.id], LectorOnces.cuotas(o))
    }

    private fun jugada(o: JsonObject, lados: Map<String?, Int>): Jugada? {
        if (o.b("shootout")) return null
        val tipo = o["type"].obj(); val t = tipo.s("type").orEmpty(); val texto = o.s("text").orEmpty(); val r = o["clock"].obj(); val seg = r.s("value")?.toDoubleOrNull()?.toInt() ?: 0; val min = r.s("displayValue").orEmpty()
        cortes[t]?.let { return Jugada(Clave.CORTE, seg, "", -1, it) }
        val n = o["participants"].lista().map { it.obj()?.get("athlete").obj().s("displayName").orEmpty() }; val lado = lados[o["team"].obj().s("id")] ?: -1
        val clave = when {
            t == "own-goal" -> Clave.AUTOGOL
            o.b("scoringPlay") -> if (t == "penalty---scored") Clave.GOL_PENAL else Clave.GOL
            t == "penalty---saved" || t == "penalty---missed" -> Clave.FALLADO
            t == "yellow-card" -> Clave.AMARILLA
            t == "red-card" -> if (texto.contains("second yellow", true)) Clave.SEGUNDA else Clave.ROJA
            t == "substitution" -> Clave.CAMBIO
            else -> return null
        }
        val otro = when (clave) { Clave.CAMBIO -> n.getOrNull(1); Clave.GOL -> n.getOrNull(1)?.takeIf { texto.isEmpty() || "Assisted by" in texto }; else -> null }
        return Jugada(clave, seg, min, lado, n.firstOrNull().orEmpty(), otro.orEmpty(), nota = if (clave == Clave.CAMBIO && "because of an injury" in texto) "lesionado" else "")
    }

    private fun tanda(l: List<JsonElement>, lados: Map<String?, Int>): Pair<List<Cobro>, List<Cobro>>? {
        val m = l.associate { x -> lados[x.obj().s("id")] to x.obj()?.get("shots").lista().sortedBy { it.obj().s("shotNumber")?.toIntOrNull() ?: 0 }.map { Cobro(it.obj().s("player").orEmpty(), it.obj().b("didScore")) } }
        return if (m.values.all { it.isEmpty() }) null else m[0].orEmpty() to m[1].orEmpty()
    }

    private fun datos(equipos: List<JsonElement>): List<Dato> {
        fun de(k: String) = equipos.firstOrNull { it.obj().s("homeAway") == k }.obj()?.get("statistics").lista().associate { it.obj().s("name") to it.obj().s("displayValue")?.toDoubleOrNull() }
        val a = de("home"); val b = de("away"); val out = ArrayList<Dato>()
        fun x(g: String, n: String, k: String, siempre: Boolean = false) { val p = a[k] ?: return; val q = b[k] ?: return; if (siempre || p + q > 0) out += Dato(g, n, p, q) }
        // el porcentaje que manda la fuente viene redondeado a una cifra: se calcula aparte
        fun pct(g: String, n: String, bien: String, de: String) { val p = a[de] ?: return; val q = b[de] ?: return; if (p > 0 && q > 0) out += Dato(g, n, 100 * (a[bien] ?: return) / p, 100 * (b[bien] ?: return) / q, true) }
        val p = a["possessionPct"] ?: 0.0; val q = b["possessionPct"] ?: 0.0
        // antes de la primera jugada la fuente manda todo en cero
        if (p + q == 0.0 && listOf("totalShots", "foulsCommitted", "wonCorners").all { (a[it] ?: 0.0) + (b[it] ?: 0.0) == 0.0 }) return emptyList()
        if (p + q > 0) out += Dato("Ataque", "Posesión", p, q, true)
        x("Ataque", "Tiros", "totalShots", true); x("Ataque", "Tiros al arco", "shotsOnTarget", true); x("Ataque", "Tiros bloqueados", "blockedShots"); x("Ataque", "Tiros de esquina", "wonCorners", true); x("Ataque", "Fueras de lugar", "offsides", true)
        x("Pases", "Pases", "totalPasses"); pct("Pases", "Pases acertados", "accuratePasses", "totalPasses"); x("Pases", "Centros", "totalCrosses"); x("Pases", "Pases largos", "totalLongBalls")
        x("Defensa", "Atajadas", "saves", true); x("Defensa", "Entradas ganadas", "effectiveTackles"); x("Defensa", "Intercepciones", "interceptions"); x("Defensa", "Despejes", "totalClearance")
        x("Disciplina", "Faltas", "foulsCommitted", true); x("Disciplina", "Amarillas", "yellowCards", true); x("Disciplina", "Rojas", "redCards", true)
        return out
    }
}
