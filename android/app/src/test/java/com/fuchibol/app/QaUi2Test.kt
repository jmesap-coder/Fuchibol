package com.fuchibol.app

import android.Manifest
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.Partido
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.juego.Cruce
import com.fuchibol.app.juego.cruce
import com.fuchibol.app.motor.Torneo
import com.fuchibol.app.ui.Aplicacion
import com.fuchibol.app.ui.FiltroPartidos
import com.fuchibol.app.ui.Modelo
import com.fuchibol.app.ui.Ruta
import com.fuchibol.app.ui.Tema
import com.fuchibol.app.ui.enRangoCalendario
import com.fuchibol.app.ui.fechaCabecera
import com.fuchibol.app.vivo.Vivos
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Aceptación funcional de UI-2 (navegación por fecha y filtros) por la UI real, sin dispositivo.
 *
 * Complementa (no copia) a Ui2Test: aquí los flujos cruzan UI-1 y UI-2 (tarjeta/onboarding ↔
 * filtros/fecha), la campana marcada desde el detalle alimenta "Con campana", la fecha persistida
 * sin partidos no cae en silencio a otro día, y el salto desde detalle se prueba también con un
 * partido hipotético (sin fecha de calendario) y con filtro de "Mis equipos".
 *
 * Cubre el Reporte.md L110-117: Hoy, fecha visible, calendario, recordar la última fecha, chips
 * Todos/Mis equipos/Con campana, próximo de mis equipos, vacío con salida, salto desde detalle.
 * El checklist manual de dispositivo sigue en /tmp/fuchibol-qa/plan-ui.md §10.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class QaUi2Test {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: App
    private val permiso = Manifest.permission.POST_NOTIFICATIONS

    @Before fun instalacionLimpia() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("gustos", Context.MODE_PRIVATE).edit().clear().commit()
        val g = app.repo.gustos
        g.favoritos.value = emptySet()
        g.avisos.value = false
        g.campanas.value = emptySet()
        g.onboardingVisto.value = false
        g.permisoPedido = false
        shadowOf(app).denyPermissions(permiso)
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permiso, false)
    }

    private fun modelo(): Modelo {
        val m = Modelo(app)
        val fin = System.currentTimeMillis() + 30000
        while (m.repo.estado.value == null && System.currentTimeMillis() < fin) {
            ShadowLooper.idleMainLooper(); Thread.sleep(20)
        }
        assertNotNull("El estado debe cargar desde los assets", m.repo.estado.value)
        return m
    }

    private fun montar(vm: Modelo) {
        regla.setContent { Tema(1) { Aplicacion(vm) } }
        asentar()
    }

    private fun asentar() {
        regla.waitForIdle(); Thread.sleep(250); ShadowLooper.idleMainLooper(); regla.waitForIdle()
    }

    private fun tocarTexto(t: String) {
        regla.onNodeWithText(t).performClick()
        asentar()
    }

    private fun existeTexto(t: String): Boolean = regla.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

    private fun existeDesc(d: String, substring: Boolean = false): Boolean =
        regla.onAllNodesWithContentDescription(d, substring = substring).fetchSemanticsNodes().isNotEmpty()

    /**
     * Selecciona un día en el DatePicker de Material3. Sus celdas son clicables con la fecha
     * formateada como texto (y/o contentDescription); el número de día se busca como subcadena.
     */
    private fun tocarDiaDelCalendario(dia: LocalDate) {
        val n = dia.dayOfMonth.toString()
        // Solo dentro del diálogo: la pantalla de fondo también tiene nodos clicables que contienen
        // "15" (horas, filas de partidos) y un clic fuera cerraría el calendario.
        val dentro = hasAnyAncestor(isDialog()) and hasClickAction()
        val porTexto = hasText(n, substring = true) and dentro
        if (regla.onAllNodes(porTexto).fetchSemanticsNodes().isNotEmpty()) {
            regla.onAllNodes(porTexto).onFirst().performClick()
        } else {
            regla.onAllNodes(hasContentDescription(n, substring = true) and dentro).onFirst().performClick()
        }
        asentar()
    }

    private fun hoy(): LocalDate = LocalDate.now()

    /** Un equipo conocido con próximo partido no jugado dentro del rango visible, y su fecha. */
    private fun equipoConProximo(m: Modelo): Triple<String, LocalDate, Partido> {
        val e = m.repo.estado.value!!; val hoy = hoy()
        val candidatos = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) >= hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
        assertTrue("La semilla debe traer partidos futuros en rango", candidatos.isNotEmpty())
        val equipo = listOf("ESP|Real Madrid", "ESP|Barcelona", "ENG|Arsenal", "COL|Millonarios")
            .firstOrNull { t -> candidatos.any { it.local == t || it.visita == t } }
            ?: candidatos.first().local
        val suyos = candidatos.filter { it.local == equipo || it.visita == equipo }.sortedBy { it.fechaLocal(ZONA) }
        assertTrue("El equipo de prueba debe tener próximo partido", suyos.isNotEmpty())
        return Triple(equipo, suyos.first().fechaLocal(ZONA), suyos.first())
    }

    /** Día futuro con dos partidos no jugados, de equipos con nombres distintos, y uno de ellos con hora. */
    private fun diaConDosPartidosYCampana(m: Modelo): Triple<LocalDate, Partido, Partido> {
        val e = m.repo.estado.value!!; val hoy = hoy()
        val divs = Vivos.equivalencias(app).divisiones
        val conHora = e.partidos.filter {
            !it.jugado && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) &&
                it.inicio != null && it.div in divs
        }
        for (a in conHora) {
            for (b in e.partidos) {
                if (b === a || b.jugado || b.fechaLocal(ZONA) != a.fechaLocal(ZONA)) continue
                val claves = setOf(a.local, a.visita, b.local, b.visita)
                if (claves.size != 4) continue
                if (claves.map { e.nombre(it) }.toSet().size != 4) continue
                return Triple(a.fechaLocal(ZONA), a, b)
            }
        }
        error("No hay un día futuro con dos partidos y una campana posible")
    }

    // ---------- UI1-15..19 + UI-2: tarjeta/onboarding → Próximo de mis equipos ----------

    @Test fun onboardingElegirEquipoLlevaAlProximoDeMisEquipos() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!
        val (equipo, esperado, _) = equipoConProximo(m)
        val hoy = hoy()
        montar(m)

        // Regresión UI-1: la tarjeta y la nueva cabecera conviven; sin favoritos no hay "Próximo".
        assertTrue(existeTexto("Elige tus equipos y activa avisos"))
        assertTrue(existeDesc("Fecha seleccionada:", substring = true))
        assertFalse(existeDesc("Ir al próximo partido de mis equipos"))

        // Elegir el equipo desde la tarjeta, pasando por el onboarding real.
        tocarTexto("Elegir equipos")
        assertTrue(existeTexto("Paso 1 de 3"))
        regla.onNodeWithContentDescription("Buscar").performTextReplacement(e.nombre(equipo))
        asentar()
        regla.onNodeWithContentDescription("Elegir ${e.nombre(equipo)}").performScrollTo().performClick()
        asentar()
        tocarTexto("Continuar")
        assertTrue(existeTexto("Paso 2 de 3"))
        tocarTexto("Saltar")
        assertFalse(existeTexto("Paso 2 de 3"))
        assertEquals("El favorito elegido en el onboarding se conserva", setOf(equipo), app.repo.gustos.favoritos.value)
        assertFalse("Al elegir favorito, la tarjeta desaparece", existeTexto("Elige tus equipos y activa avisos"))

        // Ahora aparece el atajo; lleva al próximo partido del favorito, con filtro "Mis equipos".
        val accion = "Ir al próximo partido de mis equipos"
        assertTrue(existeDesc(accion))
        regla.onNodeWithContentDescription(accion).performClick()
        asentar()
        assertEquals(esperado, m.dia)
        assertEquals(FiltroPartidos.MIOS, m.filtro)
        assertEquals("La fecha del atajo queda guardada", esperado, app.repo.gustos.diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, esperado)}. Abrir calendario"))
        assertTrue("Debe verse un partido del equipo favorito", existeTexto(e.nombre(equipo)))
    }

    // ---------- UI2-06, 07, 05: fecha guardada sin partidos + vacío con salida + Hoy ----------

    @Test fun fechaGuardadaSinPartidosSeRespetaYElVacioTieneSalidaAHoy() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = hoy()
        val conPartidos = e.partidos.map { it.fechaLocal(ZONA) }.toSet()
        val sinPartidos = generateSequence(hoy.minusDays(150)) { it.plusDays(1) }.take(271)
            .first { it !in conPartidos && it != hoy }
        app.repo.gustos.guardarDia(sinPartidos)
        val m2 = modelo()
        assertEquals("La fecha guardada explícita se respeta al arrancar", sinPartidos, m2.dia)
        m2.elegirDia(sinPartidos)

        montar(m2)
        assertTrue("Un día sin partidos debe decirlo, no saltar en silencio", existeTexto("No hay partidos este día"))
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, sinPartidos)}. Abrir calendario"))
        assertTrue("El vacío debe ofrecer salida", existeTexto("Ir a hoy"))

        tocarTexto("Ir a hoy")
        assertEquals("El botón del vacío vuelve a hoy", hoy, m2.dia)
        assertEquals(hoy, app.repo.gustos.diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, hoy)}. Abrir calendario"))
        // Si hoy no tiene partidos, el vacío honesto sigue; si tiene, la lista. En ambos casos no hay salto silencioso.
        if (hoy !in conPartidos) assertTrue(existeTexto("No hay partidos este día"))
    }

    // ---------- UI2-01, 03, 06: calendario desde el bloque de fecha, cancelar y seleccionar ----------

    @Test fun calendarioDesdeLaFechaSeCancelaYSeleccionaOtroDia() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = hoy()
        val dia = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) >= hoy && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
            .map { it.fechaLocal(ZONA) }.minOrNull() ?: hoy.plusDays(1)
        m.elegirDia(dia)
        montar(m)

        // Abrir desde el bloque de fecha (no solo desde el icono) y cancelar: no cambia nada.
        regla.onNodeWithContentDescription("Fecha seleccionada:", substring = true).performClick(); asentar()
        assertTrue(existeTexto("Elige una fecha"))
        tocarTexto("Cancelar")
        assertFalse(existeTexto("Elige una fecha"))
        assertEquals(dia, m.dia)
        assertEquals(dia, app.repo.gustos.diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, dia)}. Abrir calendario"))

        // Abrir con el icono y elegir otro día del mes mostrado, dentro del rango.
        regla.onNodeWithContentDescription("Elegir fecha en el calendario").performClick(); asentar()
        val objetivo = listOf(15, 16, 14, 17, 13, 18, 12, 19, 11, 20)
            .map { dia.withDayOfMonth(it) }
            .first { it != dia && enRangoCalendario(it, hoy) }
        // Material3 DatePicker representa cada día con contentDescription de fecha completa (p. ej.
        // "Saturday, January 15, 2027"); el número de día solo está ahí, no como texto clicable.
        tocarDiaDelCalendario(objetivo)
        tocarTexto("Aceptar")
        assertFalse(existeTexto("Elige una fecha"))
        assertEquals("El día elegido en el calendario es el nuevo día", objetivo, m.dia)
        assertEquals("El día elegido a mano se persiste", objetivo, app.repo.gustos.diaGuardado())
        assertEquals(objetivo, Gustos(app).diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, objetivo)}. Abrir calendario"))
        val tienePartidos = e.partidos.any { it.fechaLocal(ZONA) == objetivo }
        if (!tienePartidos) assertTrue("Si el día elegido no tiene partidos, debe verse el vacío", existeTexto("No hay partidos este día"))

        // El botón "Hoy" de la cabecera (contentDescription propia) vuelve a hoy y lo persiste.
        regla.onNodeWithContentDescription("Ir a hoy").performClick(); asentar()
        assertEquals(hoy, m.dia)
        assertEquals(hoy, app.repo.gustos.diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, hoy)}. Abrir calendario"))
    }

    // ---------- UI2-01, 03, 06: la tira de días sigue navegando y persiste ----------

    @Test fun tiraDeDiasCambiaLaFechaYPersiste() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = hoy()
        val dias = e.partidos.map { it.fechaLocal(ZONA) }.filter { enRangoCalendario(it, hoy) }.distinct().sorted()
        val i = dias.indexOfFirst { it >= hoy }.coerceAtLeast(0)
        val d1 = dias[i]
        val d2 = dias.getOrNull(i + 1) ?: dias[i - 1]
        m.elegirDia(d1)
        montar(m)

        // La etiqueta "d MMM" de cada día de la tira es única y el día siguiente está a la vista.
        val etiqueta = d2.format(DateTimeFormatter.ofPattern("d MMM", Locale("es", "CO"))).replace(".", "")
        regla.onNodeWithText(etiqueta).performClick(); asentar()
        assertEquals("Tocar un día de la tira cambia la fecha", d2, m.dia)
        assertEquals("El día tocado en la tira se persiste", d2, app.repo.gustos.diaGuardado())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, d2)}. Abrir calendario"))
    }

    // ---------- UI2-10, 05, 11: campana marcada desde el detalle alimenta "Con campana" ----------

    @Test fun campanaDesdeElDetalleAlimentaElFiltroConCampana() {
        shadowOf(app).grantPermissions(permiso)
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!
        val (dia, a, b) = diaConDosPartidosYCampana(m)
        m.elegirDia(dia)
        montar(m)

        // Sin campanas: el filtro vacío lo dice y ofrece "Ver todos" (no un vacío mudo).
        regla.onNodeWithText("Con campana").performScrollTo().performClick(); asentar()
        assertEquals(FiltroPartidos.CAMPANA, m.filtro)
        assertTrue(existeTexto("No hay partidos con campana este día"))
        assertTrue(existeTexto("Ver todos"))
        tocarTexto("Ver todos")
        assertEquals(FiltroPartidos.TODOS, m.filtro)
        assertTrue(existeTexto(e.nombre(a.local)))

        // Marcar la campana del partido a desde su detalle (no es favorito de nadie).
        assertTrue(app.repo.gustos.favoritos.value.isEmpty())
        regla.runOnIdle { m.ir(Ruta.Partido(a.cruce(e))) }
        asentar()
        val marcar = "Avisarme de goles, penaltis y rojas de este partido"
        assertTrue("El detalle debe ofrecer la campana", existeDesc(marcar))
        regla.onNodeWithContentDescription(marcar).performClick(); asentar()
        val clave = Vivos.campana(a.local, a.visita, a.dia)
        assertTrue("La campana explícita debe quedar guardada", clave in app.repo.gustos.campanas.value)
        regla.runOnIdle { m.volver() }
        asentar()

        // "Con campana" muestra solo el partido marcado, aunque no sea de un equipo favorito.
        regla.onNodeWithText("Con campana").performScrollTo().performClick(); asentar()
        assertEquals(FiltroPartidos.CAMPANA, m.filtro)
        assertTrue("El partido con campana debe verse", existeTexto(e.nombre(a.local)))
        assertFalse("El partido sin campana no debe verse con el filtro", existeTexto(e.nombre(b.local)))

        // "Todos" recupera la lista completa del día.
        tocarTexto("Todos")
        assertEquals(FiltroPartidos.TODOS, m.filtro)
        assertTrue(regla.estaEnLaLista(e.nombre(a.local)))
        assertTrue(regla.estaEnLaLista(e.nombre(b.local)))
    }

    // ---------- UI1-15..18 + UI-2: tarjeta y atajo reaccionan al favorito sin recargar ----------

    @Test fun tarjetaYProximoReaccionanAlAgregarYQuitarElFavorito() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo()
        val (equipo, _, _) = equipoConProximo(m)
        montar(m)

        assertTrue("Sin favoritos: tarjeta", existeTexto("Elige tus equipos y activa avisos"))
        assertFalse("Sin favoritos: no hay Próximo", existeDesc("Ir al próximo partido de mis equipos"))

        regla.runOnIdle { app.repo.gustos.alternar(equipo) }; asentar()
        assertFalse("Con favorito: la tarjeta desaparece", existeTexto("Elige tus equipos y activa avisos"))
        assertTrue("Con favorito con próximo partido: aparece el atajo", existeDesc("Ir al próximo partido de mis equipos"))

        regla.runOnIdle { app.repo.gustos.alternar(equipo) }; asentar()
        assertTrue("Al quitar el favorito: vuelve la tarjeta", existeTexto("Elige tus equipos y activa avisos"))
        assertFalse("Al quitar el favorito: desaparece el atajo", existeDesc("Ir al próximo partido de mis equipos"))
    }

    // ---------- UI2-14, 15: salto desde detalle con reset de filtro y partido hipotético ----------

    @Test fun saltoDesdeDetalleReseteaFiltroYUnHipoteticoNoOfreceSalto() {
        app.repo.gustos.marcarOnboardingVisto()
        val m = modelo(); val e = m.repo.estado.value!!; val hoy = hoy()

        // Un cruce hipotético (amistoso entre clubes) no tiene fecha de calendario: no ofrece salto.
        regla.runOnIdle { m.ir(Ruta.Partido(Cruce("ESP|Real Madrid", "ESP|Barcelona", Torneo.AMISTOSO))) }
        montar(m)
        asentar()
        assertTrue("El detalle hipotético debe abrirse", existeDesc("Compartir"))
        assertFalse("Un partido sin fecha de calendario no debe ofrecer salto", existeDesc("Ver los partidos de esa fecha"))
        regla.runOnIdle { m.volver() }
        asentar()

        // Un partido real futuro, con filtro "Mis equipos" activo: el salto lo resetea y lleva a su fecha.
        val p = e.partidos.filter { !it.jugado && it.fechaLocal(ZONA) > hoy && enRangoCalendario(it.fechaLocal(ZONA), hoy) }
            .minByOrNull { it.fechaLocal(ZONA) }
        assertNotNull("Debe haber un partido futuro en rango", p)
        m.filtro = FiltroPartidos.MIOS
        regla.runOnIdle { m.ir(Ruta.Partido(p!!.cruce(e))) }
        asentar()
        val salto = "Ver los partidos de esa fecha"
        assertTrue("El detalle de un partido en rango debe ofrecer salto", existeDesc(salto))
        regla.onNodeWithContentDescription(salto).performClick(); asentar()
        assertEquals("El salto quita el filtro que podría esconder el partido", FiltroPartidos.TODOS, m.filtro)
        assertEquals(p!!.fechaLocal(ZONA), m.dia)
        assertEquals("El salto vuelve a Inicio", 0, m.pestana)
        assertTrue("El salto no deja el detalle en la pila", m.rutas.isEmpty())
        assertTrue(existeDesc("Fecha seleccionada: ${fechaCabecera(hoy, p!!.fechaLocal(ZONA))}. Abrir calendario"))
        assertTrue("El partido debe verse en la lista de su fecha", regla.estaEnLaLista(e.nombre(p!!.local)))
    }
}
