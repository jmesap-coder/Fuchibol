package com.fuchibol.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.fuchibol.app.App
import com.fuchibol.app.MainActivity
import com.fuchibol.app.R
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.ui.*
import com.fuchibol.app.vivo.Vivos
import java.time.Instant
import java.time.LocalDate
import androidx.compose.ui.graphics.Color as Tinta

/**
 * Dibuja los widgets con el aspecto de la app: lo principal sobre la pizarra oscura y el resto en la hoja, clara u oscura según el tema elegido.
 * Con el tema automático, desde Android 12 van los dos juegos de colores y el teléfono cambia de uno a otro sin despertar a la app.
 */
internal class Dibujo(private val c: Context, private val ahora: Long = System.currentTimeMillis() / 1000) {
    private val tema = (c.applicationContext as App).repo.gustos.tema.value
    private val doble = tema == 0 && Build.VERSION.SDK_INT >= 31
    private val noche = tema == 2 || (tema == 0 && c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    private val densidad = c.resources.displayMetrics.density
    /** Con letra grande las filas crecen y caben menos. */
    private val letra = c.resources.configuration.fontScale.coerceAtLeast(1f)
    private val hoy: LocalDate = Instant.ofEpochSecond(ahora).atZone(ZONA).toLocalDate()

    private fun layout(id: Int) = RemoteViews(c.packageName, id)
    private fun RemoteViews.color(id: Int, metodo: String, dia: Tinta, osc: Tinta) { if (doble) setColorInt(id, metodo, dia.toArgb(), osc.toArgb()) else setInt(id, metodo, (if (noche) osc else dia).toArgb()) }
    /** Texto sobre la hoja. */
    private fun RemoteViews.hoja(id: Int, t: String, f: (Paleta) -> Tinta = { it.tinta }) { setTextViewText(id, t); color(id, "setTextColor", f(Dia), f(Noche)) }
    private fun RemoteViews.pintar(id: Int, f: (Paleta) -> Tinta) = color(id, "setColorFilter", f(Dia), f(Noche))
    /** Texto sobre la pizarra, que es oscura siempre. */
    private fun RemoteViews.pizarra(id: Int, t: String, f: (Paleta) -> Tinta = { it.tinta }) { setTextViewText(id, t); setTextColor(id, f(Tablero).toArgb()) }
    private fun RemoteViews.fondoPizarra(id: Int) = color(id, "setColorFilter", Tablero.fondo, TableroNoche.fondo)
    private fun RemoteViews.ver(id: Int, si: Boolean) = setViewVisibility(id, if (si) View.VISIBLE else View.GONE)

    // ---- a dónde lleva cada toque ----

    private fun abrir(cual: String, poner: Intent.() -> Unit): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).setData(Uri.parse("fuchibol:" + Uri.encode(cual)))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(poner), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun alPartido(x: Encuentro) = Vivos.campana(x.local, x.visita, x.dia).let { k -> abrir("partido/$k") { putExtra(MainActivity.PARTIDO, k) } }
    private fun alGrupo(id: String) = abrir("grupo/$id") { putExtra(MainActivity.GRUPO, id) }

    // ---- armazón ----

    private fun solo(adentro: RemoteViews) = layout(R.layout.w_solo).apply { fondoPizarra(R.id.fondo); removeAllViews(R.id.cabeza); addView(R.id.cabeza, adentro) }
    private fun lista(cabeza: RemoteViews, filas: List<RemoteViews>) = layout(R.layout.w_lista).apply {
        pintar(R.id.fondo) { it.fondo }; fondoPizarra(R.id.fondo_cabeza); removeAllViews(R.id.cabeza); addView(R.id.cabeza, cabeza); removeAllViews(R.id.filas); for (f in filas) addView(R.id.filas, f)
    }
    private fun mensaje(titulo: String, texto: String, toque: PendingIntent, alto: Float) = solo(layout(R.layout.w_mensaje).apply {
        pizarra(R.id.grande, titulo); pizarra(R.id.chico, texto) { it.suave }; ver(R.id.chico, alto >= 100 * letra); setOnClickPendingIntent(R.id.tocar, toque)
    })

    // ---- los partidos ----

