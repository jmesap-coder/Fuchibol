package com.fuchibol.app

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** El aviso de versión nueva, con un GitHub de mentira. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class VersionesTest {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()
    private val app: App get() = ApplicationProvider.getApplicationContext()
    private val apk = ByteArray(300_000) { (it * 7).toByte() }
    private var version: String? = null
    private var cuerpo = apk
    /** Los nombres con que quedaron los archivos, si la publicación existe. */
    private var lista: List<String>? = null
    private val rutas = java.util.Collections.synchronizedList(ArrayList<String>())
    private val github: ServidorFalso = ServidorFalso { r -> rutas += r; when (r) {
        "/latest/download/version.json" -> version?.let { ServidorFalso.Respuesta(200, it.toByteArray()) } ?: ServidorFalso.Respuesta(404)
        "/api" -> lista?.let { l -> ServidorFalso.Respuesta(200, """{"tag_name":"v9.9","assets":[${l.joinToString { "{\"name\":\"$it\"}" }}]}""".toByteArray()) } ?: ServidorFalso.Respuesta(404)
        "/download/v9.9/version.1.json" -> ServidorFalso.Respuesta(200, json().toByteArray())
        "/download/v9.9/Fuchibol.1.apk" -> ServidorFalso.Respuesta(200, cuerpo)
        // GitHub manda a otra dirección para entregar el archivo
        "/download/v9.9/Fuchibol.apk" -> ServidorFalso.Respuesta(302, cabeceras = mapOf("Location" to "/cdn/x"))
        "/cdn/x" -> ServidorFalso.Respuesta(200, cuerpo)
        else -> ServidorFalso.Respuesta(500)
    } }
    private val dir: File = Files.createTempDirectory("version").toFile()
    @After fun cerrar() { github.cerrar(); dir.deleteRecursively() }

    private fun json(codigo: Int = 99, minSdk: Int = 26, archivo: String = "v9.9/Fuchibol.apk") = """{"codigo":$codigo,"nombre":"9.9","minSdk":$minSdk,"archivo":"$archivo","sha256":"${MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }}","tamano":${apk.size},"novedades":["Alineaciones más rápidas.","Arreglos en la polla."]}"""
    private fun v(instalada: Int = 7, sdk: Int = 35, base: String = github.base) = Versiones(dir, instalada, sdk, base, "$base/api")

    /** Lo que pasó con la 3.7: el computador renombró los archivos al bajarlos y así se subieron. */
    @Test fun encuentraLosArchivosRenombrados() = runBlocking {
        val x = v(); lista = listOf("Fuchibol.1.apk", "version.1.json"); assertTrue(x.buscar()); assertEquals("v9.9/Fuchibol.1.apk", x.nueva.value!!.archivo); assertArrayEquals(apk, x.bajar()!!.readBytes())
        // si después falta el archivo, no dice que es la última ni pierde lo descargado
        lista = listOf("Fuchibol.apk"); assertFalse(x.buscar()); assertEquals(Consulta.SIN_RESPUESTA, x.consulta.value); assertTrue(x.descarga.value is Descarga.Lista)
    }

    @Test fun sinPublicacionesOConLaMismaNoAvisa() = runBlocking {
        val x = v(); assertFalse(x.buscar()); assertNull(x.nueva.value); assertEquals("sin respuesta no se dice que es la última", Consulta.SIN_RESPUESTA, x.consulta.value)
        version = json(codigo = 7); assertTrue(x.buscar()); assertNull(x.nueva.value); assertEquals(Consulta.AL_DIA, x.consulta.value)
        version = json(minSdk = 36); assertTrue(x.buscar()); assertNull("no se ofrece algo que el teléfono no puede instalar", x.nueva.value)
        version = json(archivo = "../../otro/x.apk"); assertFalse(x.buscar()); assertNull(x.nueva.value)
        version = "<html>"; assertFalse(x.buscar()); assertEquals(Consulta.SIN_RESPUESTA, x.consulta.value)
        assertFalse(v(base = "http://127.0.0.1:1").buscar())
    }

    @Test fun descargaCompruebaYLoRecuerda() = runBlocking {
        version = json(); val x = v(); assertTrue(x.buscar()); assertEquals("9.9", x.nueva.value!!.nombre); assertEquals(Descarga.Nada, x.descarga.value)
        for (malo in listOf(apk.copyOf(1000), apk.copyOf().also { it[5] = 1 }, apk + 1)) { cuerpo = malo; assertNull(x.bajar()); assertTrue(x.descarga.value is Descarga.Fallo); assertEquals(listOf("version.json"), dir.list()!!.toList()) }
        cuerpo = apk; val f = x.bajar()!!; assertArrayEquals(apk, f.readBytes()); assertEquals(Descarga.Lista(f), x.descarga.value)
        // Android cierra la app al dar el permiso: al volver sigue lista, sin internet y sin bajarla otra vez
        val y = v(base = "http://127.0.0.1:1"); y.abrir(); assertEquals(Descarga.Lista(f), y.descarga.value); val n = rutas.size; assertEquals(f, y.bajar()); assertEquals(n, rutas.size)
        // ya instalada, se borra
        val z = v(instalada = 99); z.abrir(); assertNull(z.nueva.value); assertFalse(dir.exists())
    }

    private fun modelo(): Modelo {
        app.baseVersiones = github.base; app.apiVersiones = github.base + "/api"
        val m = Modelo(app); val fin = System.currentTimeMillis() + 20000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        m.repo.gustos.alternar("COL|Millonarios"); runBlocking { app.versiones.buscar() }; return m
    }
    private fun asentar() { repeat(4) { regla.waitForIdle(); Thread.sleep(150) }; regla.waitForIdle() }
    private fun foto(n: String) = regla.onRoot().captureRoboImage("build/pantallas/$n.png")

    @Test fun tarjetaDescargaEInstala() {
        version = json(); val m = modelo(); regla.setContent { Tema(1) { Aplicacion(m) } }; asentar()
        regla.onNodeWithText("Hay una versión nueva").assertIsDisplayed(); foto("v1_aviso")
        regla.onNodeWithText("Actualizar").performClick(); asentar()
        val i = shadowOf(regla.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, i.action); assertEquals("application/vnd.android.package-archive", i.type); assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertArrayEquals(apk, app.contentResolver.openInputStream(i.data!!)!!.use { it.readBytes() })
        regla.onNodeWithText("Instalar").assertIsDisplayed(); foto("v2_lista")
    }

    @Test fun ahoraNoLaEscondeYQuedaEnAjustes() {
        version = json(); val m = modelo(); regla.setContent { Tema(2) { Aplicacion(m) } }; asentar(); foto("v3_noche")
        regla.onNodeWithText("Ahora no").performClick(); asentar(); regla.onNodeWithText("Hay una versión nueva").assertDoesNotExist()
        m.ir(Ruta.Ajustes); asentar(); regla.onNodeWithText("Actualizar").performScrollTo().assertIsDisplayed(); foto("v4_ajustes")
    }

    @Test fun enAjustesDiceSiEstaAlDia() {
        version = json(codigo = 1); val m = modelo(); m.ir(Ruta.Ajustes); regla.setContent { Tema(1) { Aplicacion(m) } }; asentar()
        regla.onNodeWithText("Buscar versión nueva").performScrollTo().performClick(); asentar(); regla.onNodeWithText("Es la última que hay.").assertExists()
    }

    private val avisos get() = shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
    private fun aviso() = avisos.getNotification(AvisoVersion.ETIQUETA, AvisoVersion.ID)
    private fun permitir() = shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

    /** Con la app cerrada llega una sola notificación por versión, y al tocarla la tarjeta queda a la vista. */
    @Test fun notificaUnaVezYAbreLaTarjeta() {
        app.baseVersiones = github.base; app.apiVersiones = github.base + "/api"; val g = app.repo.gustos
        version = json(codigo = 1); permitir(); assertTrue(runBlocking { AvisoVersion.revisar(app) }); assertNull("ya es la última", aviso())
        version = json(); assertTrue(runBlocking { AvisoVersion.revisar(app) }); val n = aviso(); assertNotNull(n); assertEquals("Salió Fuchibol 9.9", n.extras.getString("android.title")); assertEquals(AvisoVersion.CANAL, n.channelId); assertTrue(n.extras.getCharSequence("android.bigText").toString().contains("Arreglos en la polla."))
        assertTrue(shadowOf(n.contentIntent).savedIntent.getBooleanExtra(MainActivity.VERSION, false))
        app.getSystemService(android.app.NotificationManager::class.java).cancelAll(); assertTrue(runBlocking { AvisoVersion.revisar(app) }); assertNull("no se repite", aviso())
        version = json(codigo = 100); assertTrue(runBlocking { AvisoVersion.revisar(app) }); assertNotNull("otra más nueva sí", aviso())
        // aunque se le hubiera dicho "Ahora no", tocar el aviso la trae de vuelta
        g.posponerVersion(100); val m = modelo(); regla.setContent { Tema(1) { Aplicacion(m) } }; asentar(); regla.onNodeWithText("Hay una versión nueva").assertDoesNotExist()
        m.abrirVersion(); asentar(); regla.onNodeWithText("Hay una versión nueva").assertIsDisplayed()
    }

    @Test fun noNotificaSinPermisoNiSiYaSeVio() {
        app.baseVersiones = github.base; app.apiVersiones = github.base + "/api"; val g = app.repo.gustos; version = json()
        runBlocking { AvisoVersion.revisar(app) }; assertNull("sin permiso", aviso()); assertEquals("queda pendiente para cuando lo dé", 0, g.versionAvisada)
        permitir(); g.ponerAvisosVersion(false); runBlocking { AvisoVersion.revisar(app) }; assertNull("apagado en Ajustes", aviso()); g.ponerAvisosVersion(true)
        val m = modelo(); regla.setContent { Tema(1) { Aplicacion(m) } }; asentar(); assertEquals(99, g.versionAvisada); runBlocking { AvisoVersion.revisar(app) }; assertNull("ya la vio en la app", aviso())
        m.ir(Ruta.Ajustes); asentar(); regla.onNodeWithText("Avisarme cuando salga otra").performScrollTo().performClick(); asentar(); assertFalse(g.avisosVersion.value); foto("v5_interruptor"); g.ponerAvisos(true); asentar(); regla.onNodeWithText("Lesiones").performScrollTo().assertIsDisplayed(); foto("v6_lesiones")
    }
}
