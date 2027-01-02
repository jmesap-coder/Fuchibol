package com.fuchibol.app

import java.net.*
import kotlin.concurrent.thread

/** Un servidor web mínimo en el propio computador, para probar qué hace la app cuando las fuentes fallan. */
class ServidorFalso(private val responder: (String) -> Respuesta) {
    class Respuesta(val codigo: Int, val cuerpo: ByteArray = ByteArray(0), val cabeceras: Map<String, String> = emptyMap())
    private val s = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val base = "http://127.0.0.1:${s.localPort}"
    init { thread(isDaemon = true) { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break; thread(isDaemon = true) { runCatching { c.use(::atender) } } } } }

    private fun atender(c: Socket) {
        val l = c.getInputStream().bufferedReader(); val ruta = l.readLine().split(' ')[1]; var n = 0
        // se lee también el cuerpo: cerrar con datos sin leer corta la conexión antes de que llegue la respuesta
        while (true) { val h = l.readLine(); if (h.isNullOrEmpty()) break; if (h.startsWith("Content-Length:", true)) n = h.substringAfter(':').trim().toInt() }
        while (n > 0 && l.read() >= 0) n--
        val r = responder(ruta); val o = c.getOutputStream()
        o.write(("HTTP/1.1 ${r.codigo} X\r\nContent-Length: ${r.cuerpo.size}\r\nConnection: close\r\n" + r.cabeceras.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n").toByteArray()); o.write(r.cuerpo); o.flush()
    }
    fun cerrar() = s.close()
}
