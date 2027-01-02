package com.fuchibol.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fuchibol.app.datos.Equipo
import com.fuchibol.app.datos.Estado
import com.fuchibol.app.datos.Fuentes
import com.fuchibol.app.vivo.Vivos
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

/**
 * Escudos de los clubes, de la misma fuente de los marcadores en vivo. Cada uno se baja una vez, cuando se ve por primera vez,
 * y queda guardado en el teléfono. Mientras llega, o si no hay, se ve la insignia con las iniciales.
 */
object Escudos {
    private const val LADO = 160
    /** Las pruebas no salen a internet salvo que lo pidan. */
    var activo = Build.FINGERPRINT != "robolectric"
    var origen = "https://a.espncdn.com/i/teamlogos/soccer"
    private val memoria = LruCache<String, ImageBitmap>(260)
    private val pedidos = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val sinEscudo = ConcurrentHashMap<String, Long>()
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cupo = Semaphore(6)
    @Volatile private var ids: Pair<Any, Map<String, String>>? = null

    /** El id en la fuente: en los clubes que solo juegan copas va en la misma clave. */
    fun id(c: Context, clave: String): String? {
        if (clave[0] == 'x') clave.substring(1).substringBefore('|').takeIf { n -> n.isNotEmpty() && n.all { it.isDigit() } }?.let { return it }
        val eq = runCatching { Vivos.equivalencias(c).equipos }.getOrNull() ?: return null
        val m = ids?.takeIf { it.first === eq }?.second ?: HashMap<String, String>().also { m -> for ((i, k) in eq) m.putIfAbsent(k, i); ids = eq to m }
        return m[clave]
    }

    fun listo(id: String, noche: Boolean): ImageBitmap? = memoria.get(nombre(id, noche))
    private fun nombre(id: String, noche: Boolean) = if (noche) "$id-n" else id

    suspend fun traer(c: Context, id: String, noche: Boolean): ImageBitmap? {
        val n = nombre(id, noche); memoria.get(n)?.let { return it }
        sinEscudo[n]?.let { if (System.currentTimeMillis() - it < 10 * 60_000L) return null }
        val carpeta = File(c.applicationContext.filesDir, "escudos")
        return pedidos.getOrPut(n) {
            ambito.async {
                try { (leer(File(carpeta, "$n.webp")) ?: cupo.withPermit { bajar(carpeta, n, id, noche) })?.also { memoria.put(n, it) } ?: null.also { sinEscudo[n] = System.currentTimeMillis() } } finally { pedidos.remove(n) }
            }
        }.await()
    }

    /** El que ya está en el teléfono, sin salir a buscarlo. Para dibujar fuera de la app. */
    fun guardado(c: Context, id: String, noche: Boolean): ImageBitmap? = listo(id, noche) ?: leer(File(File(c.applicationContext.filesDir, "escudos"), "${nombre(id, noche)}.webp"))?.also { memoria.put(nombre(id, noche), it) }

    private fun leer(f: File): ImageBitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null

    private fun bajar(carpeta: File, n: String, id: String, noche: Boolean): ImageBitmap? {
        // hay una versión para fondo oscuro de muchos escudos; si no está, sirve la normal
        for (ruta in if (noche) listOf("500-dark", "500") else listOf("500")) {
            val b = runCatching {
                val con = URL("$origen/$ruta/$id.png").openConnection() as HttpURLConnection
                try {
                    con.setRequestProperty("User-Agent", Fuentes.AGENTE); con.connectTimeout = 8000; con.readTimeout = 12000
                    if (con.responseCode != 200) null else con.inputStream.use { it.readBytes() }
                } finally { con.disconnect() }
            }.getOrNull() ?: continue
            val x = BitmapFactory.decodeByteArray(b, 0, b.size) ?: continue
            val chico = if (x.width > LADO) Bitmap.createScaledBitmap(x, LADO, LADO * x.height / x.width, true) else x
            runCatching {
                carpeta.mkdirs(); val t = File(carpeta, "$n.tmp")
                @Suppress("DEPRECATION") t.outputStream().use { chico.compress(Bitmap.CompressFormat.WEBP, 92, it) }; t.renameTo(File(carpeta, "$n.webp"))
            }
            return chico.asImageBitmap()
        }
        return null
    }
}

