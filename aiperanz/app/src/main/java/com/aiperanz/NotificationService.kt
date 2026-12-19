package com.aiperanz

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Intercetta le notifiche di WhatsApp/SMS/Telegram e le trasforma in dialogo vocale. */
class NotificationService : NotificationListenerService() {

    companion object {
        val APPS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.google.android.apps.messaging" to "SMS",
            "com.samsung.android.messaging" to "SMS",
            "org.telegram.messenger" to "Telegram"
        )
        private val ANSWER = Regex("rispond|answer|accett", RegexOption.IGNORE_CASE)
        private val DECLINE = Regex("rifiut|decline|reject", RegexOption.IGNORE_CASE)
        private val ME = setOf("tu", "you", "io", "me")
    }

    private val lastSeen = HashMap<String, Long>()
    private var lastCallAt = 0L

    @Suppress("DEPRECATION")
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val label = APPS[sbn.packageName] ?: return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""

        // chiamata WhatsApp in arrivo
        if (n.category == Notification.CATEGORY_CALL) {
            if (!sbn.packageName.startsWith("com.whatsapp")) return
            val acts = n.actions ?: return
            val ans = acts.firstOrNull { ANSWER.containsMatchIn(it.title ?: "") } ?: return
            val dec = acts.firstOrNull { DECLINE.containsMatchIn(it.title ?: "") }
            val now = System.currentTimeMillis()
            if (now - lastCallAt > 15_000) { lastCallAt = now; Assistant.post(Event.WaCall(title, ans, dec)) }
            return
        }

        val action = n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val chat = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: title
        val last = lastSeen[sbn.key] ?: 0L
        var newest = last
        val out = ArrayList<Inbox.Msg>()

        val arr = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (arr != null) {
            for (p in arr) {
                val b = p as? Bundle ?: continue
                val text = b.getCharSequence("text")?.toString() ?: continue
                val time = b.getLong("time")
                if (time <= last) continue
                newest = maxOf(newest, time)
                val s = b.getCharSequence("sender")?.toString()
                val person = b.get("sender_person")
                if (s.isNullOrBlank() && person == null) continue          // messaggio scritto da lei stessa
                val name = s?.takeIf { it.isNotBlank() }
                    ?: (person as? Bundle)?.getCharSequence("name")?.toString() ?: title
                if (name.lowercase() in ME) continue
                out += Inbox.Msg(sbn.key, label, chat, name, text, isGroup, time, action)
            }
        } else if (action != null) {
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
            if (sbn.postTime > last) {
                newest = sbn.postTime
                out += Inbox.Msg(sbn.key, label, chat, title, text, isGroup, sbn.postTime, action)
            }
        }
        lastSeen[sbn.key] = newest
        if (out.isEmpty()) return
        Inbox.unread.addAll(out)
        Assistant.post(Event.Incoming(out))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // se ha letto il messaggio sullo schermo, non glielo rileggiamo
        Inbox.unread.removeAll { it.key == sbn.key }
    }
}
