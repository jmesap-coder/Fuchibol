package com.fuchibol.app.datos

import kotlinx.serialization.json.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.util.Base64
import java.util.zip.ZipInputStream
import kotlin.math.abs

/** Un modelo con todo lo que necesita: pesos, estado de los equipos, historial, nombres y resultados recientes. [version] es la fecha y un número: 2026123101. */
class Paquete(val version: Int, val bajado: Boolean, private val lector: (String) -> String) {
    val fecha: Int get() = (version / 100).let { LocalDate.of(it / 10000, it / 100 % 100, it % 100) }.toEpochDay().toInt()
    fun leer(n: String) = lector(n)
}

/**
 * Permite estrenar un modelo sin instalar la app otra vez. El publicado está en el repositorio, firmado con una clave que no vive ahí:
 * la app solo acepta uno con esa firma, más nuevo que el suyo y del mismo esquema, y antes de usarlo repite en el teléfono pronósticos
 * de ejemplo calculados en Python. Si algo no cuadra, sigue con el que tenía.
 *
 * El esquema sube cuando el código de motor/ o datos/ deja de entender los archivos anteriores (por ejemplo, si el modelo usa un dato nuevo). Ahí sí hace falta otro APK.
 */
class Paquetes(private val carpeta: File, private val base: String = BASE, private val clave: String = CLAVE, private val propio: (String) -> String) {
    private val deApp by lazy { Paquete(Json.parseToJsonElement(propio("paquete.json")).jsonObject.getValue("version").jsonPrimitive.int, false, propio) }

    private fun de(version: Int): Paquete { val d = File(carpeta, "$version"); return Paquete(version, true) { n -> File(d, n).let { f -> if (n == PREVIOS && !f.exists()) propio(n) else f.readText() } } }
    private fun bajados() = carpeta.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { it.name.toIntOrNull() }

    /** El más nuevo entre el de la app y el descargado. Una app recién actualizada puede traer uno mejor que el que se había bajado. */
    fun vigente(): Paquete = bajados().maxOrNull()?.takeIf { it > deApp.version && it !in malos() }?.let(::de) ?: deApp

    private val lista get() = File(carpeta, "malos.txt")
    private fun malos() = runCatching { lista.readLines().mapNotNull { it.toIntOrNull() } }.getOrDefault(emptyList()).toSet()
    private fun descartar(v: Int) { carpeta.mkdirs(); lista.writeText((malos() + v).joinToString("\n")); File(carpeta, "$v").deleteRecursively() }

    /** Hace algo con el modelo vigente. Si uno descargado falla, o si la app se cerró de golpe la vez anterior mientras lo cargaba, se descarta y se usa el de la app. */
    @Synchronized fun <R> usar(f: (Paquete) -> R): R {
        val p = vigente(); if (!p.bajado) return f(p)
        val prueba = File(carpeta, "cargando.txt")
        if (prueba.exists() && prueba.readText() == "${p.version}") { prueba.delete(); descartar(p.version); return usar(f) }
        val buena = File(carpeta, "${p.version}/cargo.txt")
        return try { if (!buena.exists()) prueba.writeText("${p.version}"); f(p).also { buena.writeText("") } } catch (e: Exception) { descartar(p.version); usar(f) } finally { prueba.delete() }
    }

    /** Baja el modelo publicado si es más nuevo y pasa todas las revisiones. Devuelve si hay uno para estrenar. */
    fun buscar(): Boolean {
        val actual = vigente(); val sobre = Json.parseToJsonElement(pedir("$base/manifiesto.json", 100_000).decodeToString()).jsonObject
        val contenido = sobre.getValue("contenido").jsonPrimitive.content
        require(autentico(contenido.toByteArray(), sobre.getValue("firma").jsonPrimitive.content)) { "firma" }
        val m = Json.parseToJsonElement(contenido).jsonObject.getValue("paquetes").jsonArray.map { it.jsonObject }
            .filter { it.getValue("esquema").jsonPrimitive.int == ESQUEMA }.maxByOrNull { it.getValue("version").jsonPrimitive.int } ?: return false
        val version = m.getValue("version").jsonPrimitive.int
        if (version <= actual.version || version in malos()) return false
        val zip = pedir("$base/${m.getValue("archivo").jsonPrimitive.content}", MAXIMO)
        require(MessageDigest.getInstance("SHA-256").digest(zip).joinToString("") { "%02x".format(it) } == m.getValue("sha256").jsonPrimitive.content) { "contenido" }
        val nuevo = File(carpeta, "nuevo").apply { deleteRecursively(); mkdirs() }
        try {
            abrir(zip, nuevo)
            val bien = runCatching { examinar { File(nuevo, it).readText() } }.getOrDefault(false)
            if (!bien) { descartar(version); return false }
            // mientras tanto alguien puede estar leyendo el anterior: se borran los que ya no se usaban
            for (v in bajados()) if (v != actual.version) File(carpeta, "$v").deleteRecursively()
            return nuevo.renameTo(File(carpeta, "$version"))
        } finally { nuevo.deleteRecursively() }
    }

