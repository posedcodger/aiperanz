package com.aiperanz

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.telecom.TelecomManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tutto ciò che l'assistente può FARE sul telefono. */
object Actions {

    @SuppressLint("MissingPermission")
    fun call(ctx: Context, number: String) {
        val extras = Bundle().apply { putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
        ctx.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts("tel", number, null), extras)
    }

    @SuppressLint("MissingPermission")
    fun answerCall(ctx: Context) {
        ctx.getSystemService(TelecomManager::class.java).acceptRingingCall()
        // vivavoce automatico, così non deve cercare il tasto
        CoroutineScope(Dispatchers.Default).launch {
            delay(1500)
            @Suppress("DEPRECATION")
            ctx.getSystemService(AudioManager::class.java).isSpeakerphoneOn = true
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun declineCall(ctx: Context) {
        ctx.getSystemService(TelecomManager::class.java).endCall()
    }

    fun volume(ctx: Context, up: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java)
        repeat(2) {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0
            )
        }
    }

    fun battery(ctx: Context): Int =
        ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    fun openApp(ctx: Context, name: String): Boolean {
        val pm = ctx.packageManager
        val q = name.lowercase().trim()
        if (q.isBlank()) return false
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val ri = pm.queryIntentActivities(probe, 0).firstOrNull {
            val l = it.loadLabel(pm).toString().lowercase()
            l == q || l.contains(q) || q.contains(l)
        } ?: return false
        ctx.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    // ---------- Messaggi ----------

    /** Risponde a un messaggio: prima col tasto "Rispondi" della notifica, poi con WhatsApp + accessibilità. */
    suspend fun reply(ctx: Context, m: Inbox.Msg, text: String): Boolean {
        if (replyViaNotification(ctx, m, text)) return true
        if (!m.app.startsWith("WhatsApp")) return false
        val c = Contacts.find(ctx, m.sender) ?: return false
        return sendWhatsApp(ctx, c.number, text)
    }

    private fun replyViaNotification(ctx: Context, m: Inbox.Msg, text: String): Boolean {
        val a = m.action ?: return false
        val inputs = a.remoteInputs ?: return false
        if (inputs.isEmpty()) return false
        val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        val bundle = Bundle()
        for (ri in inputs) bundle.putCharSequence(ri.resultKey, text)
        RemoteInput.addResultsToIntent(inputs, intent, bundle)
        RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return try { a.actionIntent.send(ctx, 0, intent); true } catch (e: PendingIntent.CanceledException) { false }
    }

    /** Nuovo messaggio WhatsApp a un contatto: apre la chat col testo già scritto e preme "Invia". */
    suspend fun sendWhatsApp(ctx: Context, number: String, text: String): Boolean {
        val acc = AccessService.instance ?: return false
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b")
            .firstOrNull { ctx.packageManager.getLaunchIntentForPackage(it) != null } ?: return false
        val uri = Uri.parse("https://wa.me/${waNumber(ctx, number)}?text=${Uri.encode(text)}")
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return acc.clickSend()
    }

    private fun waNumber(ctx: Context, raw: String): String {
        val d = raw.filter { it.isDigit() || it == '+' }
        return when {
            d.startsWith("+") -> d.drop(1)
            d.startsWith("00") -> d.drop(2)
            else -> Prefs.get(ctx, Prefs.COUNTRY, "39") + d
        }
    }
}
