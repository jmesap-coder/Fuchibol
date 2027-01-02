package com.fuchibol.app

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.*
import com.fuchibol.app.ui.*
import com.fuchibol.app.vivo.*
import com.fuchibol.app.widget.*
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/** Los widgets, dibujados como los dibuja la pantalla de inicio: inflando lo mismo que se le manda. Con FUCHIBOL_RED=1 las capturas traen los escudos. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class WidgetsTest {
    private val app: App get() = ApplicationProvider.getApplicationContext()
    private val hoy = LocalDate.now()
    private fun a(d: Long, h: Int) = hoy.plusDays(d).atTime(LocalTime.of(h, 0)).atZone(ZONA).toEpochSecond()
    private val mediodia = a(0, 12)
    private fun x(l: String, v: String, nl: String, nv: String, sl: String, sv: String, comp: String, inicio: Long, pct: List<Int>, colores: List<Long>, id: String? = null) =
        Encuentro("$l$v", l, v, listOf(nl, nv), listOf(sl, sv), comp, (inicio / 86400).toInt(), inicio, pct, colores.map { it.toInt() }, true, id)

    private val clasico = x("COL|Millonarios", "COL|Santa Fe", "Millonarios", "Santa Fe", "MIL", "SFE", "Liga BetPlay", a(0, 18), listOf(47, 28, 25), listOf(0xFF3F74C8, 0xFFE0303F), "1")
    private val city = x("ENG|Man City", "ENG|Arsenal", "Manchester City", "Arsenal", "MCI", "ARS", "Premier League", a(1, 11), listOf(44, 27, 29), listOf(0xFF6FA9D8, 0xFFE0303F))
    private val madrid = x("ESP|Real Madrid", "ESP|Ath Madrid", "Real Madrid", "Atlético de Madrid", "RMA", "ATM", "LaLiga", a(3, 15), listOf(52, 25, 23), listOf(0xFFE4E6EA, 0xFFE0303F))
    private val inter = x("ITA|Inter", "ITA|Juventus", "Inter", "Juventus", "INT", "JUV", "Serie A", a(8, 14), listOf(49, 27, 24), listOf(0xFF3F74C8, 0xFFE4E6EA))
    private val ayer = x("ENG|Liverpool", "ENG|Chelsea", "Liverpool", "Chelsea", "LIV", "CHE", "Premier League", a(-1, 15), listOf(0, 0, 0), listOf(0xFFE0303F, 0xFF3F74C8)).copy(estado = "post", gl = 2, gv = 1, minuto = "Final")
    private val grupo = Grupo("KM7RXW4P", "Los del barrio", listOf(Puesto(1, "Caro", 31, false), Puesto(2, "Juancho", 28, true), Puesto(3, "Modelo", 26, false), Puesto(4, "Beto", 19, false), Puesto(5, "Andrés Felipe", 12, false)), 14, listOf(a(1, 11)))
    private val lleno = Resumen(listOf(clasico, city, madrid, inter, ayer), true, true, listOf(grupo, grupo.copy(id = "B", nombre = "Oficina")))
    private val vivo = lleno.copy(partidos = listOf(clasico.copy(estado = "in", gl = 1, gv = 0, minuto = "63'", visto = mediodia, inicio = mediodia - 4500)) + lleno.partidos.drop(1))

    /** Infla el widget como la pantalla de inicio y devuelve los textos que se ven. */
    private fun ver(n: String, t: SizeF, f: (Dibujo) -> RemoteViews, tema: Int = 1): List<String> {
        if (System.getenv("FUCHIBOL_RED") == "1") { Escudos.activo = true; runBlocking { for (p in lleno.partidos) for (k in listOf(p.local, p.visita)) Escudos.id(app, k)?.let { i -> for (b in listOf(true, false)) if (Escudos.guardado(app, i, b) == null) Escudos.traer(app, i, b) } } }
        return captura(n, t, f, tema)
    }
    private fun captura(n: String, t: SizeF, f: (Dibujo) -> RemoteViews, tema: Int): List<String> {
        app.repo.gustos.ponerTema(tema); val rv = f(Dibujo(app, mediodia)); var textos = emptyList<String>()
        ActivityScenario.launch(ComponentActivity::class.java).use { s -> s.onActivity { act ->
            val d = act.resources.displayMetrics.density; val caja = FrameLayout(act); act.setContentView(caja); val v = rv.apply(act, caja); caja.addView(v, FrameLayout.LayoutParams((t.width * d).toInt(), (t.height * d).toInt()))
            val w = View.MeasureSpec.makeMeasureSpec((t.width * d).toInt(), View.MeasureSpec.EXACTLY); val h = View.MeasureSpec.makeMeasureSpec((t.height * d).toInt(), View.MeasureSpec.EXACTLY)
            caja.measure(w, h); caja.layout(0, 0, caja.measuredWidth, caja.measuredHeight); textos = revisar(n, v); v.captureRoboImage("build/pantallas/w_$n.png")
        } }
        return textos
    }

    /** Nada se sale de su caja: cada texto visible cabe de alto en todos los que lo contienen. */
    private fun revisar(n: String, v: View): List<String> {
        val out = ArrayList<String>()
        fun ir(x: View, arriba: Int, tope: Int) {
            if (x.visibility != View.VISIBLE) return; val y = arriba + x.top
            if (x is TextView && x.text.isNotEmpty()) { out += x.text.toString(); assertTrue("$n: «${x.text}» se corta (${y}..${y + x.height} de $tope)", y >= 0 && y + x.height <= tope && x.height >= x.layout.height) }
            if (x is ViewGroup) for (i in 0 until x.childCount) ir(x.getChildAt(i), y, tope)
        }
        ir(v, 0, v.height); return out
    }

    @Test fun partidosEnCadaTamano() {
        val p = { r: Resumen, t: SizeF -> { d: Dibujo -> d.partidos(r, t) } }
        for ((n, t) in listOf("4x2" to SizeF(340f, 170f), "4x3" to SizeF(340f, 285f), "4x4" to SizeF(360f, 400f), "4x1" to SizeF(340f, 72f), "2x2" to SizeF(165f, 170f), "2x1" to SizeF(150f, 75f), "2x4" to SizeF(165f, 380f), "minimo" to SizeF(130f, 50f))) {
            val a = ver("partidos_$n", t, p(lleno, t)); assertTrue("$n $a", "Millonarios" in a || t.height < 96 && t.width < 220); assertTrue("$n $a", a.any { "18:00" in it })
            val b = ver("vivo_$n", t, p(vivo, t), 2); assertTrue("$n $b", "63'" in b && ("1 - 0" in b || ("1" in b && "0" in b)))
        }
        val t = SizeF(360f, 400f); val a = ver("partidos_4x4_noche", t, p(lleno, t), 2)
        assertTrue("$a", listOf("47%", "X 28%", "25%", "Mañana", "Gana MCI", "44%").all { it in a })
    }
    @Test fun pollaEnCadaTamano() {
        for ((n, t) in listOf("4x2" to SizeF(340f, 170f), "4x3" to SizeF(340f, 285f), "4x1" to SizeF(340f, 72f), "2x2" to SizeF(165f, 170f), "2x3" to SizeF(165f, 285f), "minimo" to SizeF(130f, 50f))) {
            val a = ver("polla_$n", t, { it.polla(lleno, t, null, 1) }); assertTrue("$n $a", "Los del barrio" in a)
        }
        val t = SizeF(340f, 285f); val a = ver("polla_noche", t, { it.polla(lleno, t, "B", 1) }, 2); assertTrue("$a", listOf("Oficina", "2.º", "28 puntos", "A 3 puntos de Caro", "Juancho (tú)", "Modelo").all { it in a })
    }
    @Test fun sinNada() {
        val t = SizeF(340f, 170f); val r = Resumen(emptyList(), false, false, emptyList())
        assertTrue("Elige tus equipos" in ver("vacio_partidos", t, { it.partidos(r, t) })); assertTrue("Arma la polla con tus amigos" in ver("vacio_polla", t, { it.polla(r, t, null, 1) }))
        for (s in listOf(SizeF(150f, 75f), SizeF(150f, 150f))) { ver("vacio_p", s, { it.partidos(r, s) }); ver("vacio_q", s, { it.polla(r, s, null, 1) }); ver("vacio_g", s, { it.polla(r.copy(entro = true), s, null, 1) }) }
        ver("preparando", t, { it.partidos(null, t) })
    }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun letraGrande() {
        for ((n, t) in listOf("4x2" to SizeF(290f, 170f), "4x4" to SizeF(290f, 380f), "2x2" to SizeF(140f, 170f), "4x1" to SizeF(290f, 72f))) { ver("grande_p_$n", t, { it.partidos(vivo, t) }); ver("grande_q_$n", t, { it.polla(lleno, t, null, 1) }) }
    }
    /** En teléfonos con Android 8 no existen los colores dobles ni los tamaños múltiples. */
    @Test @Config(sdk = [26]) fun telefonoViejo() { val t = SizeF(340f, 285f); ver("viejo_p", t, { it.partidos(lleno, t) }, 0); ver("viejo_q", t, { it.polla(lleno, t, null, 1) }, 0) }

    @Test fun guardarYLeer() { assertEquals(vivo, Resumen.deTexto(vivo.aTexto())); assertNull(Resumen.deTexto("{")) }

    @Test fun marcadorEnVivo() {
        fun v(estado: String, detalle: String, gl: Int, min: String) = mapOf(clasico.cruce to EnVivo("9", "", clasico.inicio!!, estado, detalle, min, Bando("1", "", gl, null), Bando("2", "", 0, null), emptyList()))
        val t = clasico.inicio!! + 1800; val r = lleno.conVivos(v("in", "STATUS_FIRST_HALF", 1, "30'"), emptySet(), t); val a = r.partidos[0]
        assertEquals(listOf("in", 1, "30'", "9"), listOf(a.estado, a.gl, a.minuto, a.id)); assertEquals("30'", a.marcha(t + 60)); assertEquals("un minuto viejo no se muestra", "En juego", a.marcha(t + 900))
        assertEquals("sin cambios no envejece si se acaba de leer", t + 900, r.conVivos(v("in", "STATUS_FIRST_HALF", 1, "30'"), setOf("9"), t + 900).partidos[0].visto)
        val f = r.conVivos(v("post", "STATUS_FULL_TIME", 2, "90'"), emptySet(), t + 6000); assertEquals("Final", f.partidos[0].marcha(t + 6000)); assertEquals("un final no vuelve atrás", "post", f.conVivos(v("in", "STATUS_SECOND_HALF", 2, "90'"), emptySet(), t + 6100).partidos[0].estado)
        assertEquals("Aplazado", lleno.conVivos(v("post", "STATUS_POSTPONED", 0, ""), emptySet(), t).partidos[0].minuto)
        assertEquals("sin dato de la fuente", "Ya empezó", clasico.marcha(t))
    }
    @Test fun ordenYReloj() {
        assertEquals(listOf("MIL", "MCI", "RMA", "INT", "LIV"), lleno.enOrden(mediodia).map { it.siglas[0] })
        assertEquals("lo recién terminado va primero", "LIV", lleno.enOrden(ayer.inicio!! + 7200)[0].siglas[0])
        assertTrue("el que lleva horas sin dato sale", lleno.enOrden(clasico.inicio!! + 5 * 3600).none { it.siglas[0] == "MIL" })
        assertEquals(mediodia + 120, vivo.proximo(mediodia)); val sin = lleno.copy(partidos = listOf(clasico), grupos = emptyList()); assertEquals(clasico.inicio!! + 60, sin.proximo(mediodia))
        assertTrue(lleno.proximo(mediodia) > mediodia)
        val fin = grupo.pendientes[0] + 115 * 60; assertFalse(lleno.pollaPorVer(fin - 60, 0)); assertTrue(lleno.pollaPorVer(fin + 1, 0)); assertFalse("no insiste a cada rato", lleno.pollaPorVer(fin + 600, fin)); assertFalse(lleno.pollaPorVer(fin + 9 * 3600, 0))
    }
    @Test fun tablaSiempreConLaPersona() {
        assertEquals(listOf("Caro", "Juancho"), grupo.quepan(2).map { it.apodo }); val u = grupo.copy(filas = grupo.filas.map { it.copy(yo = it.apodo == "Andrés Felipe") }); assertEquals(listOf("Caro", "Juancho", "Andrés Felipe"), u.quepan(3).map { it.apodo })
        assertEquals("A 19 puntos de Caro", u.situacion()); assertEquals("Le llevas 3 puntos a Juancho", grupo.copy(filas = grupo.filas.map { it.copy(yo = it.apodo == "Caro") }).situacion()); assertEquals("Aún sin partidos jugados", grupo.copy(jugados = 0).situacion())
    }

    /** Con los datos reales de la app: se pone un widget, se eligen equipos y queda dibujado, guardado y con la alarma puesta. */
    @Test fun deVerdad() {
        val m = AppWidgetManager.getInstance(app); val ids = shadowOf(m).createWidgets(WidgetPartidos::class.java, R.layout.w_solo, 1); assertTrue(Widgets.hay(app)); val g = app.repo.gustos
        runBlocking { app.repo.cargar() }; val e = app.repo.estado.value!!; g.favoritos.value = emptySet(); g.campanas.value = emptySet()
        val sin = runBlocking { Widgets.alDia(app) }!!; assertFalse(sin.propios); assertTrue(sin.partidos.all { it.estado == "pre" })
        val t = System.currentTimeMillis() / 1000; val p = e.partidos.first { !it.jugado && !it.aplazado && it.inicio != null && it.inicio!! in t + 7200..t + 20 * 86400 }
        g.favoritos.value = setOf(p.local); val r = runBlocking { Widgets.alDia(app) }!!; g.favoritos.value = emptySet()
        assertTrue(r.propios); assertTrue(r.partidos.all { p.local == it.local || p.local == it.visita }); val x = r.partidos.first { it.clave == e.clave(p) }; assertEquals(100, x.pct.sum()); assertEquals(r, Widgets.leer(app))
        assertNotNull(shadowOf(m).getViewFor(ids[0])); assertNotNull(shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.firstOrNull { shadowOf(it.operation).savedIntent.component?.className == Reloj::class.java.name })
        File(app.filesDir, "widgets.json").delete()
    }
    /** Lee de verdad un partido que ya terminó, como si se estuviera jugando ahora. Solo con FUCHIBOL_RED=1. */
    @Test fun conLaFuente() {
        Assume.assumeTrue(System.getenv("FUCHIBOL_RED") == "1"); shadowOf(AppWidgetManager.getInstance(app)).createWidgets(WidgetPartidos::class.java, R.layout.w_solo, 1)
        val q = Vivos.equivalencias(app).equipos; val v = (1L..6L).firstNotNullOf { d -> Vivos.dia(LocalDate.now().minusDays(d)).firstOrNull { it.terminado && it.local.id in q && it.visita.id in q } }
        val t = System.currentTimeMillis() / 1000; val e = clasico.copy(local = q.getValue(v.local.id), visita = q.getValue(v.visita.id), id = v.id, inicio = t - 3600, dia = (v.inicio / 86400).toInt())
        File(app.filesDir, "widgets.json").writeText(lleno.copy(partidos = listOf(e)).aTexto()); runBlocking { Widgets.buscar(app) }
        val x = Widgets.leer(app)!!.partidos.single(); assertEquals(listOf("post", v.local.goles, v.visita.goles), listOf(x.estado, x.gl, x.gv)); File(app.filesDir, "widgets.json").delete()
    }
    /** Las imágenes del selector de widgets de Android (res/drawable-nodpi/w_vista_*), con las iniciales en lugar de los escudos. */
    @Test fun vistas() {
        runBlocking { app.repo.cargar() }; Escudos.activo = false; val t = SizeF(340f, 176f); val r = lleno.copy(grupos = listOf(grupo))
        captura("vista_partidos", t, { it.partidos(r, t) }, 1); captura("vista_polla", t, { it.polla(r, t, null, 1) }, 1)
    }
    @Test fun registrados() {
        val l = AppWidgetManager.getInstance(app); val pm = app.packageManager
        for (k in listOf(WidgetPartidos::class.java, WidgetPolla::class.java)) assertFalse(pm.getReceiverInfo(ComponentName(app, k), 0).exported); assertNotNull(l)
    }
    /** El toque abre el partido, el grupo o el selector de equipos, aunque la app esté recién instalada. */
    @Test fun aDondeLleva() {
        app.repo.gustos.favoritos.value = emptySet(); runBlocking { app.repo.cargar() }; val v = Modelo(app); v.abrirEquipos(); assertEquals(Ruta.Elegir(2), v.rutas.last()); v.abrirGrupo("NOEXISTE"); assertEquals(3, v.pestana); assertTrue(v.rutas.isEmpty())
    }
}
