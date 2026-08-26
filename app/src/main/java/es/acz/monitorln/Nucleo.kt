package es.acz.monitorln

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TreeMap

// Retained core: TCP client, log buffer and state tables live here, OUTSIDE
// the Activity, so the back button or a rotation never lose the session.
object Nucleo {

    data class Evento(val n: Int, val hora: String, val hex: String, val trama: Trama)
    class Slot { var adr: Int? = null; var spd: Int? = null; var dirf: Int? = null
                 var snd: Int? = null; var uso: String? = null; var pasos: String? = null
                 var hora: String? = null }
    data class Accesorio(val estado: String, val salida: String?, val origen: String, val hora: String)
    data class Sensor(val adr: Int, val entrada: String, val activo: Boolean, val hora: String)

    const val MAX_EVENTOS = 1000

    val eventos = ArrayList<Evento>()
    val slots = TreeMap<Int, Slot>()
    val accesorios = TreeMap<Int, Accesorio>()          // por direccion
    val sensores = TreeMap<Int, Sensor>()               // por contacto
    var contador = 0; private set
    var conectado = false; private set
    var servidor = ""; private set
    var fc: Decodificador.FastClock? = null; private set
    var fcMs = 0L; private set                           // instante local de la ultima trama FC

    var alCambiar: (() -> Unit)? = null                  // lo engancha la Activity visible

    private var cliente: ClienteLN? = null
    private val ui = Handler(Looper.getMainLooper())
    private val formatoHora = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val formatoCorto = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val slotsPedidos = HashMap<Int, Long>()

    fun arrancar(host: String, puerto: Int) {
        if (cliente != null) return
        cliente = ClienteLN(host, puerto,
            alRecibir = { b -> ui.post { registrar(b) } },
            alEstado = { ok, srv -> ui.post { conectado = ok; servidor = srv; alCambiar?.invoke() } })
        cliente!!.start()
    }

    fun cambiarServidor(host: String, puerto: Int) {
        cliente?.cambiarServidor(host, puerto) ?: arrancar(host, puerto)
    }

    fun enviar(bytes: IntArray) {
        var chk = 0xFF
        for (i in 0 until bytes.size) chk = chk xor bytes[i]
        cliente?.enviar((bytes.toList() + chk).joinToString(" ") { "%02X".format(it and 0xFF) })
    }

    private fun registrar(b: IntArray) {
        contador++
        val trama = Decodificador.decodificar(b)
        eventos.add(Evento(contador, formatoHora.format(Date()),
            b.joinToString(" ") { "%02X".format(it) }, trama))
        if (eventos.size > MAX_EVENTOS)
            eventos.subList(0, eventos.size - MAX_EVENTOS).clear()
        actualizarSlots(b)
        actualizarAccesorios(b)
        actualizarSensores(b)
        if (trama.tipo == "reloj") { fc = Decodificador.fastclock(b); fcMs = System.currentTimeMillis() }
        alCambiar?.invoke()
    }

    // --- Slot Monitor (mismas reglas que el cliente web de referencia) ---
    private fun actualizarSlots(b: IntArray) {
        val op = b[0]
        val n: Int? = when {
            (op == 0xA0 || op == 0xA1 || op == 0xA2 || op == 0xB5) && b.size >= 3 -> b[1]
            (op == 0xE7 || op == 0xEF) && b.size >= 14 && b[2] != 0x7B && b[2] != 0x7C && b[2] < 0x78 -> b[2]
            op == 0xD4 && b.size >= 5 && b[1] == 0x20 -> b[2]
            else -> null
        }
        if (n == null || n == 0 || n >= 0x78) return   // 0 = dispatch, altos = sistema
        val s = slots.getOrPut(n) { Slot() }
        when (op) {
            0xA0 -> s.spd = b[2]
            0xA1 -> s.dirf = b[2]
            0xA2 -> s.snd = b[2]
            0xB5 -> { s.uso = arrayOf("FREE", "COMMON", "IDLE", "IN_USE")[(b[2] shr 4) and 3] }
            0xD4 -> {}                                  // funciones altas: solo refresca la hora
            else -> {                                   // E7/EF: trama completa
                val c = Decodificador.slotCampos(b)
                s.adr = c.adr; s.spd = c.spd; s.dirf = c.dirf; s.snd = c.snd
                s.uso = c.uso; s.pasos = c.pasos
            }
        }
        s.hora = formatoCorto.format(Date())
        if (s.adr == null) pedirSlot(n)                 // incompleto: pedir la trama E7
    }

    // pide OPC_RQ_SL_DATA como el web (max 1 peticion / 15 s por slot)
    private fun pedirSlot(n: Int) {
        val ahora = System.currentTimeMillis()
        if (!conectado || ahora - (slotsPedidos[n] ?: 0L) < 15000) return
        slotsPedidos[n] = ahora
        enviar(intArrayOf(0xBB, n, 0x00))
    }

    // --- Accesorios (recto = closed/verde, desviado = thrown/rojo) ---
    private fun actualizarAccesorios(b: IntArray) {
        if (b.size < 3 || (b[0] != 0xB0 && b[0] != 0xBD && b[0] != 0xB1)) return
        val d2 = b[2]
        val adr = ((d2 and 0x0F) shl 7) or (b[1] and 0x7F)
        val estado: String; val salida: String?; val origen: String
        if (b[0] == 0xB0 || b[0] == 0xBD) {
            estado = if (d2 and 0x20 != 0) "recto" else "desviado"
            salida = if (d2 and 0x10 != 0) "ON" else "OFF"
            origen = if (b[0] == 0xB0) "SW_REQ" else "SW_ACK"
        } else {
            if (d2 and 0x40 != 0) return                // informe de entradas: sin posicion
            estado = when { d2 and 0x20 != 0 -> "recto"; d2 and 0x10 != 0 -> "desviado"; else -> return }
            salida = null
            origen = "SW_REP"
        }
        accesorios[adr] = Accesorio(estado, salida, origen, formatoCorto.format(Date()))
    }

    // --- Sensores (INPUT_REP 0xB2: contacto = 2*adr + I + 1) ---
    private fun actualizarSensores(b: IntArray) {
        if (b.size < 3 || b[0] != 0xB2) return
        val d2 = b[2]
        val adr = ((d2 and 0x0F) shl 7) or (b[1] and 0x7F)
        val i = if (d2 and 0x20 != 0) 1 else 0
        val contacto = 2 * adr + i + 1
        sensores[contacto] = Sensor(adr, if (i != 0) "switch" else "aux",
            d2 and 0x10 != 0, formatoCorto.format(Date()))
    }

    // hora extrapolada del fast clock (rate x minutos desde la ultima trama)
    fun fcAhora(): Pair<Int, Int>? {
        val f = fc ?: return null
        val mins = f.h * 60 + f.m + (f.rate * (System.currentTimeMillis() - fcMs) / 60000.0)
        val total = Math.floorMod(mins.toInt(), 1440)
        return Pair(total / 60, total % 60)
    }
}
