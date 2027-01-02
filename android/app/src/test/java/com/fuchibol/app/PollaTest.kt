package com.fuchibol.app

import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.polla.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.time.Instant

/** Las cuentas de la polla, sin red. */
class PollaTest {
    private val e by lazy { estadoReal }
    private val jugado = e.partidos.last { it.jugado && it.div == "E0" && it.gl!! > it.gv!! && it.inicio != null }
    private fun cita(p: Partido, ml: Int, mv: Int, id: String = idCita(e.clave(p)), creada: Long = 0, inicio: Long = p.inicio!!) = Cita(id, e.clave(p), p.div, p.local, p.visita, p.dia, Instant.ofEpochSecond(inicio), ml, mv, Instant.ofEpochSecond(creada))
    private val gente = listOf("a" to "Ana", "b" to "Beto", "c" to "Caro").map { Miembro(it.first, it.second, Instant.EPOCH) }

    @Test fun codigos() {
        val c = codigoNuevo(); assertEquals(c, leerCodigo(c)); assertEquals("ABCD2345", leerCodigo("Entra a mi polla en Fuchibol con el código abcd-2345 y juega")); assertEquals("ABCD2345", leerCodigo(" abcd 2345 "))
        assertNull(leerCodigo("hola")); assertNull(leerCodigo("ABCD-O123")); assertEquals(200, List(200) { codigoNuevo() }.toSet().size)
    }

    @Test fun tablaYTrampas() {
        val gl = jugado.gl!!; val gv = jugado.gv!!; val t = jugado.inicio!! * 1000
        // Ana exacto; Beto también, pero puesto con el partido empezado porque alguien corrió la hora; Caro falló y el modelo acertó el resultado
        val c = cita(jugado, gl + 1, gv, inicio = jugado.inicio!! + 7200)
        val p = Polla("ABCD2345", "x", "a", listOf("E0"), miembros = gente, citas = mapOf(c.id to c), destapadas = mapOf(c.id to mapOf("a" to Jugada(gl, gv, t - 1), "b" to Jugada(gl, gv, t + 60_000), "c" to Jugada(gv, gl, t - 5), "ido" to Jugada(gl, gv, t - 9))))
        val l = p.tabla(e); assertEquals(listOf("Ana 1 3", "Modelo 2 1", "Beto 3 0", "Caro 3 0"), l.map { "${it.apodo} ${it.puesto} ${it.puntos}" })
        // si solo jugó quien ya no está, el partido no cuenta para nadie
        assertEquals(0, p.copy(miembros = gente.drop(1), destapadas = mapOf(c.id to mapOf("ido" to Jugada(gl, gv, t - 9)))).tabla(e).sumOf { it.jugados })
        // dos teléfonos crearon el mismo partido: manda el más viejo
        val d = cita(jugado, 0, 0, "otro", creada = 50)
        assertEquals(listOf(c.id), p.copy(citas = mapOf(d.id to d, c.id to c)).cotejos(e).map { it.cita.id })
    }

    @Test fun seGuardaYSeLee() {
        val c = cita(jugado, 2, 1); val p = Polla("ABCD2345", "Los del barrio", "a", listOf("E0", "COL"), listOf("z"), gente, mapOf(c.id to c), mapOf(c.id to mapOf("a" to Jugada(1, 0, 5))), mapOf(c.id to null, "k" to Jugada(3, 2, 9)), Instant.parse("2027-01-01T10:00:00.123456Z"))
        val q = polla(p.aJson()); assertEquals(p.aJson(), q.aJson()); assertTrue("k" in q.mias && c.id in q.mias)
    }

    @Test fun leeLaConfiguracion() {
        val t = """{"project_info":{"project_id":"fuchi"},"client":[{"client_info":{"android_client_info":{"package_name":"com.fuchibol.app.nuevo"}},"oauth_client":[{"client_id":"android.x","client_type":1},{"client_id":"web.x","client_type":3}],"api_key":[{"current_key":"K"}],"services":{"appinvite_service":{"other_platform_oauth_client":[]}}}]}"""
        val p = Proyecto.leer(t, "com.fuchibol.app.nuevo")!!; assertEquals("fuchi K web.x", "${p.id} ${p.clave} ${p.clienteWeb}"); assertNull(Proyecto.leer(t, "otra")); assertNull(Proyecto.leer(t.replace("\"client_type\":3", "\"client_type\":1"), "com.fuchibol.app.nuevo"))
    }
}

