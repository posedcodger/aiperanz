package com.aiperanz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** All'accensione del telefono riapre per un attimo l'app (permesso "sopra le altre app") che riavvia il servizio. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        SecureAccess.ensure(c)
        if (!Settings.canDrawOverlays(c)) return
        c.startActivity(
            Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("boot", true)
        )
    }
}
