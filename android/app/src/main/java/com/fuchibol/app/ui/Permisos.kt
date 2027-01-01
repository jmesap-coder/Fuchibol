package com.fuchibol.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fuchibol.app.App
import com.fuchibol.app.Gustos
import com.fuchibol.app.MainActivity
import com.fuchibol.app.R
import com.fuchibol.app.vivo.Vivos

/**
 * Permiso de notificaciones: cuándo pedirlo y cómo distinguir una denegación definitiva.
 *
 * Android no dice directamente "el usuario marcó no volver a preguntar": antes de la primera
 * solicitud y después de una denegación definitiva, `shouldShowRequestPermissionRationale`
 * devuelve falso en ambos casos. Por eso se guarda que ya se pidió alguna vez; si además no hay
 * permiso y el sistema ya no ofrece explicación, solo queda el camino de los ajustes.
 */
object AvisoPermiso {
    const val PERMISO = Manifest.permission.POST_NOTIFICATIONS

    /** Si el permiso de notificaciones está concedido (en versiones anteriores a Android 13 no existe). */
    fun concedido(c: Context): Boolean = Vivos.puedeAvisar(c)

    /** Decisión pura, separada de Android para poder probarla sin sombras del sistema. */
    fun decision(concedido: Boolean, pedido: Boolean, explica: Boolean, pidePermiso: Boolean): Boolean =
        pidePermiso && !concedido && pedido && !explica

    fun denegadoPermanente(c: Context, g: Gustos): Boolean =
        decision(concedido(c), g.permisoPedido, explica(c), Build.VERSION.SDK_INT >= 33)

    /** Si el sistema todavía puede mostrar el diálogo de permiso. */
    fun explica(c: Context): Boolean = c.actividad()?.shouldShowRequestPermissionRationale(PERMISO) ?: false

    /** Hay que llamarlo justo antes de lanzar la solicitud del sistema. */
    fun marcarPedido(g: Gustos) { g.permisoPedido = true }

    /** Abre los ajustes de notificación de Fuchibol, con los ajustes de la app como alternativa. */
    fun abrirAjustes(c: Context) {
        val notificaciones = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { c.startActivity(notificaciones) }.isFailure) {
            val detalle = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { c.startActivity(detalle) }
        }
    }
}

internal fun Context.actividad(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> null
}

/** Aviso de prueba de la activación inicial. Usa el canal de los partidos y una etiqueta propia. */
object NotificacionPrueba {
    /** Ni FIJA, ni MARCADOR, ni CABEZA, ni los tags `partido/...` de los avisos en vivo. */
    const val ETIQUETA = "prueba"
    const val ID = 9001
    private const val BERMELLON = 0xFFD5320F.toInt()

    /** Devuelve si se pudo publicar. Sin permiso no hace nada y no lanza. */
    @SuppressLint("MissingPermission")
    fun enviar(c: Context): Boolean {
        if (!AvisoPermiso.concedido(c)) return false
        return runCatching {
            val abrir = PendingIntent.getActivity(
                c, 0,
                Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(c, App.CANAL)
                .setSmallIcon(R.drawable.ic_banderin)
                .setColor(BERMELLON)
                .setContentTitle("Prueba: así se verán los avisos de tus equipos")
                .setContentText("Goles, penaltis, rojas, inicio y final, y el pronóstico del día.")
                .setStyle(NotificationCompat.BigTextStyle().bigText("Así se verán los avisos de tus equipos: goles, penaltis, tarjetas rojas, inicio y final, y el pronóstico del día."))
                .setContentIntent(abrir)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(c).notify(ETIQUETA, ID, n)
            true
        }.getOrDefault(false)
    }
}
