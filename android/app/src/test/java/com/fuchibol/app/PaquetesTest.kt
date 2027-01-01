package com.fuchibol.app

import com.fuchibol.app.datos.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.*
import java.nio.file.Files
import java.security.*
import java.util.Base64
import java.util.zip.*

/** Estrenar un modelo sin otro APK: solo entra uno firmado, más nuevo, del mismo esquema y que da los pronósticos esperados. */
class PaquetesTest {
    private val publicado = File("../../modelo_app"); private val dir = Files.createTempDirectory("paquetes").toFile(); private val web = HashMap<String, ByteArray>()
    private val servidor = ServidorFalso { web[it.drop(1)]?.let { b -> ServidorFalso.Respuesta(200, b) } ?: ServidorFalso.Respuesta(404) }
    private val llaves = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val base = servidor.base
    @After fun cerrar() { servidor.cerrar(); dir.deleteRecursively() }

    private fun vieja(n: String) = if (n == "paquete.json") """{"esquema":${Paquetes.ESQUEMA},"version":2026010101}""" else leerDato(n)
    private fun nuevos(clave: String = Base64.getEncoder().encodeToString(llaves.public.encoded)) = Paquetes(dir, base, clave, ::vieja)
    private val zipBueno by lazy { File(publicado, "datos-${Paquetes.ESQUEMA}.zip").readBytes() }

    private fun publicar(version: Int, zip: ByteArray = zipBueno, esquema: Int = Paquetes.ESQUEMA, sha: String? = null, firmante: PrivateKey = llaves.private) {
        val h = sha ?: MessageDigest.getInstance("SHA-256").digest(zip).joinToString("") { "%02x".format(it) }; web["d.zip"] = zip
        val c = """{"paquetes":[{"esquema":$esquema,"version":$version,"archivo":"d.zip","sha256":"$h"}]}"""
        val f = Signature.getInstance("SHA256withECDSA").run { initSign(firmante); update(c.toByteArray()); Base64.getEncoder().encodeToString(sign()) }
        web["manifiesto.json"] = buildJsonObject { put("contenido", c); put("firma", f) }.toString().toByteArray()
    }
    private fun cambiar(archivo: String, f: (String) -> String): ByteArray = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z ->
        ZipInputStream(ByteArrayInputStream(zipBueno)).use { i -> while (true) { val e = i.nextEntry ?: break; z.putNextEntry(ZipEntry(e.name)); val b = i.readBytes(); z.write(if (e.name == archivo) f(b.decodeToString()).toByteArray() else b) } }
    } }.toByteArray()

    /** El que está en modelo_app/, con la clave de verdad: si esto falla, los teléfonos lo rechazarían. */
    @Test fun elPublicadoSirve() {
        for (f in publicado.listFiles()!!) web[f.name] = f.readBytes()
        val p = nuevos(Paquetes.CLAVE); assertFalse(p.vigente().bajado); assertTrue(p.buscar()); val v = p.vigente(); assertTrue(v.bajado)
        assertEquals(Json.parseToJsonElement(leerDato("paquete.json")).jsonObject.getValue("version").jsonPrimitive.int, v.version)
        // lo publicado es lo mismo que trae la app, completo
        for (f in File("src/main/assets/datos").walk().filter { it.isFile }) f.relativeTo(File("src/main/assets/datos")).path.let { assertEquals(it, leerDato(it), v.leer(it)) }
        assertFalse("no lo vuelve a bajar", p.buscar()); assertEquals(v.version, p.usar { it.version })
        // un APK posterior con un modelo igual o más nuevo manda sobre el descargado
        assertFalse(Paquetes(dir, base, Paquetes.CLAVE, ::leerDato).vigente().bajado)
    }

    /** Lo mismo desde GitHub. FUCHIBOL_MODELO es la dirección de la carpeta: la de main o la de una rama. */
    @Test fun seBajaDeGitHub() {
        val url = System.getenv("FUCHIBOL_MODELO"); org.junit.Assume.assumeTrue(url != null)
        val p = Paquetes(dir, url!!, Paquetes.CLAVE, ::vieja); assertTrue(p.buscar()); assertTrue(p.vigente().bajado); println("MODELO bajado ${p.vigente().version}")
    }

    @Test fun rechazaLoQueNoCuadra() {
        fun noEntra(motivo: String) { val p = nuevos(); assertFalse(motivo, runCatching { p.buscar() }.getOrDefault(false)); assertFalse(motivo, p.vigente().bajado) }
        publicar(2027020101, firmante = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().private); noEntra("firma ajena")
        publicar(2027020101); web["manifiesto.json"] = web.getValue("manifiesto.json").decodeToString().replace("2027020101", "2027020102").toByteArray(); noEntra("manifiesto alterado")
        publicar(2027020101, sha = "00"); noEntra("archivo alterado"); publicar(2025010101); noEntra("más viejo"); publicar(2027020101, esquema = Paquetes.ESQUEMA + 1); noEntra("de otro esquema")
        val fuera = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("../../fuera.txt")); z.write(1) } }.toByteArray(); publicar(2027020101, fuera); noEntra("ruta"); assertFalse(File(dir.parentFile, "fuera.txt").exists())
        assertTrue(File(dir, "nuevo").let { !it.exists() })
        // firmado, pero con pronósticos distintos a los de Python: no entra y no se vuelve a bajar
        publicar(2027020102, cambiar("clubes.json") { it.replaceFirst(Regex("\"rho\":[-0-9.]+"), "\"rho\":0.0").replaceFirst(Regex("\"b\":\\[[-0-9.e]+"), "\"b\":[0.9") }); noEntra("no da lo mismo"); web.remove("d.zip"); assertFalse(nuevos().buscar())
    }

    @Test fun vuelveAlDeLaAppSiFalla() {
        fun poner(v: Int) { File(dir, "$v").mkdirs(); File(dir, "$v/clubes.json").writeText("x") }
        poner(2027020101); val p = nuevos(); assertTrue(p.vigente().bajado)
        assertEquals(2026010101, p.usar { if (it.bajado) error("roto") else it.version }); assertFalse(p.vigente().bajado); assertFalse(File(dir, "2027020101").exists())
        // la app se cerró de golpe mientras lo cargaba por primera vez
        poner(2027020201); File(dir, "cargando.txt").writeText("2027020201"); assertEquals(2026010101, nuevos().usar { it.version })
        poner(2027020301); val q = nuevos(); assertEquals(2027020301, q.usar { it.version }); assertEquals(2027020301, q.usar { it.version }); assertFalse(File(dir, "cargando.txt").exists())
    }
}
