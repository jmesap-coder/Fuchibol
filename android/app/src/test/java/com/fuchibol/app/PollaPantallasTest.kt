package com.fuchibol.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.juego.*
import com.fuchibol.app.polla.*
import com.fuchibol.app.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.nio.file.Files
import java.time.Instant

/** Las pantallas de la polla con partidos reales de la app, gente inventada y una nube de mentira que no trae nada nuevo. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class PollaPantallasTest {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()
    private val app: App get() = ApplicationProvider.getApplicationContext()
    private val pedidos = java.util.concurrent.atomic.AtomicInteger()
    private val nube = ServidorFalso { r -> pedidos.incrementAndGet(); when {
        "/token" in r -> ServidorFalso.Respuesta(200, """{"refresh_token":"r","id_token":"i","expires_in":"3600"}""".toByteArray())
        r.contains("/marcadores?") -> ServidorFalso.Respuesta(200, "{}".toByteArray())
        "runQuery" in r -> ServidorFalso.Respuesta(200, "[]".toByteArray())
        else -> ServidorFalso.Respuesta(404, """{"error":{"status":"NOT_FOUND"}}""".toByteArray())
    } }
    @After fun cerrar() { nube.cerrar(); app.amigos = null }

    private val gente = listOf("yo" to "Juancho", "b" to "Caro", "c" to "Beto", "d" to "La Mona", "e" to "Andrés Felipe").mapIndexed { i, (u, a) -> Miembro(u, a, Instant.ofEpochSecond(i.toLong())) }

    private fun modelo(uid: String? = "yo", apodo: String = "Juancho", grupos: (Estado) -> List<Polla> = { listOf(llena(it)) }): Modelo {
        val m = Modelo(app); val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        val e = m.repo.estado.value!!; val f = Files.createTempDirectory("polla").resolve("p.json").toFile()
        if (uid != null) f.writeText(buildJsonObject { put("uid", uid); put("fresca", "r"); put("apodo", apodo); putJsonArray("pollas") { grupos(e).forEach { add(it.aJson()) } } }.toString())
        app.amigos = Amigos(Nube(Proyecto("p", "k", "w", nube.base, nube.base, nube.base)), f) { }
        return Modelo(app).also { it.pestana = 3; it.vistaTu = 3; if (System.getenv("FUCHIBOL_RED") == "1") Escudos.activo = true }
    }

    private fun cita(e: Estado, p: Partido): Cita { val r = e.registros.firstOrNull { it.partido == p }?.marcador ?: e.predecir(p).marcador; return Cita(idCita(e.clave(p)), e.clave(p), p.div, p.local, p.visita, p.dia, cierre(p), r.local, r.visita, Instant.EPOCH) }
    private fun llena(e: Estado, nombre: String = "Los del barrio"): Polla {
        val l = e.partidos.filter { it.jugado && it.div == "E0" && it.inicio != null }.takeLast(12); val c = l.map { cita(e, it) }
        val dados = mapOf("yo" to listOf(0, 1, 9, 0), "b" to listOf(1, 0, 1, 9), "c" to listOf(9, 1, 9, 1), "d" to listOf(1, 9, 9, 9), "e" to listOf(0, 9, 9, 9))
        fun j(p: Partido, k: Int) = when (k) { 0 -> Jugada(p.gl!!, p.gv!!, 1); 1 -> Jugada(p.gl!! + 1, p.gv!! + 1, 1); else -> Jugada(p.gv!! + 1, p.gl!! + 2, 1) }
        return Polla("KM7RXW4P", nombre, "yo", listOf("E0", "COL", "UCL"), miembros = gente, citas = c.associateBy { it.id }, leido = Instant.now(),
            destapadas = l.mapIndexed { i, p -> c[i].id to dados.filterKeys { it != "e" || i % 3 == 0 }.mapValues { (_, d) -> j(p, d[i % 4]) } }.toMap())
    }

    private fun ver(n: String, m: Modelo, tema: Int = 1, antes: () -> Unit = {}) {
        regla.setContent { Tema(tema) { Aplicacion(m) } }; asentar(); antes(); asentar(); if (Escudos.activo) repeat(12) { Thread.sleep(300); regla.waitForIdle() }
        regla.onRoot().captureRoboImage("build/pantallas/$n.png")
    }
    private fun asentar() { regla.waitForIdle(); Thread.sleep(500); regla.waitForIdle() }

    @Test fun sinEntrar() = ver("p1_entrada", modelo(uid = null))
    /** La cuenta es opcional: se pone un marcador, se guarda y no sale ni una petición a la nube. */
    @Test fun sinCuentaTodoSigue() {
        val m = modelo(uid = null); val e = m.repo.estado.value!!; val x = e.partidos.first { !it.jugado && it.div == "E0" && cierre(it) > Instant.now() }; m.ir(Ruta.Partido(x.cruce(e)))
        regla.setContent { Tema(1) { Aplicacion(m) } }; asentar()
        regla.waitUntil(10000) { regla.onAllNodesWithText("Guardar ", substring = true).fetchSemanticsNodes().isNotEmpty() }; regla.onNode(hasText("Guardar ", substring = true)).performScrollTo().performClick(); asentar()
        assertNotNull(m.repo.gustos.pronosticos.value[e.clave(x)]); regla.onAllNodesWithText("tus grupos", substring = true).assertCountEquals(0); regla.onAllNodesWithText("Google", substring = true).assertCountEquals(0)
        kotlinx.coroutines.runBlocking { app.sincronizarAmigos(true) }; assertEquals(0, pedidos.get())
    }
    @Test fun sinEntrarNoche() = ver("p1b_entrada", modelo(uid = null), 2)
    @Test fun apodo() = ver("p2_apodo", modelo(apodo = "") { emptyList() })
    @Test fun sinGrupos() = ver("p3_sin_grupos", modelo { emptyList() })
    @Test fun grupos() = ver("p4_grupos", modelo { e -> listOf(llena(e), llena(e, "Oficina").let { p -> p.copy(id = "ABCD2345", destapadas = emptyMap()) }) })
    @Test fun tabla() { val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); ver("p5_tabla", m); regla.onNodeWithContentDescription("Andrés Felipe", substring = true).assertExists(); regla.onAllNodesWithText("no se pudieron actualizar", substring = true).assertCountEquals(0) }
    /** Con foto de grupo y el resto de la lista desde el cuarto. */
    @Test fun podioConFoto() {
        val m = modelo { e -> listOf(llena(e).copy(foto = "AAAAAAAA"), llena(e, "Oficina").copy(id = "ABCD2345", dueno = "b")) }
        val x = android.graphics.Bitmap.createBitmap(900, 600, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas(x).apply { drawColor(0xFF1F6B3A.toInt()); val p = android.graphics.Paint().apply { color = -1; style = android.graphics.Paint.Style.STROKE; strokeWidth = 12f; isAntiAlias = true }; drawCircle(450f, 300f, 130f, p); drawLine(450f, 0f, 450f, 600f, p) }
        val o = Files.createTempFile("f", ".png").toFile(); o.outputStream().use { x.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val j = achicar(app, android.net.Uri.fromFile(o))!!; assertTrue("${j.size}", j.size in 500..100_000); assertEquals(384, abrirFoto(j)!!.width); assertEquals(384, abrirFoto(j)!!.height); assertNull(achicar(app, android.net.Uri.fromFile(Files.createTempFile("n", ".txt").toFile().also { it.writeText("hola") })))
        val a = app.amigos!!; val d = Amigos::class.java.getDeclaredField("fotos").also { it.isAccessible = true }.get(a) as java.io.File; d.mkdirs(); java.io.File(d, "KM7RXW4P_AAAAAAAA.jpg").writeBytes(j); assertNotNull(a.foto(a.circulo.value.pollas[0]))
        ver("p13_lista_con_foto", m) { m.fallaPolla = null }; m.ir(Ruta.Polla("KM7RXW4P")); asentar(); regla.onRoot().captureRoboImage("build/pantallas/p14_podio.png")
        regla.onNodeWithContentDescription("Puesto 1, tú", substring = true).assertExists(); regla.onNodeWithContentDescription("Cambiar foto, nombre o competiciones").performClick(); asentar(); regla.onNodeWithText("Cambiar foto").assertExists(); regla.onRoot().captureRoboImage("build/pantallas/p15_editar.png")
        regla.onNodeWithText("Quitar foto").performClick(); asentar(); regla.onNodeWithText("Agregar foto").assertExists()
        m.volver(); m.volver(); m.ir(Ruta.Polla("ABCD2345")); asentar(); regla.onNodeWithContentDescription("Cambiar foto, nombre o competiciones").assertDoesNotExist()
    }
    @Test fun tablaNoche() { val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); ver("p5b_tabla", m, 2) }
    @Test fun partidos() {
        val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); val e = m.repo.estado.value!!; val x = e.partidos.filter { !it.jugado && it.div == "E0" && cierre(it) > Instant.now() }.minBy { cierre(it) }
        m.repo.gustos.guardar(Pronostico(e.clave(x), x.div, x.local, x.visita, x.dia, 2, 1, 1, 1)); ver("p6_partidos", m) { regla.onNodeWithText("Partidos").performClick() }
        assertTrue(regla.estaEnLaLista("Terminados"))
    }
    @Test fun terminados() { val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); ver("p6b_terminados", m) {
        regla.onNodeWithText("Partidos").performClick(); asentar(); assertTrue(regla.estaEnLaLista("Terminados")); asentar()
        regla.onAllNodesWithText("Final", substring = true).onFirst().performClick(); asentar(); assertTrue(regla.estaEnLaLista("Ver el partido")); regla.onNodeWithText("Ver el partido").assertExists() } }
    @Test fun grupo() { val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); ver("p7_grupo", m) { regla.onNodeWithText("Grupo").performClick() }; regla.onNodeWithContentDescription("Sacar a Beto").performClick(); regla.onNodeWithText("¿Sacar a Beto?").assertExists() }
    @Test fun armar() {
        val m = modelo(); m.ir(Ruta.ArmarPolla(null)); ver("p8_armar", m) { regla.onNodeWithText("Falta el nombre").assertIsNotEnabled(); regla.onNodeWithContentDescription("Nombre del grupo").performTextInput("Los del barrio"); regla.onNodeWithText("Elige al menos una competición").assertIsNotEnabled(); regla.onNodeWithText("Premier League").performClick() }
        regla.onNodeWithText("Crear con 1 competición").assertIsEnabled()
    }
    @Test fun codigo() { val m = modelo(); m.ir(Ruta.EntrarPolla); ver("p9_codigo", m) { regla.onNodeWithContentDescription("Código").performTextInput("Te invito a «x»\nCódigo: ZZZZ-2345"); regla.onNodeWithText("ZZZZ-2345").assertExists(); regla.onNodeWithText("Buscar grupo").performClick(); Thread.sleep(600) }; regla.onNodeWithText("No hay ningún grupo con ese código.", substring = true).assertExists() }
    @Test fun cuenta() { val m = modelo(); m.ir(Ruta.Cuenta); ver("p10_cuenta", m) }
    @Test fun enElPartido() { val m = modelo(); val e = m.repo.estado.value!!; val x = e.partidos.last { it.jugado && it.div == "E0" && it.inicio != null }; m.ir(Ruta.Partido(x.cruce(e))); ver("p11_partido", m) { if (regla.onAllNodesWithText("Pronóstico").fetchSemanticsNodes().isNotEmpty()) regla.onAllNodesWithText("Pronóstico").onFirst().performClick() }; regla.onNodeWithText("Los del barrio").assertExists() }
    /** Pantalla angosta con letra grande, que es donde se rompen las filas. */
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun chica() { val m = modelo(); m.ir(Ruta.Polla("KM7RXW4P")); ver("p12_chica", m) }
    @Test fun sinProyectoNoSeVe() { val m = modelo(); app.amigos = null; m.vistaTu = 0; regla.setContent { Tema(1) { Aplicacion(Modelo(app).also { it.pestana = 3 }) } }; asentar(); regla.onAllNodesWithText("Amigos").assertCountEquals(0) }
}