/**
 * Tres teléfonos contra los emuladores de Firebase con las reglas de verdad (firebase/firestore.rules).
 * firebase emulators:start --only auth,firestore --project demo-fuchibol, y FUCHIBOL_FIREBASE=1.
 */
class PollaReglasTest {
    private val e0 by lazy { estadoReal }
    private val proyecto = Proyecto("demo-fuchibol", "x", "web", "http://127.0.0.1:8085", "http://127.0.0.1:9099/identitytoolkit.googleapis.com", "http://127.0.0.1:9099/securetoken.googleapis.com")
    private val corrida = System.nanoTime().toString()
    private inner class Tel(val quien: String) {
        val nube = Nube(proyecto); val recuperados = ArrayList<Pronostico>(); val archivo = Files.createTempDirectory("polla").resolve("p.json").toFile(); val a = Amigos(nube, archivo, recuperados::add)
        val credencial = """{"sub":"$quien$corrida","email":"$quien$corrida@x.co","email_verified":true}"""
        val c get() = a.circulo.value; val uid get() = c.uid!!
        fun entrar(): Tel { runBlocking { a.entrar(credencial); if (c.apodo.isEmpty()) a.llamarse(quien) }; return this }
        fun al(e: Estado, vararg p: Pronostico) { runBlocking { a.sincronizar(e, p.toList(), true) }; assertFalse("sin red $quien", c.sinRed) }
    }
    private fun niega(que: String, f: () -> Unit) { try { f(); fail("dejó $que") } catch (x: Rechazo) { assertTrue("$que: $x", x.sinPermiso) } }

    /** El mismo estado con otros partidos. */
    private fun con(l: List<Partido>): Estado = Estado::class.java.declaredConstructors.first { it.parameterCount == 10 }.let { c ->
        fun f(n: String) = Estado::class.java.getDeclaredField(n).also { it.isAccessible = true }.get(e0)
        c.newInstance(e0.motor, e0.selecciones, l, e0.jugadosClubes, e0.jugadosSel, e0.registros, f("fichas"), e0.paises, e0.copas, f("jugadosCopa")) as Estado }
    private fun pron(e: Estado, p: Partido, a: Int, b: Int) = Pronostico(e.clave(p), p.div, p.local, p.visita, p.dia, a, b, 1, 1)

