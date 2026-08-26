package es.acz.monitorln

// LocoNet frame decoder — faithful port of decodificar() from the reference
// client monitor_cliente_ln_over_tcp (Python), validated there case by case
// against the classic LoconetMonitor output. Bytes come as Int 0..255.

data class Trama(val opcode: String, val params: String, val tipo: String)

object Decodificador {

    private val USO = arrayOf("FREE", "COMMON", "IDLE", "IN_USE")
    private val PASOS = mapOf(0 to "28", 1 to "28T", 2 to "14", 3 to "128", 4 to "28A", 7 to "128A")
    private val LACK = mapOf(
        0x30 to mapOf(0 to "SW_REQ rechazada (FIFO lleno)"),
        0x3D to mapOf(0 to "SW_ACK rechazada", 0x7F to "SW_ACK aceptada"),
        0x6F to mapOf(0 to "programador ocupado", 1 to "tarea aceptada",
                      0x40 to "aceptada, respuesta al terminar", 0x7F to "aceptada"),
    )

    private fun mod(a: Int, m: Int) = Math.floorMod(a, m)

    private fun dirAddr(d1: Int, d2: Int) = ((d2 and 0x0F) shl 7) or (d1 and 0x7F)

    private fun hx(v: Int) = "%02x".format(v)

    private fun dirfTxt(dirf: Int): String {
        val fs = (1..4).filter { dirf and (1 shl (it - 1)) != 0 }.joinToString(",").ifEmpty { "-" }
        return "dir=${if (dirf and 0x20 != 0) "REV" else "FWD"} F0=${if (dirf and 0x10 != 0) "ON" else "OFF"} F1-4=[$fs]"
    }

    private fun fbits(base: Int, d: Int, n: Int) =
        (0 until n).filter { d and (1 shl it) != 0 }.joinToString(",") { "F${base + it}" }.ifEmpty { "-" }

    data class CamposSlot(val slot: Int, val adr: Int, val spd: Int, val dirf: Int,
                          val snd: Int, val uso: String, val pasos: String)

    fun slotCampos(b: IntArray): CamposSlot {
        val stat = b[3]
        return CamposSlot(b[2], ((b[9] and 0x7F) shl 7) or (b[4] and 0x7F), b[5], b[6], b[10],
                          USO[(stat shr 4) and 3], PASOS[stat and 7] ?: "?")
    }

    data class FastClock(val h: Int, val m: Int, val rate: Int, val dia: Int)

    // fast clock fields (slot 123); -1 minute quirk of the Intellibox 65100
    // verified against the real equipment (see the reference client)
    fun fastclock(b: IntArray): FastClock {
        var total = mod(b[8] - 0x68, 24) * 60 + mod(b[6] - 0x43, 60)
        var dia = if (b.size > 9) b[9] else 0
        if (total == 0) dia = mod(dia - 1, 128)
        total = mod(total - 1, 1440)
        return FastClock(total / 60, total % 60, b[3], dia)
    }

    private fun cvProg(b: IntArray, respuesta: Boolean): String {
        val pcmd = b[3]; val cvh = b[8]; val cvl = b[9]; val dato = b[10]
        val cv = (((cvh and 0x30) shl 4) or ((cvh and 0x01) shl 7) or cvl) + 1
        val valor = ((cvh and 0x02) shl 6) or dato
        val oper = if (pcmd and 0x40 != 0) "WRITE" else "READ"
        val ambito = if (pcmd and 0x10 != 0) "ops(via)" else "servicio"
        var txt = "$oper CV=$cv val=$valor ($ambito)"
        if (respuesta) {
            val pstat = b[7]
            if (pstat == 0) txt += " OK"
            else {
                val fallos = mutableListOf<String>()
                if (pstat and 1 != 0) fallos.add("sin decoder")
                if (pstat and 2 != 0) fallos.add("sin ack escritura")
                if (pstat and 4 != 0) fallos.add("sin ack lectura")
                if (pstat and 8 != 0) fallos.add("abortada")
                txt += " FALLO: " + fallos.joinToString(",")
            }
        }
        return txt
    }

