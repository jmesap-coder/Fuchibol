package com.fuchibol.app.datos

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Una versión de la app publicada en GitHub. [codigo] es el versionCode, que siempre sube; [archivo] es la ruta del APK dentro de las publicaciones. */
data class Version(val codigo: Int, val nombre: String, val minSdk: Int, val archivo: String, val sha256: String, val tamano: Long, val novedades: List<String>) {
    companion object {
        private val RUTA = Regex("""v[\w.-]+/[\w.-]+\.apk""")
        fun leer(t: String): Version = Json.parseToJsonElement(t).jsonObject.let { o ->
            fun s(k: String) = o.getValue(k).jsonPrimitive.content
            Version(s("codigo").toInt(), s("nombre"), s("minSdk").toInt(), s("archivo").also { require(RUTA.matches(it)) { "archivo" } }, s("sha256"), s("tamano").toLong(), o["novedades"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content })
        }
    }
}

/** En qué va la descarga de la versión nueva. */
sealed interface Descarga {
    data object Nada : Descarga
    data class Bajando(val porciento: Int) : Descarga
    /** El APK está completo en el teléfono: solo falta que Android lo instale. */
    data class Lista(val apk: File) : Descarga
    data class Fallo(val texto: String) : Descarga
}

enum class Consulta { NADA, BUSCANDO, AL_DIA, SIN_RESPUESTA }

/**
 * Avisa cuando hay una versión más nueva de la app y la descarga. Instalarla la hace Android, que pide confirmar y solo acepta un APK firmado
 * con la misma clave que el instalado. Por eso aquí basta con comprobar que el archivo llegó completo.
 *
 * [instalada] es el versionCode de esta app y [sdk] la versión de Android del teléfono.
 */
class Versiones(private val carpeta: File, private val instalada: Int, private val sdk: Int, private val base: String = BASE, private val api: String = API) {
    private val guardada = File(carpeta, "version.json")
    private val turno = Mutex()
    /** La versión que se puede instalar, o nulo si esta es la última. */
    val nueva = MutableStateFlow<Version?>(null)
    val descarga = MutableStateFlow<Descarga>(Descarga.Nada)
    val consulta = MutableStateFlow(Consulta.NADA)

    private fun apk(v: Version) = File(carpeta, "Fuchibol-${v.codigo}.apk")
    private fun sirve(v: Version) = v.codigo > instalada && v.minSdk <= sdk

    /** Recupera lo que ya se sabía, sin internet. Android puede cerrar la app al dar el permiso de instalar: al volver, lo bajado sigue listo. */
    suspend fun abrir() = withContext(Dispatchers.IO) { turno.withLock {
        val v = runCatching { Version.leer(guardada.readText()) }.getOrNull()?.takeIf(::sirve)
        if (v == null) carpeta.deleteRecursively() else mostrar(v)
    } }

    private fun mostrar(v: Version) {
        if (v == nueva.value) return
        nueva.value = v
        carpeta.listFiles().orEmpty().forEach { if (it != guardada && it != apk(v)) it.delete() }
        descarga.value = if (completo(apk(v), v)) Descarga.Lista(apk(v)) else Descarga.Nada
    }

    /** Pregunta por la última versión publicada. Devuelve si hubo respuesta. */
    suspend fun buscar(): Boolean = withContext(Dispatchers.IO) {
        if (!turno.tryLock()) return@withContext false
        try {
            consulta.value = Consulta.BUSCANDO
            val t = texto("$base/latest/download/version.json") ?: buscarPorLista()
            val v = Version.leer(t).takeIf(::sirve)
            if (v != null) { carpeta.mkdirs(); guardada.writeText(t); mostrar(v); consulta.value = Consulta.NADA }
            else { nueva.value = null; descarga.value = Descarga.Nada; carpeta.deleteRecursively(); consulta.value = Consulta.AL_DIA }
            true
        } catch (e: CancellationException) { consulta.value = Consulta.NADA; throw e
        } catch (_: Exception) { consulta.value = Consulta.SIN_RESPUESTA; false
        } finally { turno.unlock() }
    }