    @Test fun unaPollaCompleta() {
        org.junit.Assume.assumeTrue(System.getenv("FUCHIBOL_FIREBASE") == "1")
        val ana = Tel("Ana").entrar(); val beto = Tel("Beto").entrar(); val caro = Tel("Caro").entrar()
        val t = System.currentTimeMillis() / 1000; val base = e0.partidos.filter { !it.jugado && it.div == "E0" }.take(3)
        val pronto = base[0].copy(inicio = t + 14); val luego = base[1].copy(inicio = t + 7200); val otra = base[2].copy(inicio = t + 9000); val e = con(listOf(pronto, luego, otra))
        val g = runBlocking { ana.a.crear("Los del barrio", listOf("E0")) }; val r = "grupos/$g"; val pid = idCita(e.clave(pronto)); val lid = idCita(e.clave(luego))

        // desde afuera solo se ve el nombre, y no se puede listar ni leer por dentro
        assertEquals("Los del barrio", runBlocking { beto.a.mirar(g) }!!.nombre); assertNull(runBlocking { beto.a.mirar("ZZZZZZZZ") })
        niega("listar grupos") { beto.nube.listar("grupos") }; niega("ver miembros") { beto.nube.listar("$r/miembros") }; niega("leer otro usuario") { beto.nube.leer("usuarios/${ana.uid}") }
        runBlocking { beto.a.unirse(g); caro.a.unirse(g) }; assertEquals(3, caro.c.pollas.single().miembros.size)

        ana.al(e, pron(e, pronto, 2, 1), pron(e, luego, 1, 0)); beto.al(e, pron(e, pronto, 0, 0)); ana.al(e, pron(e, pronto, 2, 1), pron(e, luego, 1, 0))
        assertEquals(setOf(pid, lid), beto.c.pollas.single().citas.keys); assertTrue(ana.c.pollas.single().tiene(e, pron(e, luego, 1, 0))); assertFalse(ana.c.pollas.single().tiene(e, pron(e, luego, 3, 0)))

        // la foto: la pone quien administra, la ven los miembros y cambiarla borra la anterior
        val jpg = ByteArray(30_000) { (it % 251).toByte() }; runBlocking { ana.a.ponerFoto(g, jpg) }; val f1 = ana.c.pollas.single().foto; beto.al(e); assertArrayEquals(jpg, beto.a.foto(beto.c.pollas.single())!!.readBytes())
        niega("foto de un miembro") { beto.nube.guardar(listOf(Poner("$r/fotos/AAAAAAAA", mapOf("jpg" to jpg), nuevo = true))) }; niega("foto enorme") { ana.nube.guardar(listOf(Poner("$r/fotos/AAAAAAAA", mapOf("jpg" to ByteArray(160_000)), nuevo = true))) }
        niega("foto que no es imagen") { ana.nube.guardar(listOf(Poner("$r/fotos/AAAAAAAA", mapOf("jpg" to "hola"), nuevo = true))) }; niega("ver la foto desde afuera") { Tel("Dora").entrar().nube.leer("$r/fotos/$f1") }; niega("nombre de foto raro") { ana.nube.guardar(listOf(Poner(r, mapOf("foto" to "../x"), parcial = true))) }
        runBlocking { ana.a.ponerFoto(g, jpg.reversedArray()); ana.a.cambiar(g, "Los de siempre", listOf("E0")) }; assertNull(ana.nube.leer("$r/fotos/$f1")); caro.al(e); assertEquals("Los de siempre", caro.c.pollas.single().nombre); assertArrayEquals(jpg.reversedArray(), caro.a.foto(caro.c.pollas.single())!!.readBytes())
        runBlocking { ana.a.ponerFoto(g, null) }; beto.al(e); assertNull(beto.a.foto(beto.c.pollas.single())); runBlocking { ana.a.ponerFoto(g, jpg) }; val f3 = ana.c.pollas.single().foto

        // trampas antes del partido
        niega("ver el ajeno") { beto.nube.leer("$r/partidos/$pid/marcadores/${ana.uid}") }; niega("listar los ajenos") { beto.nube.listar("$r/partidos/$pid/marcadores") }
        val m = mapOf("gl" to 5, "gv" to 0)
        niega("escribir por otro") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid/marcadores/${ana.uid}", m, listOf("puesto")))) }
        niega("borrar el de otro") { beto.nube.guardar(listOf(Borrar("$r/partidos/$pid/marcadores/${ana.uid}"))) }
        niega("que quien administra borre el de un miembro") { ana.nube.guardar(listOf(Borrar("$r/partidos/$pid/marcadores/${beto.uid}"))) }
        niega("inventar la hora") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid/marcadores/${beto.uid}", m + ("puesto" to Instant.ofEpochSecond(t - 9999))))) }
        niega("goles negativos") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid/marcadores/${beto.uid}", mapOf("gl" to -1, "gv" to 0), listOf("puesto")))) }
        niega("cambiar lo del modelo") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid", mapOf("ml" to 9), listOf("tocado"), parcial = true))) }
        niega("correr la hora al pasado") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid", mapOf("inicio" to Instant.ofEpochSecond(t - 60), "por" to beto.uid), listOf("tocado"), parcial = true))) }
        niega("borrar un partido") { beto.nube.guardar(listOf(Borrar("$r/partidos/$pid"))) }
        niega("cambiar el grupo") { beto.nube.guardar(listOf(Poner(r, mapOf("dueno" to beto.uid), parcial = true))) }
        niega("sacar a otro") { beto.nube.guardar(listOf(Borrar("$r/miembros/${caro.uid}"))) }
        niega("dejar el grupo sin cabeza") { ana.nube.guardar(listOf(Borrar("$r/miembros/${ana.uid}"))) }
        val tarde = e.clave(otra).let { mapOf("clave" to it, "div" to "E0", "local" to otra.local, "visita" to otra.visita, "dia" to otra.dia, "ml" to 1, "mv" to 1, "por" to beto.uid) }
        niega("crear un partido ya empezado") { beto.nube.guardar(listOf(Poner("$r/partidos/viejo", tarde + ("inicio" to Instant.ofEpochSecond(t - 60)), listOf("creado", "tocado"), nuevo = true))) }
        niega("crear uno de otra liga") { beto.nube.guardar(listOf(Poner("$r/partidos/liga", tarde + ("div" to "SP1") + ("inicio" to Instant.ofEpochSecond(t + 600)), listOf("creado", "tocado"), nuevo = true))) }

        // la hora del segundo cambia y se corrige sola
        val movido = luego.copy(inicio = t + 10800); val e2 = con(listOf(pronto, movido, otra)); caro.al(e2); ana.al(e2, pron(e, pronto, 2, 1), pron(e, luego, 1, 0)); assertEquals(t + 10800, ana.c.pollas.single().citas.getValue(lid).inicio.epochSecond)

        Thread.sleep(maxOf(0, (t + 18) * 1000 - System.currentTimeMillis()))
        // empezó: se ven todos y ya nadie puede tocar nada
        niega("cambiar el propio tarde") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid/marcadores/${beto.uid}", m, listOf("puesto")))) }
        niega("poner tarde") { caro.nube.guardar(listOf(Poner("$r/partidos/$pid/marcadores/${caro.uid}", m, listOf("puesto")))) }
        niega("volver a tapar") { beto.nube.guardar(listOf(Poner("$r/partidos/$pid", mapOf("inicio" to Instant.ofEpochSecond(t + 600), "por" to beto.uid), listOf("tocado"), parcial = true))) }
        val fin = con(listOf(pronto.copy(gl = 2, gv = 1), movido, otra)); beto.al(fin, pron(fin, pronto, 9, 9)); caro.al(fin)
        assertEquals(setOf(ana.uid, beto.uid), caro.c.pollas.single().destapadas.getValue(pid).keys); assertFalse(lid in caro.c.pollas.single().destapadas)
        assertEquals(listOf("Ana 1 3", "Beto 2 0", "Caro 2 0", "Modelo 2 0"), caro.c.pollas.single().tabla(fin).map { "${it.apodo} ${it.puesto} ${it.puntos}" })

        // otro teléfono de Ana recupera lo que aún no empieza, y el archivo guardado alcanza para seguir
        val ana2 = Tel("Ana").entrar(); assertEquals("Ana", ana2.c.apodo); ana2.al(fin); assertEquals(listOf("1-0"), ana2.recuperados.map { "${it.gl}-${it.gv}" })
        val otraVez = Amigos(Nube(proyecto), ana2.archivo) { }; assertEquals(ana2.uid, otraVez.circulo.value.uid); runBlocking { otraVez.sincronizar(fin, emptyList(), true) }; assertEquals(3, otraVez.circulo.value.pollas.single().miembros.size); assertFalse(otraVez.circulo.value.sinRed)

        // sacan a Beto: no ve nada, no vuelve y no deja rastro
        runBlocking { ana.a.sacar(g, beto.uid) }; niega("ver tras salir") { beto.nube.listar("$r/partidos") }; beto.al(fin); beto.al(fin); assertTrue(beto.c.pollas.isEmpty())
        try { runBlocking { beto.a.unirse(g) }; fail("volvió") } catch (x: Aviso) { assertTrue(x.message!!, "no permite" in x.message!!) }
        assertEquals(setOf(ana.uid), caro.nube.listar("$r/partidos/$pid/marcadores").map { it.id }.toSet())

        // Ana borra su cuenta: Caro queda a cargo; cuando Caro sale, el grupo desaparece
        runBlocking { ana.a.borrarTodo(ana.credencial) }; assertNull(ana.c.uid); caro.al(fin); caro.c.pollas.single().let { assertEquals(caro.uid, it.dueno); assertEquals(listOf("Caro"), it.miembros.map { x -> x.apodo }) }
        runBlocking { caro.a.llamarse("Carolina"); caro.a.cambiar(g, "Otro", listOf("E0", "COL")); caro.a.salir(g) }; assertTrue(caro.c.pollas.isEmpty()); assertNull(caro.nube.leer(r)); niega("foto de un grupo borrado") { caro.nube.leer("$r/fotos/$f3") }; assertEquals(emptyList<String>(), caro.nube.leer("usuarios/${caro.uid}")!!.lista("grupos"))
    }
}
private val estadoReal by lazy { Estado.construir(::leerDato, Bajados()) }
