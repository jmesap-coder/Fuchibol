package com.fuchibol.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuchibol.app.R
import com.fuchibol.app.datos.*
import java.io.File

/** Le entrega el APK al instalador de Android, que pide confirmar. Si falta el permiso para instalar desde Fuchibol, Android mismo lleva a darlo. */
fun instalar(c: Context, apk: File): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.archivos", apk)
    c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

private fun megas(b: Long) = "%.1f MB".format(java.util.Locale("es", "CO"), b / 1_000_000.0)

/** Arriba en Partidos: hay una versión nueva. "Ahora no" la esconde unos días; en Ajustes sigue a la mano. */
@Composable
fun TarjetaVersion(vm: Modelo, v: Version) = Column(Modifier.fillMaxWidth().background(C.hoja).padding(MARGEN, 16.dp)) {
    Text("Hay una versión nueva", style = T.cifra(22), modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(4.dp)); CuerpoVersion(vm, v, alPosponer = vm::posponerVersion)
}

@Composable
private fun CuerpoVersion(vm: Modelo, v: Version, alPosponer: (() -> Unit)? = null) {
    val c = LocalContext.current; val d by vm.versiones.descarga.collectAsStateWithLifecycle(); var sinInstalador by remember { mutableStateOf(false) }
    fun poner(f: File) { sinInstalador = !instalar(c, f) }
    Text("Fuchibol ${v.nombre} · ${megas(v.tamano)}", style = T.medio)
    for (n in v.novedades) Row(Modifier.padding(top = 4.dp)) { Text("•", style = T.nota, color = C.suave); Spacer(Modifier.width(8.dp)); Text(n, style = T.nota, color = C.suave) }
    Spacer(Modifier.height(12.dp))
    val x = d
    if (x is Descarga.Bajando) {
        Medidor(x.porciento / 100.0, Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Text("Descargando… ${x.porciento}%", style = T.nota, color = C.suave)
        return
    }
    val falla = (x as? Descarga.Fallo)?.texto ?: if (sinInstalador) "Este teléfono no dejó abrir el instalador." else null
    if (falla != null) { Text(falla, style = T.nota, color = C.mal, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }); Spacer(Modifier.height(8.dp)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (alPosponer != null) BotonLinea("Ahora no", Modifier.weight(1f)) { alPosponer() }
        Boton(when (x) { is Descarga.Lista -> "Instalar"; is Descarga.Fallo -> "Reintentar"; else -> "Actualizar" }, Modifier.weight(1f)) { if (x is Descarga.Lista && x.apk.exists()) poner(x.apk) else vm.bajarVersion(::poner) }
    }
    Spacer(Modifier.height(8.dp))
    Text(if (x is Descarga.Lista) "Ya se descargó. Android te pedirá confirmar. La primera vez también te pide permitir que Fuchibol instale aplicaciones." else "Conservas tus equipos, marcadores y grupos.", style = T.nota, color = C.suave)
}

@Composable
fun SeccionVersion(vm: Modelo) {
    val c = LocalContext.current; val v by vm.versiones.nueva.collectAsStateWithLifecycle(); val q by vm.versiones.consulta.collectAsStateWithLifecycle()
    Seccion("Versión de la app") {
        Text("Tienes Fuchibol ${remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName }}.", style = T.medio)
        val x = v
        if (x != null) { Spacer(Modifier.height(10.dp)); CuerpoVersion(vm, x) }
        else {
            Text(when (q) { Consulta.BUSCANDO -> "Buscando una versión nueva…"; Consulta.AL_DIA -> "Es la última que hay."; Consulta.SIN_RESPUESTA -> "No se pudo revisar. Inténtalo más tarde."
                else -> "Cuando salga otra, la app te avisa y la descarga desde aquí." }, style = T.nota, color = C.suave, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Spacer(Modifier.height(14.dp)); BotonLinea("Buscar versión nueva", Modifier.fillMaxWidth(), R.drawable.ic_refrescar) { if (q != Consulta.BUSCANDO) vm.buscarVersion() }
        }
        val g = vm.repo.gustos; val quiere by g.avisosVersion.collectAsStateWithLifecycle(); var puede by remember { mutableStateOf(AvisoPermiso.concedido(c)) }
        LifecycleResumeEffect(Unit) { puede = AvisoPermiso.concedido(c); onPauseOrDispose { } }
        val con = conPermiso(vm, alResultar = { puede = AvisoPermiso.concedido(c) }, encender = { g.ponerAvisosVersion(true) }); val si = quiere && puede
        Spacer(Modifier.height(10.dp)); Linea()
        Interruptor("Avisarme cuando salga otra", if (puede) "Llega como notificación, aunque la app esté cerrada." else "Falta permitir las notificaciones de Fuchibol.", si) { if (si) g.ponerAvisosVersion(false) else con {} }
    }
}