    /** [buscando]: la persona tocó actualizar y todavía no llega la respuesta. Nulo: la app aún no ha preparado los datos. */
    fun partidos(r: Resumen?, t: SizeF, buscando: Boolean = false): RemoteViews {
        if (r == null) return mensaje("Tus partidos", "Preparando los datos…", abrir("inicio") { }, t.height)
        val l = r.enOrden(ahora)
        if (l.isEmpty()) return if (r.propios) mensaje("Sin partidos a la vista", "Tus equipos no tienen partidos en las próximas semanas.", abrir("inicio") { }, t.height)
            else mensaje("Elige tus equipos", "Aquí verás sus partidos, con el marcador en vivo y el pronóstico.", abrir("equipos") { putExtra(MainActivity.EQUIPOS, true) }, t.height)
        val x = l.first(); val ancho = t.width >= 220 * letra
        if (t.height < 96 * letra) return solo(linea(x, ancho, buscando))
        val cabeza = (if (ancho) 166 else 150) * letra; val caben = ((t.height - cabeza - 6) / (50 * letra)).toInt().coerceIn(0, l.size - 1)
        val pie = t.height >= (if (ancho) 150 else 138) * letra
        val e = if (ancho) ancho(x, t, pie, r.propios, buscando) else chico(x, t, pie, buscando)
        return if (caben == 0) solo(e) else lista(e, l.subList(1, 1 + caben).mapIndexed { i, y -> fila(y, i > 0, t.width >= 260 * letra, !ancho) })
    }

    private fun RemoteViews.comun(x: Encuentro, lado: Int, buscando: Boolean) {
        setOnClickPendingIntent(R.id.tocar, alPartido(x)); setContentDescription(R.id.tocar, voz(x))
        for ((k, i) in listOf(R.id.escudo_l to x.local, R.id.escudo_v to x.visita)) setImageViewBitmap(k, escudo(i, x.siglas[if (k == R.id.escudo_l) 0 else 1], true, lado))
        if (x.estado == "in") pizarra(R.id.chico, if (buscando) "Buscando…" else x.marcha(ahora)!!) { it.vivo }
    }
    private fun RemoteViews.refresco(x: Encuentro) {
        ver(R.id.refrescar, x.porSeguir(ahora) && x.inicio!! <= ahora); setInt(R.id.refrescar, "setColorFilter", Tablero.suave.toArgb()); setOnClickPendingIntent(R.id.refrescar, Widgets.alTocar(c, WidgetPartidos.REFRESCAR, 0))
    }
    private fun Encuentro.conMarcador() = estado == "in" || (estado == "post" && minuto != "Aplazado")

    /** Una sola línea. Si además es angosto, los escudos dicen quién juega. */
    private fun linea(x: Encuentro, ancho: Boolean, buscando: Boolean) = layout(if (ancho) R.layout.w_estelar_linea else R.layout.w_estelar_mini).apply {
        if (ancho) for ((id, i) in listOf(R.id.nombre_l to 0, R.id.nombre_v to 1)) pizarra(id, x.nombres[i])
        centro(x); comun(x, 28, buscando)
        if (ancho && x.marcha(ahora) == null) { val (p, d) = x.favorito(true); pizarra(R.id.chico, "${x.fecha(hoy)} · ${d.removePrefix("Gana ")} $p%") { it.suave } }
    }

    private fun RemoteViews.centro(x: Encuentro) {
        val m = x.marcha(ahora)
        pizarra(R.id.grande, if (x.conMarcador()) "${x.gl} - ${x.gv}" else x.hora() ?: x.fecha(hoy)); pizarra(R.id.chico, m ?: if (x.inicio == null) "Sin hora" else x.fecha(hoy)) { it.suave }
    }

    private fun ancho(x: Encuentro, t: SizeF, pie: Boolean, propio: Boolean, buscando: Boolean) = layout(R.layout.w_estelar_ancho).apply {
        pizarra(R.id.arriba, if (propio) x.comp else "Destacado · ${x.comp}") { it.suave }
        for ((id, i) in listOf(R.id.nombre_l to 0, R.id.nombre_v to 1)) pizarra(id, x.nombres[i])
        centro(x); comun(x, 44, buscando); refresco(x)
        val si = pie && x.estado != "post"; ver(R.id.pie, si)
        if (si) {
            val k = x.pct.indices.maxBy { x.pct[it] }
            for ((i, id) in listOf(R.id.p0, R.id.p1, R.id.p2).withIndex()) pizarra(id, if (i == 1) "X ${x.pct[1]}%" else "${x.pct[i]}%") { if (i == k) it.tinta else it.suave }
            setImageViewBitmap(R.id.barra, barra(x, t.width - 32))
        }
    }

    private fun chico(x: Encuentro, t: SizeF, pie: Boolean, buscando: Boolean) = layout(R.layout.w_estelar_chico).apply {
        pizarra(R.id.chico, x.marcha(ahora) ?: listOfNotNull(x.fecha(hoy), x.hora()).joinToString(" ")); pizarra(R.id.arriba, x.comp) { it.suave }; ver(R.id.arriba, t.height >= 110 * letra)
        for ((id, i) in listOf(R.id.nombre_l to 0, R.id.nombre_v to 1)) pizarra(id, x.nombres[i])
        for ((id, n) in listOf(R.id.gol_l to x.gl, R.id.gol_v to x.gv)) { pizarra(id, "$n"); ver(id, x.conMarcador()) }
        comun(x, 26, buscando); refresco(x)
        val si = pie && x.estado != "post"; ver(R.id.pie, si)
        if (si) { setImageViewBitmap(R.id.barra, barra(x, t.width - 24)); val (p, d) = x.favorito(false); pizarra(R.id.dice, "$p% $d") }
    }

