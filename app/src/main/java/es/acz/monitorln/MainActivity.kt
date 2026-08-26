package es.acz.monitorln

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

class MainActivity : Activity() {

    companion object {
        private val COLORES = mapOf(
            "loco" to Color.rgb(105, 240, 174), "desvio" to Color.rgb(255, 183, 77),
            "sensor" to Color.rgb(77, 171, 247), "potencia" to Color.rgb(255, 213, 79),
            "ack" to Color.rgb(239, 108, 108), "reloj" to Color.rgb(77, 208, 225),
            "prog" to Color.rgb(179, 136, 255), "otro" to Color.rgb(160, 160, 160))
        private val FONDO = Color.rgb(18, 18, 22)
        private val TENUE = Color.rgb(150, 150, 160)
        private val VERDE = Color.rgb(105, 240, 174)
        private val AMBAR = Color.rgb(255, 183, 77)
        private val AZUL = Color.rgb(77, 171, 247)
        private val ACENTO = Color.rgb(0, 150, 136)
        private val PESTANAS = arrayOf("LOG", "SLOTS", "ACCES", "SENS")
        private var creditosVistos = false   // una vez por proceso
    }

    private lateinit var reloj: TextView
    private lateinit var estado: TextView
    private lateinit var lista: ListView
    private lateinit var tabs: Array<TextView>
    private var pestana = 0
    private val ui = Handler(Looper.getMainLooper())
    private var densidad = 1f
    private fun dp(v: Int) = (v * densidad).toInt()

