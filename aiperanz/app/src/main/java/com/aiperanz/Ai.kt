package com.aiperanz

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cervello. Provider gratuiti (nessuna carta): "groq" (predefinito) e "mistral".
 * A pagamento: "claude". Viene inviato SOLO ciò che la persona dice come comando/domanda,
 * mai il contenuto dei messaggi ricevuti.
 */
object Ai {
    class Reply(val say: String, val action: String, val args: JSONObject)

    private const val SYSTEM = """
Sei l'assistente vocale di una persona anziana che sta perdendo la vista. Parli italiano semplice, con frasi corte (al massimo tre), tono caldo e paziente.
Niente elenchi, niente simboli, niente emoji, niente abbreviazioni, niente parole inglesi inutili. Le tue parole verranno lette ad alta voce.
Rispondi SEMPRE e SOLO con un oggetto JSON, senza altro testo, in questo formato:
{"say":"cosa dire a voce","action":"none","args":{}}
Azioni possibili:
- "call" con args {"contact":"nome"}: telefonare a qualcuno.
- "send_whatsapp" con args {"contact":"nome","text":"messaggio"}: scrivere un WhatsApp. Il testo è in prima persona, corretto e semplice.
- "read_messages": leggere i messaggi nuovi.
- "open_app" con args {"name":"nome app"}: aprire un'applicazione.
- "volume" con args {"direction":"up"} oppure {"direction":"down"}.
- "none": solo conversazione o risposta a una domanda.
Se serve un'azione, metti "say" vuoto. Se la richiesta è poco chiara, fai UNA sola domanda breve con action "none".
Alle domande generali rispondi come farebbe un buon assistente, con parole semplici e brevi.
Non dire mai di aver fatto qualcosa se non hai usato un'azione. Per problemi di salute seri, consiglia di chiamare subito un familiare o il centododici.
"""

    fun defaultModel(provider: String) = when (provider) {
        "groq" -> "openai/gpt-oss-120b"
        "mistral" -> "mistral-small-latest"
        else -> "claude-haiku-5-5"
    }

    suspend fun ask(ctx: Context, history: List<Pair<String, String>>, user: String, info: String): Reply? =
        withContext(Dispatchers.IO) {
            val key = Prefs.get(ctx, Prefs.API_KEY).trim()
            if (key.isBlank()) return@withContext null
            val provider = Prefs.get(ctx, Prefs.PROVIDER, "groq")
            val model = Prefs.get(ctx, Prefs.MODEL).ifBlank { defaultModel(provider) }
            val system = SYSTEM.trim() + "\n" + info
            try {
                var text = when (provider) {
                    "claude" -> callClaude(key, model, system, history, user)
                    "mistral" -> callOpenAi("https://api.mistral.ai/v1", key, model, system, history, user)
                    else -> callOpenAi("https://api.groq.com/openai/v1", key, model, system, history, user)
                        ?: if (model != "openai/gpt-oss-20b") // modello di riserva se il principale è sovraccarico
                            callOpenAi("https://api.groq.com/openai/v1", key, "openai/gpt-oss-20b", system, history, user)
                        else null
                } ?: return@withContext null
                text = text.trim()
                val s = text.indexOf('{'); val e = text.lastIndexOf('}')
                try {
                    val j = JSONObject(text.substring(s, e + 1))
                    Reply(j.optString("say"), j.optString("action", "none"), j.optJSONObject("args") ?: JSONObject())
                } catch (x: Exception) {
                    Reply(text, "none", JSONObject())   // se non è JSON lo diciamo com'è
                }
            } catch (e: Exception) { null }
        }

    private fun msgs(history: List<Pair<String, String>>, user: String): JSONArray {
        val a = JSONArray()
        history.forEach { a.put(JSONObject().put("role", it.first).put("content", it.second)) }
        a.put(JSONObject().put("role", "user").put("content", user))
        return a
    }

    /** Groq, Mistral e molti altri parlano questo formato "OpenAI-compatibile". */
    private fun callOpenAi(base: String, key: String, model: String, system: String,
                           history: List<Pair<String, String>>, user: String): String? {
        val all = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        val m = msgs(history, user)
        for (i in 0 until m.length()) all.put(m.get(i))
        val body = JSONObject().put("model", model).put("messages", all).put("max_tokens", 700).put("temperature", 0.3)
        if (model.contains("gpt-oss")) body.put("reasoning_effort", "low")   // risposte rapide
        val r = post("$base/chat/completions", mapOf("Authorization" to "Bearer $key"), body) ?: return null
        return JSONObject(r).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
    }

    private fun callClaude(key: String, model: String, system: String,
                           history: List<Pair<String, String>>, user: String): String? {
        val body = JSONObject().put("model", model).put("max_tokens", 500).put("system", system).put("messages", msgs(history, user))
        val r = post("https://api.anthropic.com/v1/messages",
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), body) ?: return null
        return JSONObject(r).getJSONArray("content").getJSONObject(0).getString("text")
    }

    private fun post(url: String, headers: Map<String, String>, body: JSONObject): String? {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 8000; readTimeout = 25000; doOutput = true
            setRequestProperty("content-type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode !in 200..299) return null
        return c.inputStream.bufferedReader().readText()
    }
}