    /**
     * Los archivos se suben a mano y el computador puede renombrarlos ("version.1.json"). Si el de siempre no está, se busca en la lista de la publicación.
     * No se empieza por ahí porque GitHub limita esas consultas por conexión, y muchos teléfonos comparten la misma.
     */
    private fun buscarPorLista(): String {
        val r = Json.parseToJsonElement(texto(api) ?: throw IOException("sin publicaciones")).jsonObject; val tag = r.getValue("tag_name").jsonPrimitive.content
        val nombres = r.getValue("assets").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
        val datos = nombres.first { it.startsWith("version") && it.endsWith(".json") }; val apk = nombres.first { it.endsWith(".apk") }
        val o = Json.parseToJsonElement(texto("$base/download/$tag/$datos") ?: throw IOException("404")).jsonObject
        return JsonObject(o + ("archivo" to JsonPrimitive("$tag/$apk"))).toString()
    }

    /** Baja el APK de la versión nueva. Devuelve el archivo si quedó listo para instalar. */
    suspend fun bajar(): File? = withContext(Dispatchers.IO) {
        if (nueva.value == null || descarga.value is Descarga.Bajando) return@withContext null
        descarga.value = Descarga.Bajando(0)
        try { turno.lock() } catch (e: CancellationException) { descarga.value = Descarga.Nada; throw e }
        // mientras se esperaba el turno pudo aparecer otra más nueva, o retirarse esta
        val v = nueva.value ?: run { descarga.value = Descarga.Nada; turno.unlock(); return@withContext null }
        val listo = apk(v); val parte = File(carpeta, "${listo.name}.parte")
        try {
            if (completo(listo, v)) { descarga.value = Descarga.Lista(listo); return@withContext listo }
            descarga.value = Descarga.Bajando(0); carpeta.mkdirs()
            if (carpeta.usableSpace < v.tamano * 2) { descarga.value = Descarga.Fallo("No hay espacio suficiente en el teléfono."); return@withContext null }
            pedir("$base/download/${v.archivo}") { c ->
                exigir(c)
                c.inputStream.use { i -> parte.outputStream().use { o ->
                    val b = ByteArray(65536); var total = 0L
                    while (true) { val n = i.read(b); if (n < 0) break; total += n; if (total > v.tamano) throw IOException("tamaño"); o.write(b, 0, n); descarga.value = Descarga.Bajando((total * 100 / v.tamano).toInt()) }
                } }
            }
            if (!completo(parte, v) || !parte.renameTo(listo)) { descarga.value = Descarga.Fallo("El archivo no llegó completo. Inténtalo de nuevo."); return@withContext null }
            descarga.value = Descarga.Lista(listo); listo
        } catch (e: CancellationException) { descarga.value = Descarga.Nada; throw e
        } catch (_: Exception) { descarga.value = Descarga.Fallo("No se pudo descargar. Revisa tu conexión e inténtalo de nuevo."); null
        } finally { parte.delete(); turno.unlock() }
    }

    private fun completo(f: File, v: Version): Boolean = f.length() == v.tamano && runCatching {
        val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        d.digest().joinToString("") { "%02x".format(it) } == v.sha256
    }.getOrDefault(false)

    /** Lo que responde una dirección, o nulo si no existe. */
    private fun texto(url: String): String? = pedir(url) { c -> if (c.responseCode == 404) null else { exigir(c); c.inputStream.use { it.reader().readText() } } }
    private fun exigir(c: HttpURLConnection) { if (c.responseCode != 200) throw IOException("${c.responseCode}") }
    private fun <X> pedir(url: String, f: (HttpURLConnection) -> X): X {
        val c = URL(url).openConnection() as HttpURLConnection
        try { c.setRequestProperty("User-Agent", Fuentes.AGENTE); c.connectTimeout = 12000; c.readTimeout = 30000; return f(c) } finally { c.disconnect() }
    }

    companion object {
        const val BASE = "https://github.com/jmesap-coder/fuchibol/releases"
        const val API = "https://api.github.com/repos/jmesap-coder/fuchibol/releases/latest"
    }
}
