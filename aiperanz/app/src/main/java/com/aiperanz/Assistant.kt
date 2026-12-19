package com.aiperanz

import android.app.Notification
import android.content.Context
import android.telephony.TelephonyManager
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed class Event {
    class Incoming(val msgs: List<Inbox.Msg>, val reminder: Boolean = false) : Event()
    object Activate : Event()
    object Help : Event()      // ha detto "aiuto" (parola sempre in ascolto)
    class PhoneCall(val number: String?) : Event()
    class WaCall(val who: String, val answer: Notification.Action?, val decline: Notification.Action?) : Event()
}

sealed class Answer {
    object Yes : Answer()
    object No : Answer()
    object Repeat : Answer()
    object Silence : Answer()
    class Other(val text: String) : Answer()
}

/** Il "direttore d'orchestra": riceve gli eventi (messaggio, chiamata, pressione) e conduce il dialogo vocale. */
object Assistant {
    private const val TAG = "Aiperanz"
    lateinit var app: Context; private set
    lateinit var speaker: Speaker; private set
    lateinit var listener: Listener; private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = Channel<Event>(Channel.UNLIMITED)
    @Volatile private var current: Job? = null
    @Volatile private var currentIsCall = false
    @Volatile private var ringing = false
    @Volatile private var lastNumber: String? = null
    private var started = false
    private val history = mutableListOf<Pair<String, String>>()

    fun init(ctx: Context) {
        if (started) return
        started = true
        app = ctx.applicationContext
        speaker = Speaker(app)
        listener = Listener(app)
        scope.launch {
            for (e in events) {
                WakeWord.pause("dialog")          // il microfono serve al dialogo
                val job = launch {
                    try { handle(e) }
                    catch (c: CancellationException) { throw c }
                    catch (x: Exception) { Log.e(TAG, "errore nel dialogo", x) }
                }
                current = job
                job.join()
                WakeWord.resume("dialog")         // torna in ascolto della parola d'attivazione
            }
        }
    }

    fun post(e: Event) {
        // chiamate e pressione del tasto hanno la precedenza: interrompono ciò che sta parlando
        if (e is Event.PhoneCall || e is Event.WaCall || e is Event.Activate || e is Event.Help) current?.cancel()
        events.trySend(e)
    }

