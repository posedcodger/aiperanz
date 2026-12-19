package com.aiperanz

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.core.app.NotificationManagerCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object Status {
    val PERMS: Array<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.CALL_PHONE); add(Manifest.permission.ANSWER_PHONE_CALLS)
        add(Manifest.permission.READ_PHONE_STATE); add(Manifest.permission.READ_CALL_LOG)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun permsOk(c: Context) = PERMS.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    fun notifOk(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    fun accOk(c: Context) = (Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
        .contains(c.packageName)
    fun overlayOk(c: Context) = Settings.canDrawOverlays(c)
    fun battOk(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
}

/** Pagina per i familiari: permessi, parola d'attivazione, IA gratuita, numero di emergenza. */
class SetupActivity : Activity() {
    private val fields = LinkedHashMap<String, EditText>()
    private lateinit var status: TextView
    private lateinit var confirm: Switch
    private lateinit var helpWord: Switch
    private lateinit var provider: Spinner
    private lateinit var dl: Button
    private val providers = listOf("groq" to "Groq (gratis, consigliato)", "mistral" to "Mistral (gratis)", "claude" to "Claude (a pagamento)")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 64) }
        setContentView(ScrollView(this).apply { addView(root) })

        root.addView(TextView(this).apply { text = "Configurazione per i familiari"; textSize = 24f })
        status = TextView(this).apply { textSize = 17f; setPadding(0, 16, 0, 16) }
        root.addView(status)

        fun section(t: String) = root.addView(TextView(this).apply { text = t; setPadding(0, 28, 0, 0) })
        fun btn(t: String, go: () -> Unit): Button = Button(this).apply { text = t; setOnClickListener { go() } }.also { root.addView(it) }

        section("PASSAGGI SUL TELEFONO (se non hai usato il computer con setup_adb)")
        btn("1. Dai i permessi di base") { requestPermissions(Status.PERMS, 1) }
        btn("2. Consenti l'accesso alle notifiche") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        btn("3. Attiva il servizio di accessibilità") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("4. Consenti 'sopra le altre app'") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("5. Non risparmiare batteria a questa app") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }

        section("ASCOLTO SEMPRE ATTIVO (funziona offline, gratis)")
        dl = btn(if (WakeWord.modelReady(this)) "Parola d'attivazione: pronta ✔" else "Scarica il riconoscimento vocale (50 MB, usa il Wi-Fi)") {
            if (!WakeWord.modelReady(this)) downloadModel()
        }
        fun field(label: String, key: String, secret: Boolean = false, def: String = "") {
            section(label)
            val e = EditText(this).apply {
                setText(Prefs.get(this@SetupActivity, key, def))
                if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            fields[key] = e; root.addView(e)
        }
        field("Parola per chiamare l'assistente (una parola italiana, es. assistente)", Prefs.WAKE, def = "assistente")
        helpWord = Switch(this).apply {
            text = "Se dice 'aiuto' chiama subito il numero di emergenza"
            isChecked = Prefs.flag(this@SetupActivity, Prefs.HELP_WORD); setPadding(0, 24, 0, 8)
        }
        root.addView(helpWord)

        section("INTELLIGENZA ARTIFICIALE (per le domande libere)")
        provider = Spinner(this).apply {
            adapter = ArrayAdapter(this@SetupActivity, android.R.layout.simple_spinner_dropdown_item, providers.map { it.second })
            setSelection(providers.indexOfFirst { it.first == Prefs.get(this@SetupActivity, Prefs.PROVIDER, "groq") }.coerceAtLeast(0))
        }
        root.addView(provider)
        root.addView(TextView(this).apply {
            text = "Chiave gratuita Groq: vai su console.groq.com, accedi con la email, poi 'API Keys' → 'Create API Key'. " +
                "Mistral: console.mistral.ai (piano gratuito 'Experiment'). Nessuna carta di credito."
            textSize = 14f
        })
        field("Chiave API (si incolla qui)", Prefs.API_KEY, secret = true)
        field("Modello (lascia vuoto per quello consigliato)", Prefs.MODEL)

        section("PERSONA E EMERGENZE")
        field("Nome della persona (per salutarla)", Prefs.NAME)
        field("Numero di emergenza (es. +39333...)", Prefs.EMERGENCY)
        field("Nome di chi risponde (es. Marco)", Prefs.EMERGENCY_NAME)
        field("Prefisso internazionale (Italia = 39)", Prefs.COUNTRY, def = "39")
        field("Velocità della voce (0.7 lenta … 1.0 normale)", Prefs.RATE, def = "0.85")
        confirm = Switch(this).apply {
            text = "Chiedi conferma prima di inviare un messaggio"
            isChecked = Prefs.flag(this@SetupActivity, Prefs.CONFIRM); setPadding(0, 32, 0, 32)
        }
        root.addView(confirm)

        btn("Avvia l'assistente") { save(); AssistantService.start(this); Toast.makeText(this, "Assistente avviato", Toast.LENGTH_SHORT).show() }
        btn("Prova: parla con l'assistente") { save(); Assistant.post(Event.Activate) }
    }

    private fun save() {
        fields.forEach { (k, e) -> Prefs.set(this, k, e.text.toString().trim()) }
        Prefs.set(this, Prefs.PROVIDER, providers[provider.selectedItemPosition].first)
        Prefs.setFlag(this, Prefs.CONFIRM, confirm.isChecked)
        Prefs.setFlag(this, Prefs.HELP_WORD, helpWord.isChecked)
    }

    override fun onPause() { save(); super.onPause() }

    override fun onResume() {
        super.onResume()
        fun m(ok: Boolean) = if (ok) "✔" else "✘"
        status.text = "${m(Status.permsOk(this))} Permessi di base\n${m(Status.notifOk(this))} Accesso alle notifiche\n" +
            "${m(Status.accOk(this))} Accessibilità\n${m(Status.overlayOk(this))} Sopra le altre app\n" +
            "${m(Status.battOk(this))} Batteria non limitata\n${m(WakeWord.modelReady(this))} Riconoscimento parola d'attivazione\n" +
            "${m(SecureAccess.canWrite(this))} Riattivazione automatica (setup_adb)"
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(r, p, g)
        onResume()
        if (Status.permsOk(this)) AssistantService.start(this)
    }

    // ---------- download del modello vocale italiano (Vosk, licenza Apache 2.0) ----------
    private fun downloadModel() {
        dl.isEnabled = false
        Thread {
            try {
                val zip = File(cacheDir, "model.zip")
                val c = URL(WakeWord.MODEL_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 30000
                val total = c.contentLengthLong
                c.inputStream.use { i ->
                    zip.outputStream().use { o ->
                        val buf = ByteArray(65536); var done = 0L; var n: Int; var last = -1
                        while (i.read(buf).also { n = it } > 0) {
                            o.write(buf, 0, n); done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != last) { last = pct; runOnUiThread { dl.text = "Download… $pct%" } }
                            }
                        }
                    }
                }
                runOnUiThread { dl.text = "Installazione…" }
                unzip(zip, filesDir)
                zip.delete()
                runOnUiThread { dl.text = "Parola d'attivazione: pronta ✔"; onResume() }
            } catch (e: Exception) {
                runOnUiThread {
                    dl.isEnabled = true; dl.text = "Errore, riprova (serve internet)"
                    Toast.makeText(this, e.message ?: "errore", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun unzip(zip: File, dest: File) {
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                val out = File(dest, e.name)
                if (!out.canonicalPath.startsWith(dest.canonicalPath + File.separator)) throw SecurityException("zip non valido")
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                z.closeEntry(); e = z.nextEntry
            }
        }
    }
}
