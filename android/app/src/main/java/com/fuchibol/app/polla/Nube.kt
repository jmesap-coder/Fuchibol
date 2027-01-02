package com.fuchibol.app.polla

import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.*
import java.time.format.DateTimeFormatter

/** Dónde está el proyecto de Firebase. No son secretos: viajan en cualquier app; lo que protege los datos son las reglas. */
class Proyecto(val id: String, val clave: String, val clienteWeb: String,
    val firestore: String = "https://firestore.googleapis.com", val cuentas: String = "https://identitytoolkit.googleapis.com", val fichas: String = "https://securetoken.googleapis.com",
    /** Paquete y huella de la app, por si la clave se limita a ella. */
    val cabeceras: Map<String, String> = emptyMap()) {
    companion object {
        /** Lee el google-services.json que entrega Firebase. Nulo si falta algo: la polla queda escondida. */
        fun leer(t: String, paquete: String, cabeceras: Map<String, String> = emptyMap()): Proyecto? = runCatching {
            val o = Json.parseToJsonElement(t).jsonObject
            val c = o.getValue("client").jsonArray.map { it.jsonObject }.first { it.getValue("client_info").jsonObject.getValue("android_client_info").jsonObject.texto("package_name") == paquete }
            val web = (c.getValue("oauth_client").jsonArray + c["services"]?.jsonObject?.get("appinvite_service")?.jsonObject?.get("other_platform_oauth_client")?.jsonArray.orEmpty())
                .map { it.jsonObject }.first { it["client_type"]?.jsonPrimitive?.int == 3 }.texto("client_id")
            Proyecto(o.getValue("project_info").jsonObject.texto("project_id"), c.getValue("api_key").jsonArray[0].jsonObject.texto("current_key"), web, cabeceras = cabeceras)
        }.getOrNull()
    }
}

internal fun JsonObject.texto(k: String) = getValue(k).jsonPrimitive.content

/** La sesión de Google en este teléfono. [fresca] es la que se guarda; [ficha] dura una hora. */
class Sesion(val uid: String, val fresca: String, val ficha: String = "", val vence: Long = 0)

/** El servidor dijo que no. [motivo] es su código: PERMISSION_DENIED, NOT_FOUND, TOKEN_EXPIRED… */
class Rechazo(val codigo: Int, val motivo: String) : Exception("$codigo $motivo") {
    val sinPermiso get() = codigo == 403
    /** La cuenta ya no existe o se cerró la sesión: hay que entrar otra vez. */
    val sinSesion get() = motivo.startsWith("TOKEN_EXPIRED") || motivo.startsWith("USER_") || motivo.startsWith("INVALID_REFRESH") || motivo.startsWith("INVALID_ID_TOKEN") || motivo.startsWith("CREDENTIAL_TOO_OLD")
}

class Doc(val ruta: String, val datos: Map<String, Any?>) {
    val id get() = ruta.substringAfterLast('/')
    fun texto(k: String) = datos[k] as? String ?: ""
    fun entero(k: String) = (datos[k] as? Long)?.toInt() ?: 0
    fun hora(k: String): Instant = datos[k] as? Instant ?: Instant.EPOCH
    @Suppress("UNCHECKED_CAST") fun lista(k: String) = (datos[k] as? List<Any?>).orEmpty().filterIsInstance<String>()
}

/** Un cambio por guardar. [horas]: campos que pone el servidor con su propio reloj. */
sealed interface Cambio
class Poner(val ruta: String, val datos: Map<String, Any>, val horas: List<String> = emptyList(), val nuevo: Boolean = false, val parcial: Boolean = false) : Cambio
class Borrar(val ruta: String) : Cambio

/** Lo justo de Firebase (cuentas y Firestore) por su interfaz web, sin sumarle a la app varios megas de librerías. */
class Nube(private val p: Proyecto) {
    @Volatile var sesion: Sesion? = null
    /** Cuánto va adelantado el reloj del servidor, en milisegundos. El del teléfono puede estar mal. */
    @Volatile var desfase = 0L; private set
    fun ahora(): Instant = Instant.ofEpochMilli(System.currentTimeMillis() + desfase)
    private val raiz = "projects/${p.id}/databases/(default)/documents"

