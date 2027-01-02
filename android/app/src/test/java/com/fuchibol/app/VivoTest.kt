package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.vivo.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Reproduce partidos reales como los va viendo el teléfono y revisa qué avisos salen. */
class VivoTest {
    private fun real(id: String) = LectorVivo.detalle(javaClass.getResource("/vivo/$id.json")!!.readText())
    private val goles = setOf(Tipo.GOL, Tipo.GOL_PENAL, Tipo.AUTOGOL)

    /** El partido tal como estaba en el segundo [t]. Con [sinAutor], el marcador ya subió pero falta el detalle del gol. */
    private fun EnVivo.en(t: Int, sinAutor: Int = 0): EnVivo {
        val s = sucesos.filter { it.seg <= t }; fun g(l: Int) = s.count { it.lado == l && it.tipo in goles }
        return copy(estado = "in", detalle = "STATUS_FIRST_HALF", reloj = "${t / 60}'", local = local.copy(goles = g(0), penales = null), visita = visita.copy(goles = g(1), penales = null), sucesos = s.filter { it.tipo !in goles || it.seg <= t - sinAutor })
    }

    private fun reproducir(x: EnVivo, paso: Int = 20, sinAutor: Int = 0): List<Aviso> {
        val out = ArrayList<Aviso>(); var m: Memoria? = null
        fun ver(y: EnVivo) { val (n, a) = comparar(m, y); out += a; m = Memoria.de(n.texto()); assertEquals(n, m) }
        ver(x.copy(estado = "pre", detalle = "STATUS_SCHEDULED", local = x.local.copy(goles = 0), visita = x.visita.copy(goles = 0), sucesos = emptyList()))
        for (t in 0..7800 step paso) ver(x.en(t, sinAutor))
        ver(x); ver(x)
        return out
    }

    private fun revisar(x: EnVivo, a: List<Aviso>) {
        val n = a.filter { it.nuevo }
        assertEquals("goles ${x.id}", x.local.goles + x.visita.goles, n.count { it.clave.startsWith("gol") }); assertEquals(0, n.count { it.clave.startsWith("anulado") })
        assertEquals("rojas ${x.id}", x.sucesos.filter { it.tipo == Tipo.ROJA }.distinctBy { it.jugador }.size, n.count { it.clase == Clase.ROJA })
        assertEquals(1, n.count { it.clave == "inicio" }); assertEquals(1, n.count { it.clave == "final" })
        assertEquals("fallados ${x.id}", x.sucesos.count { it.tipo == Tipo.FALLADO }, n.count { it.clave.startsWith("fallo") })
        assertEquals("sin repetir ${x.id}", n.size, n.map { it.clave }.distinct().size)
    }

    @Test fun penalPitadoYConvertido() {
        val x = real("401879190"); val a = reproducir(x); revisar(x, a); assertEquals(5, x.visita.goles)
        val i = a.indexOfFirst { it.clase == Clase.PENAL }; val g = a.indexOfFirst { it.clase == Clase.GOL }
        assertEquals("¡Penalti para Leeds United!", a[i].titulo); assertTrue(i < g); assertEquals(1, a.count { it.clase == Clase.PENAL })
        assertEquals("¡Gol de Leeds United!", a[g].titulo); assertEquals("Hull City 0 - 1 Leeds United\nDominic Calvert-Lewin (de penalti), 5'", a[g].texto)
    }

    @Test fun penalAtajado() {
        val x = real("401937810"); val a = reproducir(x); revisar(x, a)
        assertEquals(listOf("¡Penalti para Independiente Santa Fe!", "Independiente Santa Fe falló el penalti"), a.filter { it.clase == Clase.PENAL }.map { it.titulo })
        // el VAR confirma un penalti que ya se había avisado: no se repite
        assertEquals(listOf("¡Penalti para Leeds United!", "Leeds United falló el penalti"), reproducir(real("401879201")).filter { it.clase == Clase.PENAL }.map { it.titulo })
    }

    @Test fun finalPorPenales() {
        val x = real("401940757"); val a = reproducir(x); revisar(x, a)
        assertEquals("Final: Atlético Bucaramanga 1 - 3 Independiente Santa Fe", a.last().titulo); assertEquals("Independiente Santa Fe gana 4-3 en los penales.", a.last().texto)
    }

