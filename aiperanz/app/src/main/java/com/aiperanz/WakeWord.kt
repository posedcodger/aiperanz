package com.aiperanz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Sempre in ascolto, tutto sul telefono (offline, gratis, niente viene inviato a nessuno).
 * Riconosce solo poche parole: la parola d'attivazione (default "assistente") e "aiuto".
 * Il microfono viene lasciato libero mentre l'assistente dialoga o c'è una telefonata.
 */
object WakeWord {
    const val MODEL_NAME = "vosk-model-small-it-0.22"
    const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
    private const val TAG = "WakeWord"

    private val reasons = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var model: Model? = null
    @Volatile private var thread: Thread? = null
    @Volatile private var running = false
    private lateinit var appCtx: Context

    fun modelDir(ctx: Context) = File(ctx.filesDir, MODEL_NAME)
    fun modelReady(ctx: Context) = File(modelDir(ctx), "am/final.mdl").exists()
    fun isRunning() = thread?.isAlive == true

    @Synchronized
    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        if (thread?.isAlive == true) return
        running = true
        thread = Thread({ loop() }, "wakeword").also { it.isDaemon = true; it.start() }
    }

    fun pause(reason: String) { reasons.add(reason) }
    fun resume(reason: String) { reasons.remove(reason) }

    private fun wakeWord() = Prefs.get(appCtx, Prefs.WAKE, "assistente").lowercase().trim().ifBlank { "assistente" }

    private fun loop() {
        try { LibVosk.setLogLevel(LogLevel.WARNINGS) } catch (_: Throwable) {}
        while (running) {
            try {
                val micOk = appCtx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (reasons.isNotEmpty() || !modelReady(appCtx) || !micOk) { Thread.sleep(500); continue }
                val m = model ?: Model(modelDir(appCtx).absolutePath).also { model = it }
                listenOnce(m)
            } catch (e: InterruptedException) {
                return
            } catch (e: Throwable) {
                Log.e(TAG, "errore", e)
                Thread.sleep(3000)
            }
        }
    }

    private fun listenOnce(m: Model) {
        val wake = wakeWord()
        val grammar = JSONArray(listOf(wake, "ehi $wake", "ciao $wake", "aiuto", "[unk]")).toString()
        val rate = 16000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        @Suppress("MissingPermission")
        val ar = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, 8192)
        )
        if (ar.state != AudioRecord.STATE_INITIALIZED) { ar.release(); Thread.sleep(2000); return }
        val rec = Recognizer(m, rate.toFloat(), grammar)
        val buf = ByteArray(4096)
        try {
            ar.startRecording()
            while (running && reasons.isEmpty()) {
                val n = ar.read(buf, 0, buf.size)
                if (n <= 0) continue
                val text = if (rec.acceptWaveForm(buf, n)) JSONObject(rec.result).optString("text")
                else JSONObject(rec.partialResult).optString("partial")
                if (text.isBlank()) continue
                if (text.contains("aiuto") && Prefs.flag(appCtx, Prefs.HELP_WORD)) { trigger(Event.Help); return }
                if (text.contains(wake)) { trigger(Event.Activate); return }
            }
        } finally {
            try { ar.stop() } catch (_: Exception) {}
            ar.release()
            rec.close()
        }
    }

    private fun trigger(e: Event) {
        pause("dialog")          // libera subito il microfono per il riconoscimento del comando
        Assistant.post(e)
    }
}