    private fun autentico(datos: ByteArray, firma: String): Boolean = runCatching {
        Signature.getInstance("SHA256withECDSA").run { initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(clave)))); update(datos); verify(Base64.getDecoder().decode(firma)) }
    }.getOrDefault(false)

    private fun abrir(zip: ByteArray, destino: File) {
        var total = 0L; val raiz = destino.canonicalPath + File.separator
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break; if (e.isDirectory) continue
                val f = File(destino, e.name); require(f.canonicalPath.startsWith(raiz)) { "ruta" }
                f.parentFile!!.mkdirs(); f.outputStream().use { o -> val b = ByteArray(16384); while (true) { val n = z.read(b); if (n < 0) break; total += n; require(total < 4L * MAXIMO) { "tamaño" }; o.write(b, 0, n) } }
            }
        }
    }

    private fun pedir(url: String, tope: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("User-Agent", Fuentes.AGENTE); c.connectTimeout = 12000; c.readTimeout = 30000
            if (c.responseCode != 200) throw IOException("${c.responseCode}")
            val o = ByteArrayOutputStream(); val b = ByteArray(16384)
            c.inputStream.use { i -> while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > tope) throw IOException("tamaño") } }
            return o.toByteArray()
        } finally { c.disconnect() }
    }

    companion object {
        const val ESQUEMA = 2
        /** Los modelos publicados antes de la 3.9 no lo traen: en ese caso sirve el de la app. */
        private const val PREVIOS = "previos.tsv"
        const val BASE = "https://raw.githubusercontent.com/jmesap-coder/fuchibol/main/modelo_app"
        const val CLAVE = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAWs5KVxt0f1rrTPJ9oLfzQ9SVohhLdqTL3iUjkpMQfY+cAsSc//DJk3FuiN19SAS0pH0MrnPTXuLvivTsR4Tew=="
        private const val MAXIMO = 12_000_000

        /** Construye todo con un modelo y compara sus pronósticos con los de Python que trae en prueba.json. */
        fun examinar(leer: (String) -> String): Boolean {
            val casos = Json.parseToJsonElement(leer("prueba.json")).jsonObject; val e = Estado.construir(leer, Bajados())
            fun JsonArray.d(i: Int) = get(i).jsonPrimitive.double
            fun JsonArray.s(i: Int) = get(i).jsonPrimitive.content
            fun JsonArray.n(i: Int) = get(i).jsonPrimitive.int
            val clubes = casos.getValue("clubes").jsonArray.map { it.jsonArray }; val selecciones = casos.getValue("selecciones").jsonArray.map { it.jsonArray }; val dia = casos.getValue("dia").jsonPrimitive.int
            return clubes.size >= 20 && selecciones.size >= 20 &&
                clubes.all { c -> val r = e.motor.predecir(c.n(3), c.s(0), c.s(1), c.s(2)); listOf(*r.p.toTypedArray(), r.golesLocal, r.golesVisita).withIndex().all { (i, v) -> abs(v - c.d(4 + i)) < 1e-6 } } &&
                selecciones.all { c -> val r = e.selecciones.predecir(c.s(0), c.s(1), c.n(2), c.s(3), dia); listOf(*r.p.toTypedArray(), r.golesLocal, r.golesVisita).withIndex().all { (i, v) -> abs(v - c.d(4 + i)) < 1e-6 } }
        }
    }
}
