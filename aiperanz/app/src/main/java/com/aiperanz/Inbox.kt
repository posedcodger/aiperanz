package com.aiperanz

import android.app.Notification
import java.util.concurrent.CopyOnWriteArrayList

/** Messaggi arrivati e non ancora letti ad alta voce. */
object Inbox {
    class Msg(
        val key: String,            // chiave della notifica (una per conversazione)
        val app: String,            // "WhatsApp", "SMS"...
        val chat: String,           // nome conversazione / gruppo
        val sender: String,         // chi ha scritto
        val text: String,
        val isGroup: Boolean,
        val time: Long,
        val action: Notification.Action?,   // azione "Rispondi" della notifica
        @Volatile var read: Boolean = false
    )

    val unread = CopyOnWriteArrayList<Msg>()
}