    fun onPhoneState(state: String?, number: String?) {
        if (state == TelephonyManager.EXTRA_STATE_RINGING) {
            if (number != null) lastNumber = number
            if (!ringing) {
                ringing = true
                scope.launch { delay(900); if (ringing) post(Event.PhoneCall(lastNumber)) }  // aspetta il numero
            }
        } else {
            ringing = false
            lastNumber = null
            // durante la telefonata il microfono è della chiamata
            if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) WakeWord.pause("call") else WakeWord.resume("call")
            if (currentIsCall) current?.cancel()   // ha risposto da sola o ha riattaccato chi chiamava
        }
    }

    private suspend fun handle(e: Event) {
        currentIsCall = e is Event.PhoneCall || e is Event.WaCall
        try {
            when (e) {
                is Event.Incoming -> onIncoming(e)
                is Event.Activate -> onActivate()
                is Event.Help -> onHelp()
                is Event.PhoneCall -> onPhoneCall(e.number)
                is Event.WaCall -> onWaCall(e)
            }
        } finally { currentIsCall = false }
    }

    // ================= CHIAMATE =================

    private suspend fun onPhoneCall(number: String?) {
        val name = number?.let { Contacts.nameOf(app, it) }
        val who = name ?: if (number.isNullOrBlank()) "un numero sconosciuto" else "un numero che non è in rubrica"
        when (askYesNo("Ti sta chiamando $who. Vuoi rispondere?", 4)) {
            Answer.Yes -> { speaker.say("Rispondo."); Actions.answerCall(app) }
            Answer.No -> { speaker.say("Va bene, non rispondo."); Actions.declineCall(app) }
            else -> {}
        }
    }

    private suspend fun onWaCall(e: Event.WaCall) {
        when (askYesNo("Chiamata WhatsApp da ${e.who}. Vuoi rispondere?", 3)) {
            Answer.Yes -> e.answer?.actionIntent?.send()
            Answer.No -> e.decline?.actionIntent?.send()
            else -> {}
        }
    }

    // ================= MESSAGGI =================

    private suspend fun onIncoming(e: Event.Incoming) {
        val msgs = e.msgs.filter { !it.read }
        if (msgs.isEmpty()) return
        val f = msgs.first()
        val n = msgs.size
        val intro = (if (n == 1) "Ti è arrivato un messaggio" else "Ti sono arrivati $n messaggi") +
            " ${f.app} " + (if (f.isGroup) "nel gruppo ${f.chat}" else "da ${f.sender}") +
            ". Vuoi che ${if (n == 1) "lo" else "li"} legga?"
        when (val a = askYesNo(intro)) {
            Answer.Yes -> readAndOffer(msgs)
            is Answer.Other -> handleCommand(a.text)
            Answer.Silence -> {
                if (!e.reminder) scope.launch {      // non ha sentito: riprova una volta dopo 3 minuti
                    delay(180_000)
                    val still = msgs.filter { !it.read }
                    if (still.isNotEmpty()) post(Event.Incoming(still, true))
                }
            }
            else -> speaker.say("Va bene. Quando vuoi, dimmi: leggi i messaggi.")
        }
    }

    private suspend fun readUnread() {
        val msgs = Inbox.unread.filter { !it.read }
        if (msgs.isEmpty()) { speaker.say("Non ci sono messaggi nuovi."); return }
        speaker.say(if (msgs.size == 1) "C'è un messaggio nuovo." else "Ci sono ${msgs.size} messaggi nuovi.")
        readAndOffer(msgs)
    }

    private suspend fun readAndOffer(msgs: List<Inbox.Msg>) {
        for ((_, group) in msgs.groupBy { it.key }) {
            for (m in group) { speaker.say(spoken(m)); m.read = true }
            Inbox.unread.removeAll(group.toSet())
            val last = group.last()
            val canReply = last.action != null || Contacts.find(app, last.sender) != null
            if (!canReply) continue
            when (val r = askYesNo("Vuoi rispondere?", 2)) {
                Answer.Yes -> compose(last, null)
                is Answer.Other -> compose(last, r.text)   // ha già detto direttamente la risposta
                else -> speaker.say("Va bene.")
            }
        }
    }

    private fun spoken(m: Inbox.Msg): String {
        val raw = m.text
        return when {
            raw.contains("🎤") || (raw.contains("vocale", true) && raw.length < 40) ->
                "${m.sender} ti ha mandato un messaggio vocale, che non riesco a leggere."
            (raw.contains("📷") || raw.startsWith("Foto")) && raw.length < 20 ->
                "${m.sender} ti ha mandato una foto."
            else -> "${m.sender} dice: ${clean(raw)}"
        }
    }

    private fun clean(s: String): String =
        s.replace(Regex("https?://\\S+"), " un link ")
            .replace(Regex("[\\p{So}\\p{Sk}\\x{1F000}-\\x{1FAFF}\\x{FE0F}\\x{200D}]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    private suspend fun compose(target: Inbox.Msg, preset: String?) {
        var text = preset
        for (attempt in 1..3) {
            if (text == null) {
                speaker.say("Dimmi cosa vuoi scrivere.")
                text = listener.listen(15_000)
                if (text == null) { speaker.say("Non ho sentito niente."); continue }
            }
            val t = (text ?: continue).replaceFirstChar { it.uppercase() }
            if (Prefs.flag(app, Prefs.CONFIRM)) {
                when (askYesNo("Ho capito: $t. Lo mando?", 2)) {
                    Answer.Yes -> {}
                    Answer.No -> { text = null; speaker.say("Va bene, riproviamo."); continue }
                    else -> { speaker.say("Non ho inviato niente."); return }
                }
            }
            val ok = Actions.reply(app, target, t)
            speaker.say(if (ok) "Fatto. Messaggio inviato." else "Non sono riuscita a inviarlo.")
            return
        }
        speaker.say("Non ho inviato niente.")
    }

    // ================= CONVERSAZIONE / COMANDI =================

    private suspend fun onActivate() {
        val name = Prefs.get(app, Prefs.NAME)
        speaker.say(if (name.isBlank()) "Dimmi pure." else "Dimmi pure, $name.")
        var silent = 0
        while (true) {
            val said = listener.listen(12_000)
            if (said == null) {
                if (++silent >= 2) { speaker.say("Va bene. Se hai bisogno, tocca lo schermo."); return }
                speaker.say("Ti ascolto.")
                continue
            }
            silent = 0
            if (isStop(said)) { speaker.say("Va bene."); return }
            if (!handleCommand(said)) return
        }
    }

    /** @return true se la conversazione può continuare (es. risposta a una domanda), false se il compito è finito. */
    private suspend fun handleCommand(raw: String): Boolean {
        val t = raw.lowercase(Locale.ITALIAN).trim()

        if (Regex("\\b(aiuto|emergenza|soccorso|sto male)\\b").containsMatchIn(t)) { emergency(); return false }
        if (t.contains("ambulanza") || Regex("\\b(112|carabinieri|polizia)\\b").containsMatchIn(t)) {
            if (askYesNo("Vuoi che chiami il numero di emergenza, centododici?", 2) == Answer.Yes) {
                speaker.say("Chiamo il centododici."); Actions.call(app, "112")
            }
            return false
        }
        if (Regex("(legg|ascolt|senti).*(messagg|whatsapp)").containsMatchIn(t)) { readUnread(); return false }
        Regex("^(?:chiama|telefona a|telefona)\\s+(?:a |il |la )?(.+)").find(t)?.let {
            callByName(it.groupValues[1]); return false
        }
        Regex("^(?:scrivi|manda|invia)(?: un messaggio| un whatsapp)? a (\\S+) (?:che|dicendo) (.+)").find(t)?.let {
            sendTo(it.groupValues[1], it.groupValues[2]); return false
        }
        if (Regex("che or[ea]").containsMatchIn(t)) { speaker.say(timeText()); return true }
        if (Regex("che giorno|che data|la data").containsMatchIn(t)) { speaker.say(dateText()); return true }
        if (Regex("batteria|carica").containsMatchIn(t)) {
            speaker.say("La batteria è al ${Actions.battery(app)} per cento."); return true
        }
        if (t.contains("volume") || t.contains("più forte") || t.contains("più piano")) {
            val up = Regex("alz|aument|più forte|più alto").containsMatchIn(t)
            Actions.volume(app, up); speaker.say(if (up) "Ho alzato il volume." else "Ho abbassato il volume."); return true
        }

        // tutto il resto lo capisce l'intelligenza artificiale
        val r = Ai.ask(app, history, raw, info())
        if (r == null) {
            speaker.say(
                if (Prefs.get(app, Prefs.API_KEY).isBlank())
                    "Per questa domanda serve internet e la chiave dell'assistente. Chiedi a un familiare di impostarla. Intanto posso chiamare, leggere e scrivere messaggi."
                else "Non riesco a collegarmi a internet adesso. Riprova tra poco."
            )
            return false
        }
        remember(raw, r.say.ifBlank { "Fatto." })
        return when (r.action) {
            "call" -> { callByName(r.args.optString("contact")); false }
            "send_whatsapp" -> { sendTo(r.args.optString("contact"), r.args.optString("text")); false }
            "read_messages" -> { readUnread(); false }
            "open_app" -> {
                val n = r.args.optString("name")
                if (Actions.openApp(app, n)) speaker.say("Apro $n.") else speaker.say("Non trovo l'applicazione $n.")
                false
            }
            "volume" -> {
                val up = r.args.optString("direction") == "up"
                Actions.volume(app, up); speaker.say(if (up) "Ho alzato il volume." else "Ho abbassato il volume."); false
            }
            else -> { speaker.say(r.say.ifBlank { "Scusa, non ho capito. Puoi ripetere?" }); true }
        }
    }

    private suspend fun callByName(name: String) {
        val c = Contacts.find(app, name)
        if (c == null) { speaker.say("Non trovo $name in rubrica."); return }
        speaker.say("Chiamo ${c.name}.")
        Actions.call(app, c.number)
    }

    private suspend fun sendTo(name: String, text: String) {
        val c = Contacts.find(app, name)
        if (c == null) { speaker.say("Non trovo $name in rubrica."); return }
        val t = text.trim().replaceFirstChar { it.uppercase() }
        if (t.isBlank()) { speaker.say("Non ho capito cosa scrivere."); return }
        if (Prefs.flag(app, Prefs.CONFIRM) &&
            askYesNo("Scrivo a ${c.name}: $t. Va bene?", 2) != Answer.Yes) { speaker.say("Non ho inviato niente."); return }
        val ok = Actions.sendWhatsApp(app, c.number, t)
        speaker.say(if (ok) "Fatto. Messaggio inviato a ${c.name}." else "Non sono riuscita a inviarlo.")
    }

    /** Ha detto "aiuto" da lontano: avvisa, dà 5 secondi per fermarsi, poi chiama. Il silenzio = chiama. */
    private suspend fun onHelp() {
        val num = Prefs.get(app, Prefs.EMERGENCY)
        if (num.isBlank()) {
            if (askYesNo("Ho sentito aiuto. Vuoi che chiami il centododici?", 2) == Answer.Yes) {
                speaker.say("Chiamo il centododici."); Actions.call(app, "112")
            }
            return
        }
        speaker.say("Ho sentito aiuto. Chiamo ${Prefs.get(app, Prefs.EMERGENCY_NAME).ifBlank { "un tuo familiare" }}. Se è un errore, dì stop.")
        val r = listener.listen(5_000)
        if (r != null && classify(r) == Answer.No) { speaker.say("Va bene, non chiamo."); return }
        Actions.call(app, num)
    }

    private suspend fun emergency() {
        val num = Prefs.get(app, Prefs.EMERGENCY)
        if (num.isBlank()) {
            speaker.say("Non c'è un numero di emergenza salvato. Per chiamare l'ambulanza, dimmi: chiama l'ambulanza.")
            return
        }
        speaker.say("Chiamo subito ${Prefs.get(app, Prefs.EMERGENCY_NAME).ifBlank { "un tuo familiare" }}.")
        Actions.call(app, num)
    }

    // ================= UTILITÀ =================

    private suspend fun askYesNo(prompt: String, tries: Int = 3): Answer {
        var p = prompt
        for (i in 1..tries) {
            speaker.say(p)
            val heard = listener.listen()
            if (heard == null) { p = "Non ti ho sentito. $prompt"; continue }
            when (val a = classify(heard)) {
                Answer.Repeat -> p = prompt
                Answer.Silence -> p = "Non ti ho sentito. $prompt"
                else -> return a
            }
        }
        return Answer.Silence
    }

    private val YES = setOf("si", "sì", "certo", "certamente", "ok", "okay", "va", "dai", "leggi", "leggimelo", "leggilo",
        "leggimeli", "rispondi", "rispondo", "rispondere", "volentieri", "esatto", "sicuro", "sicuramente", "invia",
        "manda", "mandalo", "confermo", "giusto", "yes")
    private val NO = setOf("no", "non", "niente", "dopo", "stop", "basta", "annulla", "ferma", "rifiuta", "rifiuto",
        "chiudi", "lascia", "nulla")
    private val REPEAT = setOf("cosa", "come", "ripeti", "ripetere", "eh", "chi", "scusa", "cos'è")

    private fun classify(s: String): Answer {
        val low = s.lowercase(Locale.ITALIAN)
        val w = low.replace(Regex("[^\\p{L}\\s']"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        fun has(set: Set<String>) = w.any { it in set }
        return when {
            w.isEmpty() -> Answer.Silence
            low.contains("non ho capito") || (w.size <= 3 && has(REPEAT)) -> Answer.Repeat
            w.first() in NO || (w.size <= 3 && has(NO)) -> Answer.No
            w.first() in YES || (w.size <= 3 && has(YES)) -> Answer.Yes
            else -> Answer.Other(s)
        }
    }

    private fun isStop(s: String): Boolean {
        val w = s.lowercase(Locale.ITALIAN).split(" ")
        return w.size <= 3 && w.any { it in setOf("basta", "stop", "niente", "nulla", "grazie", "ciao", "arrivederci") }
    }

    private fun remember(user: String, say: String) {
        history += "user" to user
        history += "assistant" to say
        while (history.size > 12) { history.removeAt(0); history.removeAt(0) }
    }

    private fun info(): String =
        "Informazioni attuali: ${timeText()}. ${dateText()}. Batteria al ${Actions.battery(app)} per cento." +
            Prefs.get(app, Prefs.NAME).let { if (it.isBlank()) "" else " La persona si chiama $it." }

    private fun timeText(): String {
        val c = Calendar.getInstance()
        val h = c.get(Calendar.HOUR_OF_DAY); val m = c.get(Calendar.MINUTE)
        val base = if (h == 1) "È l'una" else "Sono le $h"
        return if (m == 0) "$base in punto" else "$base e $m"
    }

    private fun dateText(): String =
        "Oggi è " + SimpleDateFormat("EEEE d MMMM yyyy", Locale.ITALIAN).format(Date())
}