    // instantaneas ordenadas para las pestañas de tablas
    private var vSlots: List<Pair<Int, Nucleo.Slot>> = emptyList()
    private var vAcc: List<Pair<Int, Nucleo.Accesorio>> = emptyList()
    private var vSens: List<Pair<Int, Nucleo.Sensor>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        actionBar?.hide()
        densidad = resources.displayMetrics.density
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)

        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(FONDO)

        // --- cabecera: titulo + reloj rapido + engranaje ---
        val cabecera = LinearLayout(this)
        cabecera.orientation = LinearLayout.HORIZONTAL
        cabecera.setPadding(dp(12), dp(10), dp(6), dp(6))
        cabecera.gravity = android.view.Gravity.CENTER_VERTICAL
        val titulo = TextView(this)
        titulo.text = "Monitor LN"
        titulo.textSize = 19f
        titulo.setTypeface(null, Typeface.BOLD)
        titulo.setTextColor(Color.WHITE)
        cabecera.addView(titulo)
        reloj = TextView(this)
        reloj.textSize = 17f
        reloj.setTextColor(Color.rgb(77, 208, 225))
        reloj.typeface = Typeface.MONOSPACE
        reloj.setPadding(dp(14), 0, 0, 0)
        reloj.visibility = View.GONE
        cabecera.addView(reloj)
        cabecera.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))   //spacer
        val engrane = TextView(this)
        engrane.text = "⚙"
        engrane.textSize = 26f
        engrane.setTextColor(Color.WHITE)
        engrane.setPadding(dp(10), 0, dp(10), 0)
        engrane.setOnClickListener { dialogoConfig(prefs) }
        cabecera.addView(engrane)
        raiz.addView(cabecera)

        // --- estado ---
        estado = TextView(this)
        estado.setPadding(dp(12), 0, dp(12), dp(4))
        estado.textSize = 13f
        raiz.addView(estado)

        // --- pestañas ---
        val barraTabs = LinearLayout(this)
        barraTabs.orientation = LinearLayout.HORIZONTAL
        tabs = Array(PESTANAS.size) { i ->
            val t = TextView(this)
            t.text = PESTANAS[i]
            t.gravity = android.view.Gravity.CENTER
            t.setPadding(0, dp(10), 0, dp(10))
            t.setTypeface(null, Typeface.BOLD)
            t.setOnClickListener { pestana = i; pintarTabs(); refrescar() }
            barraTabs.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            t
        }
        raiz.addView(barraTabs)

        // --- contenido ---
        lista = ListView(this)
        lista.divider = null
        lista.transcriptMode = AbsListView.TRANSCRIPT_MODE_NORMAL
        raiz.addView(lista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(raiz)

        Nucleo.arrancar(prefs.getString("host", "192.168.0.111")!!, prefs.getInt("puerto", 1234))
        pintarTabs()
        refrescar()
        if (!creditosVistos) { creditosVistos = true; popupCreditos() }
    }

    // popup de creditos al arrancar (5 s, toca para cerrar), como el panel web
    private fun popupCreditos() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) { "?" }
        val caja = LinearLayout(this)
        caja.orientation = LinearLayout.VERTICAL
        caja.gravity = android.view.Gravity.CENTER_HORIZONTAL
        caja.setPadding(dp(24), dp(20), dp(24), dp(16))
        caja.setBackgroundColor(FONDO)
        fun linea(txt: String, tam: Float, color: Int, negrita: Boolean = false) {
            val t = TextView(this)
            t.text = txt
            t.textSize = tam
            t.setTextColor(color)
            t.gravity = android.view.Gravity.CENTER
            if (negrita) t.setTypeface(null, Typeface.BOLD)
            t.setPadding(0, dp(2), 0, dp(2))
            caja.addView(t)
        }
        linea("🚂", 42f, Color.WHITE)
        linea("Monitor LN", 22f, Color.WHITE, true)
        linea("cliente LocoNet over TCP/IP", 14f, TENUE)
        linea("v$version", 16f, VERDE, true)
        linea("© 2026 Alberto Cavia (ACZ)", 14f, Color.WHITE)
        linea("Desarrollado con Ana", 12f, TENUE)
        linea("Protocolo LocoNetOverTCP de Stefan Bormann", 12f, TENUE)
        val cuenta = TextView(this)
        cuenta.textSize = 12f
        cuenta.setTextColor(TENUE)
        cuenta.gravity = android.view.Gravity.CENTER
        cuenta.setPadding(0, dp(10), 0, 0)
        caja.addView(cuenta)

        val dialogo = AlertDialog.Builder(this).setView(caja).setCancelable(true).create()
        caja.setOnClickListener { dialogo.dismiss() }
        dialogo.show()
        var restan = 5
        val tic = object : Runnable {
            override fun run() {
                if (!dialogo.isShowing) return
                cuenta.text = "se cierra en $restan s · toca para entrar"
                if (restan-- <= 0) dialogo.dismiss() else ui.postDelayed(this, 1000)
            }
        }
        ui.post(tic)
    }

    override fun onStart() {
        super.onStart()
        Nucleo.alCambiar = { refrescar() }
        ui.post(tickReloj)
        refrescar()
    }

    override fun onStop() {
        super.onStop()
        Nucleo.alCambiar = null
        ui.removeCallbacks(tickReloj)
    }

    // reloj rapido extrapolado en la cabecera (solo si se ha visto FAST_CLOCK)
    private val tickReloj = object : Runnable {
        override fun run() {
            val t = Nucleo.fcAhora()
            if (t != null) {
                reloj.text = "🕐 %02d:%02d ×%d".format(t.first, t.second, Nucleo.fc!!.rate)
                reloj.visibility = View.VISIBLE
            } else reloj.visibility = View.GONE
            ui.postDelayed(this, 1000)
        }
    }

    private fun pintarTabs() {
        for (i in tabs.indices) {
            tabs[i].setTextColor(if (i == pestana) Color.WHITE else TENUE)
            tabs[i].setBackgroundColor(if (i == pestana) ACENTO else Color.rgb(28, 28, 34))
        }
    }

    private fun refrescar() {
        estado.text = (if (Nucleo.conectado) "● conectado a ${Nucleo.servidor}"
                       else "○ sin conexión (${Nucleo.servidor}) — reintentando") +
                      "   ·   ${Nucleo.contador} tramas"
        estado.setTextColor(if (Nucleo.conectado) VERDE else AMBAR)
        when (pestana) {
            1 -> vSlots = Nucleo.slots.entries.map { it.key to it.value }
            2 -> vAcc = Nucleo.accesorios.entries.map { it.key to it.value }
            3 -> vSens = Nucleo.sensores.entries.map { it.key to it.value }
        }
        val ad = when (pestana) { 0 -> adLog; 1 -> adSlots; 2 -> adAcc; else -> adSens }
        if (lista.adapter !== ad) lista.adapter = ad else ad.notifyDataSetChanged()
    }

    // --- filas genericas de dos lineas ---
    private fun fila(reusa: View?): LinearLayout =
        (reusa as? LinearLayout) ?: LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            addView(TextView(context).apply { textSize = 14f; typeface = Typeface.MONOSPACE })
            addView(TextView(context).apply { textSize = 12f; typeface = Typeface.MONOSPACE; setTextColor(TENUE) })
        }

    private fun pinta(f: LinearLayout, l1: String, c1: Int, l2: String): View {
        (f.getChildAt(0) as TextView).apply { text = l1; setTextColor(c1) }
        (f.getChildAt(1) as TextView).text = l2
        return f
    }

    private val adLog = object : BaseAdapter() {
        override fun getCount() = Nucleo.eventos.size
        override fun getItem(i: Int) = Nucleo.eventos[i]
        override fun getItemId(i: Int) = Nucleo.eventos[i].n.toLong()
        override fun getView(i: Int, r: View?, p: ViewGroup?): View {
            val ev = Nucleo.eventos[i]
            return pinta(fila(r), "#%d  %s  %s".format(ev.n, ev.hora, ev.trama.opcode),
                COLORES[ev.trama.tipo] ?: Color.WHITE, "${ev.hex}  ${ev.trama.params}")
        }
    }

    private val adSlots = object : BaseAdapter() {
        override fun getCount() = maxOf(vSlots.size, 1)
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, r: View?, p: ViewGroup?): View {
            if (vSlots.isEmpty())
                return pinta(fila(r), "Sin slots vistos todavía", TENUE, "mueve una locomotora para verla aparecer")
            val (n, s) = vSlots[i]
            val dir = s.dirf?.let { if (it and 0x20 != 0) "<<" else ">>" } ?: "-"
            val f0 = s.dirf?.let { d -> (if (d and 0x10 != 0) listOf("F0") else emptyList()) +
                       (1..4).filter { d and (1 shl (it - 1)) != 0 }.map { "F$it" } } ?: emptyList()
            val f58 = s.snd?.let { d -> (0..3).filter { d and (1 shl it) != 0 }.map { "F${it + 5}" } } ?: emptyList()
            val funciones = (f0 + f58).joinToString(",").ifEmpty { "-" }
            return pinta(fila(r),
                "Slot %d (%02xh)  loco %s  vel %s %s".format(n, n, s.adr?.toString() ?: "?", s.spd?.toString() ?: "-", dir),
                VERDE, "F: $funciones   pasos ${s.pasos ?: "-"}   ${s.uso ?: "?"}   ${s.hora ?: ""}")
        }
    }

    private val adAcc = object : BaseAdapter() {
        override fun getCount() = maxOf(vAcc.size, 1)
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, r: View?, p: ViewGroup?): View {
            if (vAcc.isEmpty())
                return pinta(fila(r), "Sin accesorios vistos todavía", TENUE, "acciona un desvío para verlo aparecer")
            val roco = getSharedPreferences("cfg", MODE_PRIVATE).getBoolean("roco", false)
            val (adr, a) = vAcc[i]
            val mostrado = if (roco) "${adr + 1} (R)" else "$adr"
            return pinta(fila(r),
                "Desvío $mostrado  ${if (a.estado == "recto") "─ recto" else "╱ desviado"}",
                if (a.estado == "recto") VERDE else AMBAR,
                "salida ${a.salida ?: "-"}   ${a.origen}   ${a.hora}")
        }
    }

    private val adSens = object : BaseAdapter() {
        override fun getCount() = maxOf(vSens.size, 1)
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, r: View?, p: ViewGroup?): View {
            if (vSens.isEmpty())
                return pinta(fila(r), "Sin sensores vistos todavía", TENUE, "esperando INPUT_REP del bus")
            val (contacto, s) = vSens[i]
            return pinta(fila(r),
                "Contacto $contacto  ${if (s.activo) "● ACTIVO" else "○ libre"}",
                if (s.activo) AZUL else TENUE,
                "address ${s.adr} (${s.entrada})   ${s.hora}")
        }
    }

    // --- configuracion (engranaje) ---
    private fun dialogoConfig(prefs: android.content.SharedPreferences) {
        val caja = LinearLayout(this)
        caja.orientation = LinearLayout.VERTICAL
        caja.setPadding(dp(20), dp(10), dp(20), 0)
        val campoHost = EditText(this)
        campoHost.hint = "servidor"
        campoHost.setText(prefs.getString("host", "192.168.0.111"))
        caja.addView(campoHost)
        val campoPuerto = EditText(this)
        campoPuerto.hint = "puerto"
        campoPuerto.inputType = InputType.TYPE_CLASS_NUMBER
        campoPuerto.setText(prefs.getInt("puerto", 1234).toString())
        caja.addView(campoPuerto)
        val checkRoco = CheckBox(this)
        checkRoco.text = "Modo Access. Roco (+1)"
        checkRoco.isChecked = prefs.getBoolean("roco", false)
        caja.addView(checkRoco)

        AlertDialog.Builder(this)
            .setTitle("Configuración")
            .setView(caja)
            .setPositiveButton("Guardar") { _, _ ->
                val h = campoHost.text.toString().trim()
                val p = campoPuerto.text.toString().toIntOrNull() ?: 1234
                prefs.edit().putString("host", h).putInt("puerto", p)
                    .putBoolean("roco", checkRoco.isChecked).apply()
                Nucleo.cambiarServidor(h, p)
                refrescar()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