private val TELAS = mapOf(
    "ro" to 0xFFC8202F, "bl" to 0xFFF2F3F2, "az" to 0xFF1F4FA8, "am" to 0xFF16264F, "ce" to 0xFF6FA9D8, "ne" to 0xFF1B1C1F, "ve" to 0xFF13774A,
    "ye" to 0xFFEDBE2B, "na" to 0xFFE0731F, "gr" to 0xFF7C1838, "mo" to 0xFF573485, "rs" to 0xFFE3A0B6, "gi" to 0xFF9AA0A4, "mr" to 0xFF6B3F24, "ma" to 0xFF5A3522,
)
internal fun tela(k: String): Color? = if (k.startsWith('#')) k.drop(1).toLongOrNull(16)?.let { Color(0xFF000000 or it) } else TELAS[k]?.let { Color(it) }

internal fun contraste(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f) }
private fun lejos(a: Color, b: Color): Float { val r = a.red - b.red; val g = a.green - b.green; val z = a.blue - b.blue; return sqrt(r * r * .9f + g * g * 1.3f + z * z * .8f) }
/** Texto que se lee encima de un color cualquiera. */
fun sobre(c: Color): Color = if (contraste(c, Color.White) >= 3.2f) Color.White else Color(0xFF0E1013)

private val banderas = HashMap<String, ImageBitmap?>()
private val coloresBandera = HashMap<String, List<Color>>()
private fun imagenBandera(c: Context, codigo: String) = banderas.getOrPut(codigo) { runCatching { c.assets.open("banderas/$codigo.webp").use(BitmapFactory::decodeStream).asImageBitmap() }.getOrNull() }

/** Los colores con más presencia en una bandera, del más al menos usado. */
private fun coloresDeBandera(c: Context, codigo: String): List<Color> = coloresBandera.getOrPut(codigo) {
    val b = imagenBandera(c, codigo)?.asAndroidBitmap() ?: return@getOrPut emptyList(); val n = HashMap<Int, Int>(); val uno = HashMap<Int, Int>()
    for (i in 0 until 24) for (j in 0 until 18) { val p = b.getPixel((b.width - 1) * i / 23, (b.height - 1) * j / 17); val q = p and 0xFFE0E0E0.toInt(); n[q] = (n[q] ?: 0) + 1; uno.putIfAbsent(q, p) }
    n.entries.filter { it.value >= 20 }.sortedByDescending { val (r, g, a) = Triple((it.key shr 16 and 255), (it.key shr 8 and 255), (it.key and 255)); it.value * if (maxOf(r, g, a) - minOf(r, g, a) > 70) 3 else 1 }
        .map { Color(uno.getValue(it.key)) }
}

private fun colores(c: Context, e: Estado, clave: String): List<Color> =
    if (e.esSeleccion(clave)) e.bandera(clave)?.let { coloresDeBandera(c, it) }.orEmpty() else e.equipo(clave).let { listOfNotNull(tela(it.c1), tela(it.c2)) }

