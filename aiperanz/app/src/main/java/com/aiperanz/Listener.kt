package com.aiperanz

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Orecchio: ascolta una frase in italiano e restituisce il testo (o null se non sente nulla). */
class Listener(private val ctx: Context) {

    suspend fun listen(timeoutMs: Long = 12_000): String? = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return@withContext null
        suspendCancellableCoroutine<String?> { cont ->
            val main = Handler(Looper.getMainLooper())
            val rec = SpeechRecognizer.createSpeechRecognizer(ctx)
            val done = AtomicBoolean(false)

            fun finish(r: String?) {
                if (!done.compareAndSet(false, true)) return
                main.removeCallbacksAndMessages(null)
                rec.destroy()
                if (cont.isActive) cont.resume(r)
            }

            rec.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) =
                    finish(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                override fun onError(error: Int) = finish(null)
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })

            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                // gli anziani parlano piano e fanno pause: aspettiamo di più prima di chiudere
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            }
            rec.startListening(i)
            main.postDelayed({ finish(null) }, timeoutMs)
            cont.invokeOnCancellation { main.post { finish(null) } }
        }
    }
}