    private fun pedir(url: String, metodo: String, cuerpo: String?, tipo: String = "application/json", ficha: String? = null): JsonElement {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metodo; c.connectTimeout = 10000; c.readTimeout = 15000; c.instanceFollowRedirects = false
            for ((k, v) in p.cabeceras) c.setRequestProperty(k, v)
            if (ficha != null) c.setRequestProperty("Authorization", "Bearer $ficha")
            if (cuerpo != null) { c.doOutput = true; c.setRequestProperty("Content-Type", tipo); c.outputStream.use { it.write(cuerpo.toByteArray()) } }
            val cod = c.responseCode; c.getHeaderFieldDate("Date", 0).takeIf { it > 0 }?.let { desfase = it + 500 - System.currentTimeMillis() }
            val t = (if (cod in 200..299) c.inputStream else c.errorStream)?.use { it.reader().readText() }.orEmpty()
            if (cod !in 200..299) throw Rechazo(cod, motivo(t))
            return if (t.isBlank()) JsonObject(emptyMap()) else Json.parseToJsonElement(t)
        } finally { c.disconnect() }
    }

    private fun motivo(t: String) = runCatching {
        val j = Json.parseToJsonElement(t).let { if (it is JsonArray) it[0] else it }.jsonObject.getValue("error").jsonObject
        j["status"]?.jsonPrimitive?.content ?: j.texto("message")
    }.getOrDefault("").let { s -> if (s == "INVALID_ARGUMENT" || s.isEmpty()) runCatching { Json.parseToJsonElement(t).jsonObject.getValue("error").jsonObject.texto("message") }.getOrDefault(s) else s }

    // ---- cuentas ----

    /** Cambia la credencial de Google por una sesión de Firebase. */
    fun entrar(credencial: String): Sesion {
        val r = pedir("${p.cuentas}/v1/accounts:signInWithIdp?key=${p.clave}", "POST", buildJsonObject {
            put("postBody", "id_token=${URLEncoder.encode(credencial, "UTF-8")}&providerId=google.com"); put("requestUri", "http://localhost"); put("returnSecureToken", true)
        }.toString()).jsonObject
        return Sesion(r.texto("localId"), r.texto("refreshToken"), r.texto("idToken"), System.currentTimeMillis() + r.texto("expiresIn").toLong() * 1000).also { sesion = it }
    }

    private fun ficha(): String = synchronized(this) {
        val s = sesion ?: throw Rechazo(401, "USER_SIN_SESION")
        if (s.ficha.isNotEmpty() && s.vence - System.currentTimeMillis() > 120_000) return s.ficha
        val r = pedir("${p.fichas}/v1/token?key=${p.clave}", "POST", "grant_type=refresh_token&refresh_token=${URLEncoder.encode(s.fresca, "UTF-8")}", "application/x-www-form-urlencoded").jsonObject
        // si entretanto se cerró la sesión, no se revive
        val n = Sesion(s.uid, r.texto("refresh_token"), r.texto("id_token"), System.currentTimeMillis() + r.texto("expires_in").toLong() * 1000); if (sesion === s) sesion = n
        n.ficha
    }

    /** Borra la cuenta. Google exige haber entrado hace poco: si no, falla con CREDENTIAL_TOO_OLD. */
    fun borrarCuenta() { pedir("${p.cuentas}/v1/accounts:delete?key=${p.clave}", "POST", buildJsonObject { put("idToken", ficha()) }.toString()) }

    // ---- documentos ----

    private fun url(ruta: String) = "${p.firestore}/v1/$raiz" + ruta

    fun leer(ruta: String): Doc? = try { doc(pedir(url("/$ruta"), "GET", null, ficha = ficha()).jsonObject) } catch (e: Rechazo) { if (e.codigo == 404) null else throw e }

    fun listar(ruta: String): List<Doc> {
        val out = ArrayList<Doc>(); var sigue = ""
        do {
            val r = pedir(url("/$ruta?pageSize=300" + if (sigue.isEmpty()) "" else "&pageToken=${URLEncoder.encode(sigue, "UTF-8")}"), "GET", null, ficha = ficha()).jsonObject
            r["documents"]?.jsonArray?.mapTo(out) { doc(it.jsonObject) }; sigue = r["nextPageToken"]?.jsonPrimitive?.content.orEmpty()
        } while (sigue.isNotEmpty())
        return out
    }

    /** Los documentos de una colección con [campo] igual o posterior a [desde], en ese orden. */
    fun desde(padre: String, coleccion: String, campo: String, desde: Instant): List<Doc> {
        val q = buildJsonObject { putJsonObject("structuredQuery") {
            putJsonArray("from") { addJsonObject { put("collectionId", coleccion) } }
            putJsonObject("where") { putJsonObject("fieldFilter") { putJsonObject("field") { put("fieldPath", campo) }; put("op", "GREATER_THAN_OR_EQUAL"); put("value", valor(desde)) } }
            putJsonArray("orderBy") { addJsonObject { putJsonObject("field") { put("fieldPath", campo) } } }
        } }
        return pedir(url("/$padre:runQuery"), "POST", q.toString(), ficha = ficha()).jsonArray.mapNotNull { it.jsonObject["document"]?.jsonObject?.let(::doc) }
    }

    /** Todo o nada. */
    fun guardar(l: List<Cambio>) {
        if (l.isEmpty()) return
        val c = buildJsonObject { putJsonArray("writes") { for (x in l) addJsonObject { when (x) {
            is Borrar -> put("delete", "$raiz/${x.ruta}")
            is Poner -> {
                putJsonObject("update") { put("name", "$raiz/${x.ruta}"); putJsonObject("fields") { for ((k, v) in x.datos) put(k, valor(v)) } }
                if (x.parcial) putJsonObject("updateMask") { putJsonArray("fieldPaths") { x.datos.keys.forEach { add(it) } } }
                if (x.horas.isNotEmpty()) putJsonArray("updateTransforms") { for (h in x.horas) addJsonObject { put("fieldPath", h); put("setToServerValue", "REQUEST_TIME") } }
                if (x.nuevo || x.parcial) putJsonObject("currentDocument") { put("exists", x.parcial) }
            }
        } } } }
        pedir("${p.firestore}/v1/$raiz:commit", "POST", c.toString(), ficha = ficha())
    }

    private fun valor(v: Any?): JsonObject = buildJsonObject { when (v) {
        is String -> put("stringValue", v); is Int -> put("integerValue", v.toString()); is Long -> put("integerValue", v.toString()); is Boolean -> put("booleanValue", v)
        is ByteArray -> put("bytesValue", java.util.Base64.getEncoder().encodeToString(v)); is Instant -> put("timestampValue", DateTimeFormatter.ISO_INSTANT.format(v)); is List<*> -> putJsonObject("arrayValue") { putJsonArray("values") { v.forEach { add(valor(it)) } } }
        else -> put("nullValue", JsonNull)
    } }

    private fun doc(o: JsonObject) = Doc(o.texto("name").substringAfter("/documents/"), o["fields"]?.jsonObject.orEmpty().mapValues { de(it.value.jsonObject) })
    private fun de(o: JsonObject): Any? = o.entries.first().let { (k, v) -> when (k) {
        "stringValue" -> v.jsonPrimitive.content; "integerValue" -> v.jsonPrimitive.content.toLong(); "booleanValue" -> v.jsonPrimitive.boolean; "timestampValue" -> Instant.parse(v.jsonPrimitive.content)
        "bytesValue" -> java.util.Base64.getDecoder().decode(v.jsonPrimitive.content); "arrayValue" -> v.jsonObject["values"]?.jsonArray.orEmpty().map { de(it.jsonObject) }; else -> null
    } }
}