    private fun fila(x: Encuentro, raya: Boolean, conPick: Boolean, corto: Boolean) = layout(R.layout.w_fila_partido).apply {
        setOnClickPendingIntent(R.id.tocar, alPartido(x)); setContentDescription(R.id.tocar, voz(x)); ver(R.id.raya, raya); pintar(R.id.raya) { it.linea }
        val m = x.marcha(ahora); val hay = x.conMarcador()
        hoja(R.id.dia, x.fecha(hoy)) { it.suave }; hoja(R.id.hora, m ?: x.hora() ?: "Sin hora") { if (x.estado == "in") it.vivo else it.tinta }
        for ((i, k) in listOf(x.local, x.visita).withIndex()) {
            val perdio = x.estado == "post" && hay && (if (i == 0) x.gl < x.gv else x.gv < x.gl); val tono: (Paleta) -> Tinta = { if (perdio) it.suave else it.tinta }
            hoja(if (i == 0) R.id.nombre_l else R.id.nombre_v, (if (corto) x.siglas else x.nombres)[i], tono)
            if (corto) setTextViewTextSize(if (i == 0) R.id.nombre_l else R.id.nombre_v, TypedValue.COMPLEX_UNIT_SP, 12.5f)
            val g = if (i == 0) R.id.gol_l else R.id.gol_v; hoja(g, "${if (i == 0) x.gl else x.gv}") { if (x.estado == "in") it.vivo else tono(it) }; ver(g, hay)
            val id = if (i == 0) R.id.escudo_l else R.id.escudo_v
            if (doble) setIcon(id, "setImageIcon", Icon.createWithBitmap(escudo(k, x.siglas[i], false, 18)), Icon.createWithBitmap(escudo(k, x.siglas[i], true, 18))) else setImageViewBitmap(id, escudo(k, x.siglas[i], noche, 18))
        }
        val (p, d) = x.favorito(true); val pick = conPick && x.estado == "pre"; ver(R.id.pick, pick); if (pick) { hoja(R.id.pct, "$p%"); hoja(R.id.dice, d) { it.suave } }
    }

    private fun voz(x: Encuentro): String {
        val m = x.marcha(ahora); val (a, b) = x.nombres
        return if (x.conMarcador()) "$a ${x.gl}, $b ${x.gv}. $m. ${x.comp}" else "$a contra $b, ${m ?: listOfNotNull(x.fecha(hoy), x.hora()).joinToString(" ")}. ${x.comp}. " + x.favorito(false).let { (p, d) -> "$d, $p por ciento" }
    }

    // ---- la polla ----

    fun polla(r: Resumen?, t: SizeF, elegido: String?, widget: Int): RemoteViews {
        if (r == null) return mensaje("Tu polla", "Preparando los datos…", abrir("inicio") { }, t.height)
        if (r.grupos.isEmpty()) return if (r.entro) mensaje("Todavía no tienes grupos", "Crea uno y comparte el código, o entra con el que te enviaron.", alGrupo(""), t.height)
            else mensaje("Arma la polla con tus amigos", "Toca para entrar y crear un grupo. Aquí verás la tabla.", alGrupo(""), t.height)
        val g = r.grupos.firstOrNull { it.id == elegido } ?: r.grupos.first(); val ancho = t.width >= 220 * letra
        val caben = ((t.height - 78 * letra - 6) / (28 * letra)).toInt().coerceIn(0, g.filas.size)
        // menos de tres filas no alcanzan para contar cómo va la tabla
        val filas = if (caben < minOf(3, g.filas.size)) emptyList() else g.quepan(caben)
        val angosta = !ancho && filas.isEmpty(); val yo = g.filas.firstOrNull { it.yo }
        val cabeza = layout(if (angosta) R.layout.w_polla_chica else R.layout.w_polla).apply {
            pizarra(R.id.arriba, g.nombre); if (!ancho) setTextViewTextSize(R.id.arriba, TypedValue.COMPLEX_UNIT_SP, 15f); pizarra(R.id.grande, yo?.let { "${it.puesto}.º" }.orEmpty()); ver(R.id.grande, yo != null && g.jugados > 0 && (ancho || (angosta && t.height >= 92 * letra)))
            pizarra(R.id.chico, yo?.let { if (it.puntos == 1) "1 punto" else "${it.puntos} puntos" }.orEmpty()); ver(R.id.chico, g.jugados > 0 && t.height >= (if (angosta) 110 else 88) * letra); pizarra(R.id.dice, g.situacion()) { it.suave }; ver(R.id.dice, t.height >= (if (angosta) 135 else 50) * letra)
            ver(R.id.otro, r.grupos.size > 1); setInt(R.id.otro, "setColorFilter", Tablero.suave.toArgb()); setOnClickPendingIntent(R.id.otro, Widgets.alTocar(c, WidgetPolla.OTRO, widget))
            setOnClickPendingIntent(R.id.tocar, alGrupo(g.id)); setContentDescription(R.id.tocar, "${g.nombre}. " + (if (yo != null && g.jugados > 0) "Vas de ${yo.puesto}.º con ${yo.puntos} puntos. " else "") + g.situacion())
        }
        return if (filas.isEmpty()) solo(cabeza) else lista(cabeza, filas.mapIndexed { i, f -> layout(R.layout.w_fila_polla).apply {
            val junto = i > 0 && !f.yo && !filas[i - 1].yo; ver(R.id.raya, junto); pintar(R.id.raya) { it.linea }; ver(R.id.resalte, f.yo); pintar(R.id.resalte) { it.hueco }
            hoja(R.id.puesto, "${f.puesto}") { if (f.yo) it.tinta else it.suave }; hoja(R.id.nombre, if (f.yo && ancho) "${f.apodo} (tú)" else f.apodo); hoja(R.id.puntos, "${f.puntos}")
            setOnClickPendingIntent(R.id.tocar, alGrupo(g.id)); setContentDescription(R.id.tocar, "Puesto ${f.puesto}, ${if (f.yo) "tú" else f.apodo}, ${f.puntos} puntos")
        } })
    }

