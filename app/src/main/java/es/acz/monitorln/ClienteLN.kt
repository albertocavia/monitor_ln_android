package es.acz.monitorln

import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentLinkedQueue

// LNoverTCP client (LBServer text mode): connects, reads "RECEIVE xx xx .."
// lines and hands the frames to the UI. Reconnects forever, like the
// reference web client.
class ClienteLN(
    @Volatile var host: String,
    @Volatile var puerto: Int,
    private val alRecibir: (IntArray) -> Unit,
    private val alEstado: (Boolean, String) -> Unit,
) : Thread("ClienteLN") {

    @Volatile private var vivo = true
    @Volatile private var reconectar = false
    private var socket: Socket? = null
    private val txCola = ConcurrentLinkedQueue<String>()

    // encola una trama hex (con checksum) para enviarla como "SEND ..."
    fun enviar(hx: String) { txCola.add(hx) }

    fun parar() {
        vivo = false
        cerrar()
        interrupt()
    }

    fun cambiarServidor(h: String, p: Int) {
        host = h
        puerto = p
        reconectar = true
        cerrar()
        interrupt()
    }

    private fun cerrar() {
        try { socket?.close() } catch (_: Exception) {}
    }

    override fun run() {
        while (vivo) {
            reconectar = false
            val destino = "$host:$puerto"
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, puerto), 5000)
                s.soTimeout = 300
                socket = s
                alEstado(true, destino)
                val entrada = s.getInputStream()
                val salida = s.getOutputStream()
                val buf = ByteArray(512)
                val resto = StringBuilder()
                while (vivo && !reconectar) {
                    while (true) {                      // enviar lo pendiente
                        val hx = txCola.poll() ?: break
                        salida.write("SEND $hx\r\n".toByteArray(Charsets.US_ASCII))
                        salida.flush()
                    }
                    val n = try { entrada.read(buf) } catch (_: SocketTimeoutException) { continue }
                    if (n < 0) break
                    resto.append(String(buf, 0, n, Charsets.US_ASCII))
                    var idx = resto.indexOf("\n")
                    while (idx >= 0) {
                        procesarLinea(resto.substring(0, idx).trim())
                        resto.delete(0, idx + 1)
                        idx = resto.indexOf("\n")
                    }
                }
            } catch (_: Exception) {
                // sin conexion: se reintenta abajo
            }
            cerrar()
            alEstado(false, destino)
            if (vivo && !reconectar)
                try { sleep(3000) } catch (_: InterruptedException) {}
        }
    }

    private fun procesarLinea(linea: String) {
        if (!linea.uppercase().startsWith("RECEIVE ")) return
        val bytes = ArrayList<Int>(20)
        for (t in linea.substring(8).trim().split(" ")) {
            if (t.isEmpty()) continue
            val v = t.toIntOrNull(16) ?: return
            bytes.add(v and 0xFF)
        }
        if (bytes.isNotEmpty())
            alRecibir(bytes.toIntArray())
    }
}
