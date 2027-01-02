package com.fuchibol.app.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fuchibol.app.widget.WidgetPartidos
import com.fuchibol.app.widget.WidgetPolla

/** Ajustes > Widgets: los pone en la pantalla de inicio si el teléfono lo permite, o explica cómo hacerlo a mano. */
@Composable
fun SeccionWidgets(vm: Modelo) {
    val c = LocalContext.current; val m = remember { AppWidgetManager.getInstance(c) }; val puede = remember { m?.isRequestPinAppWidgetSupported == true }; var fallo by remember { mutableStateOf(false) }
    Seccion("Widgets") {
        Text("Mira tus partidos en la pantalla de inicio, sin abrir la app.", style = T.medio)
        if (puede) for ((n, k) in listOfNotNull("Agregar tus partidos" to WidgetPartidos::class.java, if (vm.amigos != null) "Agregar la tabla de tu polla" to WidgetPolla::class.java else null)) {
            Spacer(Modifier.height(10.dp)); BotonLinea(n, Modifier.fillMaxWidth()) { fallo = runCatching { m!!.requestPinAppWidget(ComponentName(c, k), null, null) }.getOrDefault(false).not() }
        }
        Spacer(Modifier.height(8.dp))
        Text((if (fallo) "Este teléfono no dejó agregarlo desde aquí. " else if (puede) "También puedes hacerlo a mano. " else "") + "Mantén presionado un espacio vacío de la pantalla de inicio, toca Widgets y busca Fuchibol. Se agrandan y se achican manteniéndolos presionados.", style = T.nota, color = C.suave)
    }
}
