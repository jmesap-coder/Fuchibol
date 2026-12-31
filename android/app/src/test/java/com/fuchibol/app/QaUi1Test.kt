package com.fuchibol.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fuchibol.app.datos.ZONA
import com.fuchibol.app.ui.Aplicacion
import com.fuchibol.app.ui.Modelo
import com.fuchibol.app.ui.NotificacionPrueba
import com.fuchibol.app.ui.Ruta
import com.fuchibol.app.ui.Tema
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowLooper

/**
 * Aceptación funcional de UI-1 (activación inicial) por la UI real, sin dispositivo.
 *
 * Complementa (no copia) a UiCambiosTest: aquí los flujos se recorren de punta a punta y el
 * resultado del diálogo de permiso se entrega a la Activity con onRequestPermissionsResult,
 * como haría Android. Los casos unitarios puros de permiso y notificación ya están en
 * UiCambiosTest y no se repiten.
 *
 * Criterios del Reporte.md L101-108. El diálogo real del sistema, los ajustes reales y la
 * bandeja de notificaciones quedan para el checklist manual (/tmp/fuchibol-qa/plan-ui.md).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class QaUi1Test {
    @get:Rule val regla = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: App
    private val permiso = Manifest.permission.POST_NOTIFICATIONS

    @Before fun instalacionLimpia() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("gustos", Context.MODE_PRIVATE).edit().clear().commit()
        val g = app.repo.gustos
        g.favoritos.value = emptySet()
        g.avisos.value = false
        g.clases.value = 31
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
        // Evita que Partidos dispare la consulta de marcadores de hoy durante la prueba.
        val e = m.repo.estado.value!!
        m.dia = e.partidos.filter { !it.jugado }.map { it.fechaLocal(ZONA) }.firstOrNull { it > LocalDate.now() } ?: LocalDate.now().plusDays(3)
        return m
    }

    private fun montar(vm: Modelo) {
        regla.setContent { Tema(1) { Aplicacion(vm) } }
        regla.waitForIdle()
    }

    /** Simula el arranque de MainActivity: onStart -> alAbrir -> abrirSiCorresponde. */
    private fun abrirApp(vm: Modelo) {
        regla.runOnIdle { vm.abrirSiCorresponde() }
        regla.waitForIdle()
    }

    private fun tocarTexto(t: String) {
        regla.onNodeWithText(t).performClick()
        regla.waitForIdle()
    }

    /**
     * Busca por nombre y elige la fila por prefijo. Los equipos usados en esta suite
     * (Colombia, Real Madrid, Chelsea, Tottenham) tienen nombre único, así que el selector
     * sobrevive a que UI-3 añada liga/país a los homónimos ("Elegir Liverpool, …").
     */
    private fun elegirEquipo(nombre: String) {
        regla.onNodeWithContentDescription("Buscar").performTextReplacement(nombre)
        regla.waitForIdle()
        regla.onNodeWithContentDescription("Elegir $nombre", substring = true).performScrollTo().performClick()
        regla.waitForIdle()
    }

    /**
     * Espera a que se haya lanzado una solicitud nueva. [previa] es la solicitud anterior (si la hay):
     * el shadow conserva la última, así que sin comparar identidad no se distingue un segundo intento.
     */
    private fun esperarSolicitud(previa: ShadowActivity.PermissionsRequest? = null): ShadowActivity.PermissionsRequest {
        val fin = System.currentTimeMillis() + 8000
        var r = shadowOf(regla.activity).lastRequestedPermission
        while ((r == null || r === previa) && System.currentTimeMillis() < fin) {
            ShadowLooper.idleMainLooper(); Thread.sleep(20)
            r = shadowOf(regla.activity).lastRequestedPermission
        }
        assertNotNull("Debe lanzarse la solicitud del permiso", r)
        assertTrue("Debe lanzarse una solicitud nueva", r !== previa)
        return r!!
    }

    private fun esperarHasta(cond: () -> Boolean) {
        val fin = System.currentTimeMillis() + 8000
        while (!cond() && System.currentTimeMillis() < fin) { ShadowLooper.idleMainLooper(); Thread.sleep(20) }
        assertTrue("Tiempo de espera agotado", cond())
    }

    /** Entrega a la Activity el resultado que Android devolvería desde el diálogo del permiso. */
    private fun entregarPermiso(concedido: Boolean, explicar: Boolean, previa: ShadowActivity.PermissionsRequest? = null) {
        val req = esperarSolicitud(previa)
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permiso, explicar)
        if (concedido) shadowOf(app).grantPermissions(permiso) else shadowOf(app).denyPermissions(permiso)
        val resultado = if (concedido) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        regla.runOnUiThread {
            regla.activity.onRequestPermissionsResult(req.requestCode, req.requestedPermissions, intArrayOf(resultado))
        }
        regla.waitForIdle()
        // El callback puede encolarse en el looper principal; se bombea como en la app real.
        ShadowLooper.idleMainLooper(); Thread.sleep(200); regla.waitForIdle()
    }

    /**
     * El diálogo del sistema pausa la Activity y la reanuda al cerrarse; al volver,
     * LifecycleResumeEffect vuelve a leer el permiso. Se simula la vuelta del diálogo.
     */
    private fun volverDelDialogo() {
        regla.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        regla.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        regla.waitForIdle()
        ShadowLooper.idleMainLooper(); Thread.sleep(150); regla.waitForIdle()
    }

    // ---------- UI1-01..05, 07..09, 13, 15, 17, 19, 20: flujo completo con permiso concedido ----------

    @Test fun flujoCompletoInstalacionLimpiaConPermisoYNotificacionDePrueba() {
        val vm = modelo()
        montar(vm)
        abrirApp(vm)

        // 1) Instalación limpia: onboarding de 3 pasos, saltable, sin permiso automático.
        regla.onNodeWithText("Paso 1 de 3").assertExists()
        regla.onNodeWithText("Saltar").assertExists()
        assertNull("Abrir la app no debe pedir permiso", shadowOf(regla.activity).lastRequestedPermission)
        assertFalse(vm.repo.gustos.avisos.value)
        regla.onNodeWithText("Continuar").assertExists().assertIsNotEnabled()

        // 2) Elegir 1-3 equipos o selecciones; el cuarto no entra.
        elegirEquipo("Colombia")
        regla.onNodeWithText("Elegidos (1 de 3)").assertExists()
        elegirEquipo("Real Madrid")
        elegirEquipo("Chelsea")
        regla.onNodeWithText("Elegidos (3 de 3)").assertExists()
        // Cuarto equipo con nombre único (Tottenham): no entra y se explica el límite.
        elegirEquipo("Tottenham")
        regla.onNodeWithText("Puedes elegir hasta 3 equipos. Quita uno para agregar otro.").assertExists()
        regla.onNodeWithText("Elegidos (3 de 3)").assertExists()
        regla.onNodeWithContentDescription("Elegir Tottenham", substring = true).assertExists()
        assertTrue("Nada se guarda hasta Continuar", vm.repo.gustos.favoritos.value.isEmpty())

        tocarTexto("Continuar")
        regla.onNodeWithText("Paso 2 de 3").assertExists()
        assertEquals(setOf("Colombia", "ESP|Real Madrid", "ENG|Chelsea"), vm.repo.gustos.favoritos.value)

        // 3) El paso 2 explica qué se avisa y pide permiso con contexto, no solo.
        regla.onNodeWithText("Avisos de tus equipos").assertExists()
        regla.onNodeWithText("Goles, con autor y minuto").assertExists()
        regla.onNodeWithText("Inicio y final del partido").assertExists()
        assertNull("Entrar al paso 2 no pide permiso", shadowOf(regla.activity).lastRequestedPermission)

        tocarTexto("Permitir avisos")
        val pedido = esperarSolicitud()
        assertTrue("Debe solicitar POST_NOTIFICATIONS", pedido.requestedPermissions.contains(permiso))
        assertTrue("Queda registrado que ya se pidió", vm.repo.gustos.permisoPedido)
        entregarPermiso(concedido = true, explicar = true)

        // 4) Al conceder se activan avisos y se llega al paso 3.
        regla.onNodeWithText("Paso 3 de 3").assertExists()
        regla.onNodeWithText("Prueba un aviso").assertExists()
        assertTrue("Conceder el permiso activa los avisos", vm.repo.gustos.avisos.value)

        // 5) Notificación de prueba real (sombra), con canal y textos propios; no simula un gol.
        tocarTexto("Enviar aviso de prueba")
        regla.onNodeWithText("Aviso de prueba enviado. Revisa tu barra de notificaciones.").assertExists()
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        val n = nm.getNotification(NotificacionPrueba.ETIQUETA, NotificacionPrueba.ID)
        assertNotNull("Debe publicarse la notificación de prueba en su tag e id", n)
        assertEquals(App.CANAL, n!!.channelId)
        val titulo = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val texto = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("El título debe anunciar que es una prueba: $titulo", titulo.contains("Prueba", ignoreCase = true))
        assertTrue("El título debe hablar de los avisos: $titulo", titulo.contains("avisos", ignoreCase = true))
        assertTrue("El texto debe explicar qué se avisará: $texto", texto.contains("Goles", ignoreCase = true) && texto.contains("penaltis", ignoreCase = true))
        assertFalse("No debe simular un gol: $titulo / $texto", (titulo + " " + texto).contains("Gol de", ignoreCase = true))
        assertNotNull("El canal de avisos debe existir", app.getSystemService(NotificationManager::class.java).getNotificationChannel(App.CANAL))

        // 6) Cerrar: onboarding visto, favoritos y avisos persistidos; la tarjeta desaparece.
        tocarTexto("Listo")
        regla.onNodeWithText("Paso 3 de 3").assertDoesNotExist()
        assertTrue(vm.repo.gustos.onboardingVisto.value)
        assertEquals(setOf("Colombia", "ESP|Real Madrid", "ENG|Chelsea"), vm.repo.gustos.favoritos.value)
        assertTrue(vm.repo.gustos.avisos.value)
        assertTrue(vm.rutas.none { it == Ruta.Onboarding })
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertDoesNotExist()

        // 7) Un relanzamiento (lectura nueva de preferencias) no vuelve a abrir la activación.
        val g2 = Gustos(app)
        assertTrue("Onboarding visto debe persistir", g2.onboardingVisto.value)
        assertEquals("Los favoritos deben persistir", setOf("Colombia", "ESP|Real Madrid", "ENG|Chelsea"), g2.favoritos.value)
        assertTrue("Los avisos deben persistir", g2.avisos.value)
        abrirApp(vm)
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
    }

    // ---------- UI1-01..03, 15, 23: saltar en el paso 1 ----------

    @Test fun saltarEnPasoUnoNoDejaRastroNiPidePermiso() {
        val vm = modelo()
        montar(vm)
        abrirApp(vm)
        regla.onNodeWithText("Paso 1 de 3").assertExists()

        tocarTexto("Saltar")
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
        assertTrue("La decisión de saltar persiste", vm.repo.gustos.onboardingVisto.value)
        assertTrue("Saltar no elige equipos", vm.repo.gustos.favoritos.value.isEmpty())
        assertFalse("Saltar no activa avisos", vm.repo.gustos.avisos.value)
        assertTrue("No debe quedar la ruta de onboarding", vm.rutas.none { it == Ruta.Onboarding })
        assertNull("Saltar no pide permiso", shadowOf(regla.activity).lastRequestedPermission)
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()

        // Reabrir no relanza la activación; la tarjeta sigue porque no hay favoritos.
        abrirApp(vm)
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        assertNull(shadowOf(regla.activity).lastRequestedPermission)
    }

    // ---------- UI1-02 (paso 2), 20: saltar a mitad conserva lo elegido ----------

    @Test fun saltarEnPasoDosConservaLoElegidoYSale() {
        val vm = modelo()
        montar(vm)
        abrirApp(vm)
        elegirEquipo("Colombia")
        tocarTexto("Continuar")
        regla.onNodeWithText("Paso 2 de 3").assertExists()

        tocarTexto("Saltar")
        regla.onNodeWithText("Paso 2 de 3").assertDoesNotExist()
        assertEquals("Lo elegido en el paso 1 se conserva al saltar", setOf("Colombia"), vm.repo.gustos.favoritos.value)
        assertTrue(vm.repo.gustos.onboardingVisto.value)
        assertFalse("Saltar no activa avisos", vm.repo.gustos.avisos.value)
        assertTrue(vm.rutas.none { it == Ruta.Onboarding })
    }

    // ---------- UI1-10, 11, 12, 14: denegar una vez y denegación permanente ----------

    @Test fun denegarNoEntraEnBucleYLaDenegacionPermanenteLlevaAAjustes() {
        val vm = modelo()
        montar(vm)
        abrirApp(vm)
        elegirEquipo("Colombia")
        tocarTexto("Continuar")

        // Primera denegación: el sistema aún puede mostrar el diálogo.
        tocarTexto("Permitir avisos")
        entregarPermiso(concedido = false, explicar = true)
        volverDelDialogo()
        regla.onNodeWithText("Paso 2 de 3").assertExists()
        regla.onNodeWithText("No se concedió el permiso. Puedes intentarlo de nuevo o continuar sin avisos.").assertExists()
        regla.onNodeWithText("Volver a intentar").assertExists()
        regla.onNodeWithText("Notificaciones bloqueadas").assertDoesNotExist()
        assertFalse("Denegar no debe activar avisos", vm.repo.gustos.avisos.value)

        // Segunda denegación, ya sin posibilidad de diálogo: denegación permanente.
        val primeraSolicitud = shadowOf(regla.activity).lastRequestedPermission
        tocarTexto("Volver a intentar")
        entregarPermiso(concedido = false, explicar = false, previa = primeraSolicitud)
        // Segunda denegación: el sistema ya no ofrece el diálogo. En Robolectric el segundo
        // resultado puede entregarse antes de fijar el rationale; al volver del diálogo
        // (pause/resume, como en un dispositivo) se refresca el estado de permiso.
        volverDelDialogo()
        regla.onNodeWithText("Notificaciones bloqueadas").assertExists()
        regla.onNodeWithText("Volver a intentar").assertDoesNotExist()
        regla.onNodeWithText("Abrir ajustes del sistema").assertExists()
        regla.onNodeWithText("Continuar sin avisos").assertExists()
        assertFalse(vm.repo.gustos.avisos.value)
        val ultimaSolicitud = shadowOf(regla.activity).lastRequestedPermission

        // El botón abre los ajustes del sistema y no lanza otra solicitud de permiso.
        tocarTexto("Abrir ajustes del sistema")
        val ajustes = shadowOf(regla.activity).nextStartedActivity
        assertNotNull("Debe abrirse la pantalla de ajustes del sistema", ajustes)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, ajustes!!.action)
        assertEquals(app.packageName, ajustes.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertTrue("Ajustes debe abrirse como actividad nueva", ajustes.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertSame("Abrir ajustes no debe lanzar otra solicitud de permiso", ultimaSolicitud, shadowOf(regla.activity).lastRequestedPermission)
        regla.onNodeWithText("Paso 2 de 3").assertExists()

        // No hay bucle: se puede continuar sin avisos; el paso 3 no ofrece prueba ni permiso.
        tocarTexto("Continuar sin avisos")
        regla.onNodeWithText("Paso 3 de 3").assertExists()
        regla.onNodeWithText("Enviar aviso de prueba").assertDoesNotExist()
        regla.onNodeWithText("Permitir avisos").assertDoesNotExist()
        regla.onNodeWithText("Abrir ajustes del sistema").assertExists()
        regla.onNodeWithText("Listo").assertExists()
        assertFalse(vm.repo.gustos.avisos.value)
        assertNull(
            "Sin permiso no debe haber notificación de prueba",
            shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(NotificacionPrueba.ETIQUETA, NotificacionPrueba.ID),
        )
        assertFalse("Sin permiso no se puede publicar la prueba", NotificacionPrueba.enviar(app))
        assertSame("Continuar sin avisos no debe pedir permiso", ultimaSolicitud, shadowOf(regla.activity).lastRequestedPermission)
    }

    // ---------- UI1-15..18: tarjeta de Inicio mientras no haya favoritos ----------

    @Test fun tarjetaDeInicioSaleSinFavoritosYVuelveAlQuitarlos() {
        // Activación ya saltada/cerrada: la tarjeta no depende de que la activación se abra.
        app.repo.gustos.marcarOnboardingVisto()
        val vm = modelo()
        montar(vm)

        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        tocarTexto("Elegir equipos")
        regla.onNodeWithText("Paso 1 de 3").assertExists()
        tocarTexto("Saltar")
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()

        regla.runOnIdle { app.repo.gustos.alternar("COL|Millonarios") }
        regla.waitForIdle()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertDoesNotExist()

        regla.runOnIdle { app.repo.gustos.alternar("COL|Millonarios") }
        regla.waitForIdle()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
    }

    // ---------- UI1-03/19: un usuario con equipos no recibe la activación automática ----------

    @Test fun usuarioConFavoritosNoRecibeOnboardingYAlQuitarlosSoloVeLaTarjeta() {
        app.repo.gustos.alternar("COL|Millonarios")
        val vm = modelo()
        montar(vm)
        abrirApp(vm)

        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertDoesNotExist()
        assertTrue("Quien ya tenía equipos no debe recibir el onboarding automático", vm.repo.gustos.onboardingVisto.value)

        // Si los quita, solo queda la tarjeta; el onboarding no se abre solo, pero la tarjeta sí lo ofrece.
        regla.runOnIdle { app.repo.gustos.alternar("COL|Millonarios") }
        regla.waitForIdle()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        abrirApp(vm)
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
        tocarTexto("Elegir equipos")
        regla.onNodeWithText("Paso 1 de 3").assertExists()
    }

    // ---------- UI1-19, 20: persistencia y retorno de la tarjeta ----------

    @Test fun cerrarSinAvisosPersisteYLaTarjetaVuelveSinReabrirOnboarding() {
        val vm = modelo()
        montar(vm)
        abrirApp(vm)
        elegirEquipo("Colombia")
        tocarTexto("Continuar")
        tocarTexto("Continuar sin avisos")
        regla.onNodeWithText("Paso 3 de 3").assertExists()
        tocarTexto("Listo")
        regla.onNodeWithText("Paso 3 de 3").assertDoesNotExist()

        assertEquals(setOf("Colombia"), vm.repo.gustos.favoritos.value)
        assertTrue(vm.repo.gustos.onboardingVisto.value)
        assertFalse(vm.repo.gustos.avisos.value)

        val g2 = Gustos(app)
        assertTrue("Onboarding visto debe persistir", g2.onboardingVisto.value)
        assertEquals("Los favoritos deben persistir", setOf("Colombia"), g2.favoritos.value)

        regla.runOnIdle { app.repo.gustos.alternar("Colombia") }
        regla.waitForIdle()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        abrirApp(vm)
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
    }

    // ---------- UI1-23, 25: un aviso abierto no queda tapado por la activación ----------

    @Test fun abrirPartidoPorAvisoTienePrioridadSobreElOnboarding() {
        val vm = modelo()
        val e = vm.repo.estado.value!!
        val p = e.partidos.firstOrNull { it.div == "E0" && !it.jugado && it.dia > LocalDate.now().toEpochDay() }
        org.junit.Assume.assumeTrue("La semilla debe traer un partido futuro de liga", p != null)
        val clave = "${p!!.local}>${p.visita}>${p.dia}"

        regla.runOnIdle { vm.abrirPartido(clave) }
        esperarHasta { vm.rutas.lastOrNull() is Ruta.Partido }
        regla.runOnIdle { vm.abrirSiCorresponde() }
        regla.waitForIdle()

        assertTrue("El onboarding no debe superponerse al partido", vm.rutas.none { it == Ruta.Onboarding })
        assertTrue(vm.rutas.last() is Ruta.Partido)

        montar(vm)
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
        regla.onNodeWithContentDescription("Compartir").assertExists()
        assertEquals(0, vm.rutas.count { it == Ruta.Onboarding })

        // Al volver, la tarjeta sigue (no hay favoritos) y la activación no se cuela sola.
        regla.runOnIdle { vm.volver() }
        regla.waitForIdle()
        regla.onNodeWithText("Elige tus equipos y activa avisos").assertExists()
        regla.onNodeWithText("Paso 1 de 3").assertDoesNotExist()
    }
}