    fun decodificar(b: IntArray): Trama {
        val op = b[0]
        val n = b.size
        // --- 2 bytes: control global ---
        if (op == 0x81) return Trama("BUSY", "central ocupada", "otro")
        if (op == 0x82) return Trama("GPOFF", "-", "potencia")
        if (op == 0x83) return Trama("GPON", "-", "potencia")
        if (op == 0x85) return Trama("IDLE", "parada de emergencia global", "potencia")
        // --- 4 bytes: locomotoras ---
        if (op == 0xA0 && n >= 3) {
            val extra = if (b[2] == 1) " (EMG STOP)" else ""
            return Trama("LOCO_SPD", "slot=${hx(b[1])}h speed=${b[2]}d$extra", "loco")
        }
        if (op == 0xA1 && n >= 3) return Trama("LOCO_DIRF", "slot=${hx(b[1])}h ${dirfTxt(b[2])}", "loco")
        if (op == 0xA2 && n >= 3) return Trama("LOCO_SND", "slot=${hx(b[1])}h F5-8=[${fbits(5, b[2], 4)}]", "loco")
        if (op == 0xA3 && n >= 3) return Trama("LOCO_F9F12", "slot=${hx(b[1])}h F9-12=[${fbits(9, b[2], 4)}]", "loco")
        // --- 4 bytes: desvios y sensores ---
        if (op == 0xB0 && n >= 3) {
            val adr = dirAddr(b[1], b[2]); val d2 = b[2]
            return Trama("SW_REQ", "address=$adr output=${if (d2 and 0x10 != 0) "ON" else "OFF"} dir=${if (d2 and 0x20 != 0) "closed/green" else "thrown/red"}", "desvio")
        }
        if (op == 0xB1 && n >= 3) {
            val adr = dirAddr(b[1], b[2]); val d2 = b[2]
            if (d2 and 0x40 != 0)
                return Trama("SW_REP", "address=$adr switch=${if (d2 and 0x10 != 0) "HI" else "LO"} aux=${if (d2 and 0x20 != 0) "HI" else "LO"}", "desvio")
            return Trama("SW_REP", "address=$adr closed=${if (d2 and 0x20 != 0) "ON" else "OFF"} thrown=${if (d2 and 0x10 != 0) "ON" else "OFF"}", "desvio")
        }
        if (op == 0xB2 && n >= 3) {
            val adr = dirAddr(b[1], b[2]); val d2 = b[2]
            val i = if (d2 and 0x20 != 0) 1 else 0
            return Trama("INPUT_REP", "address=$adr L=${if (d2 and 0x10 != 0) "HI" else "LO"} I=${if (i != 0) "switch" else "aux"} X=${if (d2 and 0x40 != 0) 1 else 0} (contact=${2 * adr + i + 1})", "sensor")
        }
        if (op == 0xB4 && n >= 3) {
            val lopc = b[1] or 0x80
            val extra = LACK[b[1]]?.get(b[2])
            return Trama("LONG_ACK", "opcode=%02X".format(lopc) + "h ack=${hx(b[2])}h" + (extra?.let { " — $it" } ?: ""), "ack")
        }
        if (op == 0xB5 && n >= 3) {
            val stat = b[2]
            return Trama("SLOT_STAT1", "slot=${hx(b[1])}h uso=${USO[(stat shr 4) and 3]} pasos=${PASOS[stat and 7] ?: "?"}", "loco")
        }
        if (op == 0xB6 && n >= 3) return Trama("CONSIST_FUNC", "slot=${hx(b[1])}h ${dirfTxt(b[2])}", "loco")
        if (op == 0xB8 && n >= 3) return Trama("UNLINK_SLOTS", "slot ${hx(b[1])}h liberado de ${hx(b[2])}h", "loco")
        if (op == 0xB9 && n >= 3) return Trama("LINK_SLOTS", "slot ${hx(b[1])}h acoplado a ${hx(b[2])}h (consist)", "loco")
        if (op == 0xBA && n >= 3) {
            if (b[1] == 0) return Trama("MOVE_SLOTS", "DISPATCH GET (slot ${hx(b[2])}h)", "loco")
            if (b[1] == b[2]) return Trama("MOVE_SLOTS", "NULL MOVE slot=${hx(b[1])}h (activar)", "loco")
            return Trama("MOVE_SLOTS", "src=${hx(b[1])}h dst=${hx(b[2])}h", "loco")
        }
        if (op == 0xBB && n >= 3) return Trama("RQ_SL_DATA", "slot=${hx(b[1])}h", "loco")
        if (op == 0xBC && n >= 3) {
            val adr = dirAddr(b[1], b[2]); val d2 = b[2]
            return Trama("SW_STATE", "address=$adr output=${if (d2 and 0x10 != 0) "ON" else "OFF"} dir=${if (d2 and 0x20 != 0) "closed/green" else "thrown/red"}", "desvio")
        }
        if (op == 0xBD && n >= 3) {
            val adr = dirAddr(b[1], b[2]); val d2 = b[2]
            return Trama("SW_ACK", "address=$adr output=${if (d2 and 0x10 != 0) "ON" else "OFF"} dir=${if (d2 and 0x20 != 0) "closed/green" else "thrown/red"}", "desvio")
        }
        if (op == 0xBF && n >= 3) return Trama("LOCO_ADR", "adr=${((b[1] and 0x7F) shl 7) or (b[2] and 0x7F)}", "loco")
        // --- 6 bytes ---
        if (op == 0xD0 && n >= 5) {
            val tipo = b[1] and 0x60
            if (tipo == 0x00 || tipo == 0x20) {
                val adr = ((b[1] and 0x1F) shl 7) or b[2]
                val loco = if (b[3] == 0x7D) b[4] else ((b[3] and 0x7F) shl 7) or b[4]
                return Trama("MULTI_SENSE", "transponder addr=$adr loco=$loco ${if (tipo != 0) "PRESENTE" else "AUSENTE"}", "sensor")
            }
            return Trama("MULTI_SENSE", "power mgmt: " + (1..4).joinToString(" ") { "%02X".format(b[it]) }, "potencia")
        }
        if (op == 0xD4 && n >= 5 && b[1] == 0x20) {
            if (b[3] == 0x08) return Trama("LOCO_F13F19", "slot=${hx(b[2])}h F13-19=[${fbits(13, b[4], 7)}]", "loco")
            if (b[3] == 0x09) return Trama("LOCO_F21F27", "slot=${hx(b[2])}h F21-27=[${fbits(21, b[4], 7)}]", "loco")
            if (b[3] == 0x05) {
                val extra = mutableListOf<String>()
                if (b[4] and 0x10 != 0) extra.add("F12")
                if (b[4] and 0x20 != 0) extra.add("F20")
                if (b[4] and 0x40 != 0) extra.add("F28")
                return Trama("LOCO_FEXT", "slot=${hx(b[2])}h [${extra.joinToString(",").ifEmpty { "-" }}]", "loco")
            }
            return Trama("OPC_D4", "slot=${hx(b[2])}h cmd=${hx(b[3])}h val=${hx(b[4])}h", "loco")
        }
        // --- variables ---
        if (op == 0xE4 && n >= 8 && b[1] == 0x08)
            return Trama("LISSY_REP", "unidad=${b[4]} loco=${((b[5] and 0x7F) shl 7) or b[6]} dir=${if (b[3] and 0x20 != 0) "S" else "N"}", "sensor")
        if (op == 0xE5 && n >= 14 && b[4] == 0x7F) {
            val art = ((b[7] and 0x7F) shl 7) or b[6]
            val mod = ((b[9] and 0x7F) shl 7) or b[8]
            val lncv = ((b[11] and 0x7F) shl 7) or b[10]
            val valor = ((b[13] and 0x7F) shl 7) or b[12]
            return Trama("LNCV_REP", "articulo=$art modulo=$mod LNCV=$lncv val=$valor", "prog")
        }
        if (op == 0xE5 && n >= 16 && b[1] == 0x10) {
            val dd = IntArray(4) { b[6 + it] }
            for (i in 0..3) if (b[5] and (1 shl i) != 0) dd[i] = dd[i] or 0x80
            val oper = when (dd[0]) { 1 -> "WRITE"; 2 -> "READ"; else -> "cmd=${hx(dd[0])}h" }
            return Trama("SV1_PROG", "src=${hx(b[2])}h dst=${hx(b[3])}h $oper SV=${dd[1]} val=${dd[3]}", "prog")
        }
        if (op == 0xE5) return Trama("PEER_XFER", "src=${hx(b[2])}h len=${b[1]}", "prog")
        if (op == 0xED && n >= 12 && b[1] == 0x0F && b[2] == 0x7F) {
            val oper = when (b[3]) { 0x41 -> "READ"; 0x42 -> "WRITE"; else -> "cmd=${hx(b[3])}h" }
            val art = ((b[5] and 0x7F) shl 7) or b[4]
            val lncv = ((b[9] and 0x7F) shl 7) or b[8]
            var txt = "articulo=$art LNCV=$lncv"
            if (b[3] == 0x42 && n >= 12) txt += " val=${((b[11] and 0x7F) shl 7) or b[10]}"
            return Trama("LNCV_$oper", txt, "prog")
        }
        if (op == 0xED && n >= 11 && b[1] == 0x0B) {
            val cnt = (b[3] shr 4) and 0x07
            val reps = b[3] and 0x0F
            val dcc = (0 until minOf(cnt, 5)).map { if (b[4] and (1 shl it) != 0) b[5 + it] or 0x80 else b[5 + it] }
            return Trama("IMM_PACKET", "DCC=[${dcc.joinToString(" ") { "%02X".format(it) }}] reps=$reps", "prog")
        }
        if ((op == 0xE7 || op == 0xEF) && n >= 10 && b[2] == 0x7B) {
            val fc = fastclock(b)
            return Trama("FAST_CLOCK", "%02d:%02d rate=%d dia=%d".format(fc.h, fc.m, fc.rate, fc.dia), "reloj")
        }
        if ((op == 0xE7 || op == 0xEF) && n >= 11 && b[2] == 0x7C)
            return Trama(if (op == 0xE7) "CV_RESULT" else "CV_PROG", cvProg(b, op == 0xE7), "prog")
        if ((op == 0xE7 || op == 0xEF) && n >= 14) {
            val s = slotCampos(b)
            return Trama(if (op == 0xE7) "SL_RD_DATA" else "WR_SL_DATA",
                "slot=${hx(s.slot)}h adr=${s.adr} spd=${s.spd} ${dirfTxt(s.dirf)} " +
                "F5-8=[${fbits(5, s.snd, 4)}] uso=${s.uso} pasos=${s.pasos}", "loco")
        }
        if ((op == 0xE6 || op == 0xEE) && n >= 3)
            return Trama("EXP_SLOT", "slot expandido ${hx(b[2])}h (len=${b[1]})", "loco")
        return Trama("OPC_%02X".format(op), "$n bytes", "otro")
    }
}
