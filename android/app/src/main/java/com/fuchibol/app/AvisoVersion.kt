package com.fuchibol.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fuchibol.app.datos.Version
import com.fuchibol.app.vivo.Vivos

/** La notificación de que salió una versión nueva de la app. Cada versión se avisa una sola vez, y no si la persona ya la vio dentro de la app. */
object AvisoVersion {
    const val CANAL = "versiones"
    const val ETIQUETA = "version"
    const val ID = 9002

    /** Pregunta por la última versión y avisa si hace falta. Devuelve si hubo respuesta. */
    suspend fun revisar(app: App): Boolean {
        val g = app.repo.gustos
        if (!app.versiones.buscar()) return false
        g.versionVista = System.currentTimeMillis()
        val v = app.versiones.nueva.value
        if (v == null) NotificationManagerCompat.from(app).cancel(ETIQUETA, ID)
        else if (g.avisosVersion.value && v.codigo > g.versionAvisada && Vivos.puedeAvisar(app) && enviar(app, v)) g.versionAvisada = v.codigo
        return true
    }

    @SuppressLint("MissingPermission")
    private fun enviar(c: Context, v: Version): Boolean = runCatching {
        val abrir = PendingIntent.getActivity(c, ID, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.VERSION, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CANAL).setSmallIcon(R.drawable.ic_banderin).setColor(0xFFD5320F.toInt())
            .setContentTitle("Salió Fuchibol ${v.nombre}").setContentText(v.novedades.firstOrNull() ?: "Toca para actualizar.")
            .setStyle(NotificationCompat.BigTextStyle().bigText((v.novedades.map { "• $it" } + "Toca para actualizar.").joinToString("\n")))
            .setContentIntent(abrir).setAutoCancel(true).build()
        NotificationManagerCompat.from(c).notify(ETIQUETA, ID, n); true
    }.getOrDefault(false)
}

/** Corre cada tres horas con internet, aunque la app esté cerrada. Es una consulta de menos de 1 KB. */
class RevisorVersion(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = if (AvisoVersion.revisar(applicationContext as App) || runAttemptCount >= 2) Result.success() else Result.retry()
}