    @Test fun autorTardeYGolAnulado() {
        val x = real("401934688"); val a = reproducir(x, sinAutor = 60); revisar(x, a)
        assertTrue(a.any { !it.nuevo && it.clase == Clase.GOL }) // el autor llega después y corrige sin sonar
        val y = x.en(3000).copy(local = x.local.copy(goles = 1, penales = null), visita = x.visita.copy(goles = 0, penales = null), sucesos = emptyList()); val sin = y.copy(local = y.local.copy(goles = 0))
        var m = comparar(null, y).also { assertTrue(it.second.isEmpty()) }.first // empezado: no cuenta lo viejo
        m = comparar(m, sin).also { assertTrue(it.second.isEmpty()) }.first // una sola lectura menor puede ser un retraso de la fuente
        repeat(LECTURAS_ANULADO - 2) { m = comparar(m, sin).also { assertTrue(it.second.isEmpty()) }.first }
        val (n, av) = comparar(m, sin); assertEquals("Gol anulado a Millonarios".length > 0, av.single().titulo.startsWith("Gol anulado a ")); assertTrue(comparar(n, sin).second.isEmpty())
        assertEquals(1, comparar(n, y).second.count { it.clase == Clase.GOL && it.nuevo })
    }

    /** La lectura liviana va adelante y el detalle llega cada 40 segundos: cada cosa se cuenta una vez y los goles salen con la primera. */
    @Test fun ligeraYDetalle() {
        for (id in listOf("401879190", "401879201", "401934688", "401937810", "401940757")) revisarFundido(real(id))
    }

    private fun revisarFundido(x: EnVivo) {
        val sin = setOf(Tipo.PENAL, Tipo.SIN_PENAL, Tipo.FALLADO); fun ligera(y: EnVivo) = y.copy(sucesos = y.sucesos.filter { it.tipo !in sin })
        val out = ArrayList<Aviso>(); var m: Memoria? = Memoria("pre"); var d: EnVivo? = null; val cuando = HashMap<String, Int>()
        fun ver(y: EnVivo, t: Int) { val (n, a) = comparar(m, y); m = n; out += a; for (v in a) cuando.putIfAbsent(v.clave, t) }
        for (t in 0..7800 step 5) { ver(fundir(ligera(x.en(t)), d), t); if (t % 40 == 0) { d = x.en(maxOf(0, t - 10)); ver(fundir(ligera(x.en(t)), d), t) } }
        ver(fundir(ligera(x), d), 7805); ver(fundir(ligera(x), x), 7805); revisar(x, out)
        for (l in 0..1) x.sucesos.filter { it.lado == l && it.tipo in goles }.forEachIndexed { i, s -> assertTrue("${x.id} gol$l-$i", cuando.getValue("gol$l-$i") - s.seg <= 5) }
    }

    @Test fun rojaSinNombre() {
        val x = real("401934688").en(0); val a = Suceso(Tipo.ROJA, 1800, "30'", 0); val (m, l) = comparar(Memoria("in"), x.copy(sucesos = listOf(a))); assertEquals(1, l.size)
        val (m2, l2) = comparar(m, x.copy(sucesos = listOf(a.copy(jugador = "Pérez")))); assertTrue(l2.isEmpty()); assertTrue(comparar(m2, x.copy(sucesos = listOf(a.copy(jugador = "Pérez")))).second.isEmpty())
    }

    @Test fun varQuitaElPenal() {
        val x = real("401934688").en(0); val p = Suceso(Tipo.PENAL, 600, "10'", 0); val v = Suceso(Tipo.SIN_PENAL, 720, "12'", 0)
        val (m, a) = comparar(Memoria("in"), x.copy(sucesos = listOf(p))); assertEquals(1, a.size)
        val (m2, b) = comparar(m, x.copy(sucesos = listOf(p, v))); assertEquals("El VAR anuló el penalti", b.single().titulo); assertTrue(comparar(m2, x.copy(sucesos = listOf(p, v))).second.isEmpty())
        assertTrue(comparar(Memoria("in"), x.copy(sucesos = listOf(v))).second.isEmpty()) // revisó y no había nada
    }

