package com.aiperanz

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/** Voce: parla lentamente, in italiano, e aspetta di aver finito prima di tornare. */
class Speaker(private val ctx: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var tts: TextToSpeech? = null

    init {
        // volume di partenza comodo, se il telefono è quasi muto
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < max / 2)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 0.8).toInt(), 0)

        tts = TextToSpeech(ctx) { status ->
            val t = tts
            if (status == TextToSpeech.SUCCESS && t != null) {
                t.language = Locale.ITALIAN
                t.setAudioAttributes(attrs)
                t.setSpeechRate(Prefs.get(ctx, Prefs.RATE, "0.85").toFloatOrNull() ?: 0.85f)
                t.voices?.filter { it.locale.language == "it" && !it.isNetworkConnectionRequired }
                    ?.maxByOrNull { it.quality }?.let { t.voice = it }
                ready.complete(true)
            } else ready.complete(false)
        }
    }

    suspend fun say(text: String) {
        if (text.isBlank() || !ready.await()) return
        val t = tts ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs).build()
        am.requestAudioFocus(req)
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                val id = UUID.randomUUID().toString()
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(u: String?) {}
                    override fun onDone(u: String?) { if (u == id && cont.isActive) cont.resume(Unit) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(u: String?) { if (u == id && cont.isActive) cont.resume(Unit) }
                    override fun onError(u: String?, code: Int) { if (u == id && cont.isActive) cont.resume(Unit) }
                })
                cont.invokeOnCancellation { t.stop() }
                t.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, id)
            }
        } finally {
            am.abandonAudioFocusRequest(req)
        }
    }
}