    // ---- imágenes ----

    /** La franja de probabilidades de la app: lo más probable a toda altura y el empate rayado. */
    private fun barra(x: Encuentro, ancho: Float): Bitmap {
        val w = (ancho * densidad).toInt().coerceIn(60, 1600); val h = (8 * densidad).toInt().coerceAtLeast(4); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val z = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG); val hueco = 1.5f * densidad; val util = w - 2 * hueco; val k = x.pct.indices.maxBy { x.pct[it] }; var a = 0f
        for (i in 0..2) {
            val q = util * x.pct[i] / 100f; val y = if (i == k) 0f else h * .45f
            if (i != 1) { p.color = x.colores[i / 2]; z.drawRect(a, y, a + q, h.toFloat(), p) } else {
                p.color = Tablero.empate.toArgb(); p.strokeWidth = densidad; z.save(); z.clipRect(a, y, a + q, h.toFloat()); var s = a - h; while (s < a + q) { z.drawLine(s, h.toFloat(), s + h, 0f, p); s += 3 * densidad }; z.restore()
            }
            a += q + hueco
        }
        return b
    }

    private fun escudo(clave: String, siglas: String, osc: Boolean, dp: Int): Bitmap {
        val px = (dp * densidad).toInt().coerceIn(16, 160); val b = Escudos.id(c, clave)?.let { Escudos.guardado(c, it, osc) }?.asAndroidBitmap(); val k = "$clave|$osc|$px|${b != null}"
        return imagenes.get(k) ?: (if (b != null) ajustado(b, px) else insignia(clave, siglas, osc, px)).also { imagenes.put(k, it) }
    }
    private fun ajustado(b: Bitmap, px: Int): Bitmap {
        val s = px / maxOf(b.width, b.height).toFloat(); val w = b.width * s; val h = b.height * s; val o = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        Canvas(o).drawBitmap(b, null, RectF((px - w) / 2, (px - h) / 2, (px + w) / 2, (px + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)); return o
    }
    /** Sin escudo: las iniciales del club, como en la app. */
    private fun insignia(clave: String, siglas: String, osc: Boolean, px: Int): Bitmap {
        val e = (c.applicationContext as App).repo.estado.value?.equipo(clave); val pal = if (osc) Noche else Dia
        val a = e?.let { tela(it.c1) } ?: pal.hueco; val b = e?.let { tela(it.c2) }; val tinta = if (b != null && contraste(a, b) >= 4f) b else if (e == null || tela(e.c1) == null) pal.suave else sobre(a)
        val o = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); val z = Canvas(o); val r = px / 2f; val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = a.toArgb(); z.drawCircle(r, r, r * .94f, p); p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1f, px * .05f); p.color = (b ?: pal.linea).toArgb(); z.drawCircle(r, r, r * .92f, p)
        p.style = Paint.Style.FILL; p.color = tinta.toArgb(); p.textSize = px * .33f; p.textAlign = Paint.Align.CENTER; p.typeface = ResourcesCompat.getFont(c, R.font.texto_600); z.drawText(siglas, r, r - (p.ascent() + p.descent()) / 2, p); return o
    }

    private companion object { val imagenes = LruCache<String, Bitmap>(80) }
}