    /** Con FUCHIBOL_VIVO=<carpeta de detalles> repite la revisión en todos los partidos que haya. */
    @Test fun muchosPartidos() {
        val dir = System.getenv("FUCHIBOL_VIVO") ?: return
        val l = File(dir).listFiles().orEmpty().map { LectorVivo.detalle(it.readText()) }.filter { it.terminado }; val av = l.flatMap { x -> revisarFundido(x); reproducir(x).also { revisar(x, it) } }
        println("VIVO partidos=${l.size} avisos=${av.count { it.nuevo }} " + av.filter { it.nuevo }.groupingBy { it.clave.takeWhile { c -> c.isLetter() } }.eachCount() + " sinEquipo=" + av.count { it.titulo == "¡Penalti!" })
        println("VIVO penaltis pitados en la fuente=" + l.sumOf { x -> x.sucesos.count { it.tipo == Tipo.PENAL } } + " cobrados=" + l.sumOf { x -> x.sucesos.count { it.tipo == Tipo.GOL_PENAL || it.tipo == Tipo.FALLADO } })
    }

    @Test fun ligaBetplay() {
        val e = Estado.construir(::leerDato, Bajados(espn = listOf(javaClass.getResource("/vivo/col_202612.json")!!.readText())))
        val col = e.partidos.filter { it.div == "COL" }; val f = col.last { it.jugado }
        assertEquals(listOf("COL|Bucaramanga", "COL|Santa Fe", 1, 3), listOf(f.local, f.visita, f.gl, f.gv)); assertEquals(1, col.count { it.dia == f.dia && it.local == f.local })
        assertEquals(20, e.plantel("COL").size)
        // los tiros y córners llegan al modelo, venga el resultado de la app o de la fuente; en Argentina no se usan
        assertTrue(col.count { it.jugado && it.dia > 20088 && it.tirosL != null && it.remates != null && it.corners != null } > 850)
        assertTrue(e.partidos.filter { it.div == "BRA" && it.jugado && it.dia > 20064 }.count { it.remates != null } > 700); assertTrue(e.partidos.none { it.div == "ARG" && it.remates != null })
        val bajado = Lector({ "COL" }, { emptyList() }, emptyMap()).espn(javaClass.getResource("/vivo/col_202612.json")!!.readText(), "COL", Estado.equivalencias(::leerDato)).filter { it.jugado }
        println("VIVO COL bajados=${bajado.size} con tiros=${bajado.count { it.remates != null }}")
        val sinTiros = bajado.map { it.copy(tirosL = null, tirosV = null, remates = null, corners = null) }; assertEquals(bajado.map { it.remates }, unir(listOf(sinTiros, bajado)) { -1 }.map { it.remates })
        // con solo la primera fecha del año siguiente publicada, siguen estando todos
        val fecha = """{"events":[""" + e.plantel("COL").let { val ids = kotlinx.serialization.json.Json.parseToJsonElement(leerDato("espn.json")).let { j -> (j as kotlinx.serialization.json.JsonObject).getValue("equipos") as kotlinx.serialization.json.JsonObject }.entries.associate { (k, v) -> (v as kotlinx.serialization.json.JsonPrimitive).content to k }
            it.take(16).chunked(2).mapIndexed { i, (a, b) -> """{"id":"$i","uid":"l:650","status":{"type":{"state":"pre","name":"STATUS_SCHEDULED"}},"competitions":[{"date":"2027-01-20T01:00Z","competitors":[{"homeAway":"home","team":{"id":"${ids[a]}"}},{"homeAway":"away","team":{"id":"${ids[b]}"}}]}]}""" }.joinToString(",") } + "]}"
        val e2 = Estado.construir(::leerDato, Bajados(espn = listOf(fecha))); assertEquals(8, e2.partidos.count { it.div == "COL" && !it.jugado }); assertEquals(20, e2.plantel("COL").size)
        val n = Estado.construir(::leerDato, Bajados(espn = listOf(fecha.replaceFirst(Regex("\"team\":\\{\"id\":\"\\d+\""), "\"team\":{\"displayName\":\"Recién Ascendido\",\"id\":\"999999\""))))
        val q = n.partidos.first { it.local == "COL|Recién Ascendido" }; assertEquals(1.0, n.predecir(q).p.sum(), 1e-9); assertEquals("Recién Ascendido", n.nombre(q.local))
        val r = e.registros.filter { it.partido.div == "COL" }; println("VIVO COL partidos=${col.size} plantel=${e.plantel("COL").map(e::nombre)} examen=${r.size} acierto=${r.count { it.acierto } * 100.0 / r.size}")
        println("VIVO COL logloss=" + r.sumOf { q -> -Math.log(q.p[com.fuchibol.app.motor.signoDe(q.partido.gl!!, q.partido.gv!!)]) } / r.size)
        println("VIVO COL frecuencias=" + r.groupingBy { com.fuchibol.app.motor.signoDe(it.partido.gl!!, it.partido.gv!!) }.eachCount())
        println("VIVO tabla COL " + com.fuchibol.app.juego.tabla(e, "COL").filas.take(5).map { e.nombre(it.clave) + " " + it.pj })
    }

