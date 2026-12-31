package com.fuchibol.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fuchibol.app.R
import com.fuchibol.app.juego.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MES = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", Locale("es", "CO"))

/** Aciertos del modelo y de la persona, mes a mes: primero el total y luego cada liga o torneo. */
fun LazyListScope.aciertos(vm: Modelo, modelo: List<Resuelto>, propios: List<Resuelto>, e: com.fuchibol.app.datos.Estado) {
    val l = if (vm.mios) propios else modelo; val ahora = YearMonth.now(ZONA_APP)
    // del más nuevo al más viejo; el mes en curso aparece aunque todavía no tenga partidos
    val meses = (l.map { it.mes } + ahora).distinct().sortedDescending(); val mes = if (vm.todosLosMeses) null else vm.mes?.takeIf { it in meses } ?: ahora
    val r = recuento(e, l, mes)
    item(key = "quien") { Segmentos(listOf("Modelo", "Tú"), if (vm.mios) 1 else 0, Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) { vm.mios = it == 1 } }
    item(key = "mes") {
        val i = meses.indexOf(mes)
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Paso(R.drawable.ic_izquierda, "Mes anterior", mes != null && i < meses.lastIndex) { vm.mes = meses[i + 1] }
            Text(mes?.format(MES)?.replaceFirstChar { it.uppercase() } ?: "Todos los meses", style = T.seccion, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
            Paso(R.drawable.ic_derecha, "Mes siguiente", mes != null && i > 0) { vm.mes = meses[i - 1] }
        }
    }
    item(key = "total") {
        Hoja {
            val t = r.total
            if (t.partidos == 0) Text(if (vm.mios) "No tienes pronósticos cerrados en este período." else "Aún no hay partidos terminados en este período.", color = C.suave)
            else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(pct(t.parte), style = T.cifra(40)); Spacer(Modifier.width(12.dp))
                    Text("${t.aciertos} de ${t.partidos} ${if (t.partidos == 1) "resultado acertado" else "resultados acertados"}", style = T.medio, color = C.suave, modifier = Modifier.weight(1f).padding(bottom = 7.dp))
                }
                Spacer(Modifier.height(8.dp)); Medidor(t.parte); Spacer(Modifier.height(10.dp))
                Text("Marcador exacto: ${t.exactos} de ${t.partidos} (${pct(t.parteExactos)}).", style = T.nota, color = C.suave)
            }
            Spacer(Modifier.height(12.dp)); BotonLinea(if (vm.todosLosMeses) "Ver por mes" else "Ver todos los meses", Modifier.fillMaxWidth()) { vm.todosLosMeses = !vm.todosLosMeses }
        }
    }
    for ((titulo, filas) in listOf("Por liga" to r.ligas, "Por torneo" to r.copas)) if (filas.isNotEmpty()) {
        item(key = "t$titulo") { Row(Modifier.fillMaxWidth().padding(16.dp, 18.dp, 16.dp, 8.dp), verticalAlignment = Alignment.Bottom) { Text(titulo, style = T.seccion, modifier = Modifier.weight(1f).semantics { heading() }); Text("Exacto", style = T.chico, color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(56.dp)); Text("Acierto", style = T.chico, color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(60.dp)) } }
        items(filas, key = { "f" + it.div }) { FilaCuenta(it) }
    }
    item(key = "nota") { Nota(if (vm.mios) "Cuenta los pronósticos que guardaste antes de cada partido y ya terminaron." else "Cuenta solo partidos jugados después de entrenar el modelo, con lo que decía antes de cada uno. Las copas se cuentan desde el ${fechaLarga(e.copas.cierre + 1)}. Con pocos partidos, el porcentaje es poco representativo.") }
}

private val ZONA_APP get() = com.fuchibol.app.datos.ZONA

@Composable
private fun Paso(icono: Int, texto: String, activo: Boolean, alTocar: () -> Unit) =
    androidx.compose.material3.IconButton(alTocar, enabled = activo) { Icono(icono, texto, color = if (activo) C.tinta else C.linea) }

@Composable
fun Medidor(p: Double, modifier: Modifier = Modifier) {
    val f = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)
    Box(modifier.fillMaxWidth().height(4.dp).background(C.linea, f)) { Box(Modifier.fillMaxWidth(p.toFloat()).fillMaxHeight().background(C.local, f)) }
}

@Composable
private fun FilaCuenta(c: Cuenta) {
    val e = LocalEstado.current; val b = e.banderaDe(c.div!!)
    Row(Modifier.fillMaxWidth().background(C.hoja).semantics(true) { }.heightIn(min = 56.dp).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(24.dp), Alignment.Center) { if (b != null) Bandera(b, 22.dp) else Icono(R.drawable.ic_copa, null, color = C.suave, tam = 20.dp) }; Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(e.competencia(c.div), style = T.medio, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${c.aciertos} de ${c.partidos}", style = T.chico, color = C.suave) }
        Text(pct(c.parteExactos), style = T.cifra(14, androidx.compose.ui.text.font.FontWeight.Medium), color = C.suave, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
        Text(pct(c.parte), style = T.cifra(16), textAlign = TextAlign.End, modifier = Modifier.width(60.dp))
    }
    Linea()
}
