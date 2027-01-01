package com.fuchibol.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** El mismo rango de fechas que muestra Inicio en la tira de días, respecto a hoy. */
val RANGO_DIAS = -150..120

fun enRangoCalendario(d: LocalDate, hoy: LocalDate): Boolean = ChronoUnit.DAYS.between(hoy, d) in RANGO_DIAS

/**
 * Material3 representa cada día como milisegundos UTC a medianoche. La conversión se hace
 * siempre en UTC para no depender de la zona del teléfono ni de su horario de verano.
 */
fun LocalDate.aMillisUtc(): Long = toEpochDay() * 86_400_000L

fun fechaDeMillisUtc(millis: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(millis, 86_400_000L))

/** Selector de fecha del calendario. Solo deja elegir días dentro del rango visible de Inicio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoCalendario(hoy: LocalDate, elegido: LocalDate, alElegir: (LocalDate) -> Unit, alCerrar: () -> Unit) {
    val permitidos = remember(hoy) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = enRangoCalendario(fechaDeMillisUtc(utcTimeMillis), hoy)
            override fun isSelectableYear(year: Int) = year in (hoy.year - 1)..(hoy.year + 1)
        }
    }
    val estado = rememberDatePickerState(
        initialSelectedDateMillis = elegido.aMillisUtc(),
        initialDisplayedMonthMillis = elegido.aMillisUtc(),
        yearRange = (hoy.year - 1)..(hoy.year + 1),
        selectableDates = permitidos,
    )
    DatePickerDialog(
        onDismissRequest = alCerrar,
        confirmButton = {
            TextButton(onClick = {
                estado.selectedDateMillis?.let { alElegir(fechaDeMillisUtc(it)) } ?: alCerrar()
            }) { Text("Aceptar", style = T.cifra(15), color = C.tinta) }
        },
        dismissButton = {
            TextButton(onClick = alCerrar) { Text("Cancelar", style = T.cifra(15), color = C.suave) }
        },
    ) {
        DatePicker(
            state = estado,
            title = {
                Text("Elige una fecha", style = T.seccion, modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 8.dp))
            },
        )
    }
}