    @Test fun saleLesionado() {
        val x = real("401882700"); val a = reproducir(x).filter { it.clase == Clase.LESION }
        val y = a.first { it.jugador == "Lamine Yamal" }; assertEquals("Se lesionó Lamine Yamal", y.titulo); assertEquals(x.sucesos.first { it.jugador == "Lamine Yamal" && it.tipo == Tipo.LESION }.lado, y.lado)
        assertTrue(y.texto, y.texto.startsWith("Sale de Barcelona, ") && "Entra Karim Adeyemi" in y.texto); assertEquals(a.size, a.map { it.clave }.distinct().size)
        // a quien solo atienden en la cancha y sigue jugando no se le da por lesionado
        assertEquals(x.sucesos.count { it.tipo == Tipo.LESION }, a.size); assertEquals(2, a.size)
        assertTrue(LectorFicha.leer(javaClass.getResource("/vivo/401882700.json")!!.readText()).jugadas.any { it.clave == Clave.CAMBIO && it.otro == "Lamine Yamal" && it.nota.isNotEmpty() })
    }

    @Test fun porQueAnularonElGol() {
        fun motivos(id: String) = real(id).sucesos.filter { it.tipo == Tipo.ANULADO }.map { it.jugador to it.nota }
        assertEquals(listOf("Justin Kluivert" to "Fuera de lugar de Justin Kluivert", "Amine Adli" to "Fuera de lugar de Amine Adli"), motivos("401879216"))
        assertEquals(listOf("Iñaki Williams" to "Mano de Iñaki Williams"), motivos("401882774"))

        // el gol sube al marcador, lo quitan y el relato cuenta el motivo un poco después
        val x = real("401882774"); val s = x.sucesos.first { it.tipo == Tipo.ANULADO }; val l = s.lado
        fun en(goles: Int, con: Boolean) = x.copy(estado = "in", detalle = "STATUS_FIRST_HALF", reloj = "18'", local = x.local.copy(goles = if (l == 0) goles else 0), visita = x.visita.copy(goles = if (l == 1) goles else 0), sucesos = if (con) listOf(s) else emptyList())
        fun correr(vararg p: EnVivo): List<Aviso> { var m: Memoria? = Memoria("in"); return p.flatMap { y -> comparar(m, y).let { (n, a) -> m = Memoria.de(n.texto()); assertEquals(n, m); a } } }
        val nombre = listOf(x.local, x.visita)[l].nombre
        val tarde = correr(en(1, false), en(0, false), en(0, false), en(0, false), en(0, true), en(0, true), en(1, true))
        assertEquals(listOf("¡Gol de $nombre!" to true, "Gol anulado a $nombre" to true, "Gol anulado a $nombre" to false, "¡Gol de $nombre!" to true), tarde.map { it.titulo to it.nuevo })
        assertEquals(tarde[1].clave, tarde[2].clave); assertTrue(tarde[2].texto, tarde[2].texto.startsWith("Mano de Iñaki Williams\nLo había hecho Iñaki Williams, 17'\n"))
        assertNotEquals("el gol que sí vale tiene que sonar", tarde[0].clave, tarde[3].clave)
        // si el motivo ya estaba, sale de una vez
        val junto = correr(en(1, false), en(0, true), en(0, true), en(0, true), en(0, true)); assertEquals(2, junto.size); assertTrue(junto[1].texto.startsWith("Mano de Iñaki Williams"))
        // lo que guardó la versión anterior se sigue leyendo
        assertNotNull(Memoria.de("""{"e":"in","g":[[],["x"]],"r":[],"p":[],"f":[],"b":0,"t":false}"""))
    }
}