/** Un color de cada equipo que se distinga del fondo, del gris del empate y del rival. */
fun parDeColores(c: Context, e: Estado, local: String, visita: String, p: Paleta): Pair<Color, Color> {
    fun sirve(x: Color) = contraste(x, p.hoja) >= 1.35f && lejos(x, p.empate) > .22f
    fun ajustar(x: Color): Color { var y = x; repeat(6) { if (sirve(y)) return y; y = lerp(y, if (p.noche) Color.White else if (y.red > .7f && y.green > .6f && y.blue < .4f) Color(0xFFD08A00) else Color.Black, .1f) }; return y }
    val neutros = if (p.noche) listOf(Color(0xFFE4E6EA), Color(0xFF8FA0BC)) else listOf(Color(0xFF23272E), Color(0xFF5F7596))
    // un color vivo que casi no contrasta, como el amarillo de Colombia sobre blanco, se oscurece un poco en vez de cambiarlo por otro
    fun vivo(x: Color) = maxOf(x.red, x.green, x.blue) - minOf(x.red, x.green, x.blue) > .35f && contraste(x, p.hoja) >= 1.12f
    val a = colores(c, e, local).let { l -> l.firstOrNull { sirve(it) || vivo(it) }?.let(::ajustar) ?: l.firstOrNull { contraste(it, Color.White) > 2 }?.let(::ajustar) } ?: neutros[0]
    val b = (colores(c, e, visita).let { l -> l.filter { sirve(it) || vivo(it) }.map(::ajustar) + l.filter { contraste(it, Color.White) > 2 }.map(::ajustar) } + neutros).first { lejos(it, a) > .34f }
    return a to b
}

/** Pinta lo de adentro con los colores de los dos equipos: [Paleta.local] y [Paleta.visita]. */
@Composable
fun ConColores(local: String, visita: String, contenido: @Composable () -> Unit) {
    val e = LocalEstado.current; val c = LocalContext.current; val p = C
    val q = remember(e, local, visita, p.noche) { parDeColores(c, e, local, visita, p).let { (a, b) -> p.copy(local = a, visita = b) } }
    CompositionLocalProvider(LocalPaleta provides q, content = contenido)
}

/** Escudo para clubes, bandera para selecciones. */
@Composable
fun Escudo(clave: String, tam: Dp, modifier: Modifier = Modifier) {
    val e = LocalEstado.current; val ctx = LocalContext.current
    if (e.esSeleccion(clave)) { Box(modifier.size(tam), Alignment.Center) { Bandera(e.bandera(clave), tam * .94f) }; return }
    val noche = C.noche; val id = remember(clave, e) { if (Escudos.activo) Escudos.id(ctx, clave) else null }
    val img by key(id, noche) { produceState(id?.let { Escudos.listo(it, noche) }) { if (value == null && id != null) value = Escudos.traer(ctx, id, noche) } }
    val x = img
    Box(modifier.size(tam), Alignment.Center) { if (x != null) Image(x, null, Modifier.size(tam), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium) else Insignia(e.equipo(clave), tam * .94f) }
}

/** Las iniciales del club sobre su color, con un aro del segundo. */
@Composable
private fun Insignia(q: Equipo, tam: Dp) {
    val a = tela(q.c1) ?: C.hueco; val b = tela(q.c2); val letra = if (b != null && contraste(a, b) >= 4f) b else if (tela(q.c1) == null) C.suave else sobre(a)
    val s = with(LocalDensity.current) { (tam * .33f).toSp() }
    Box(Modifier.size(tam).clip(CircleShape).background(a).border(if (tam >= 40.dp) tam * .05f else 1.dp, (b ?: C.linea).copy(alpha = if (tam >= 40.dp) 1f else .55f), CircleShape).border(.75.dp, C.tinta.copy(alpha = .14f), CircleShape), Alignment.Center) {
        Text(q.abr, style = T.cifra(12).copy(fontSize = s, lineHeight = s, letterSpacing = TextUnitCero), color = letra, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
    }
}
private val TextUnitCero = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp)

/** Bandera redonda, del mismo tamaño que los escudos. */
@Composable
fun Bandera(codigo: String?, ancho: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current; val img = remember(codigo) { codigo?.let { imagenBandera(ctx, it) } }
    val m = modifier.size(ancho).clip(CircleShape).border(.75.dp, C.tinta.copy(alpha = .14f), CircleShape)
    if (img != null) Image(img, null, m, contentScale = ContentScale.Crop) else Box(m.background(C.hueco))
}
