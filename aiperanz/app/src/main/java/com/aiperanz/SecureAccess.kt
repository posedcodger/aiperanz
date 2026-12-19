package com.aiperanz

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Con il permesso WRITE_SECURE_SETTINGS (concesso una volta da computer, vedi setup_adb.sh)
 * l'app riattiva DA SOLA accessibilità e accesso alle notifiche, anche se il telefono li spegne.
 * Senza il permesso non fa nulla (restano i passaggi manuali nella pagina Configurazione).
 */
object SecureAccess {
    fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun ensure(ctx: Context) {
        if (!canWrite(ctx)) return
        try {
            val cr = ctx.contentResolver
            addTo(ctx, "enabled_accessibility_services", ComponentName(ctx, AccessService::class.java).flattenToString())
            Settings.Secure.putString(cr, Settings.Secure.ACCESSIBILITY_ENABLED, "1")
            addTo(ctx, "enabled_notification_listeners", ComponentName(ctx, NotificationService::class.java).flattenToString())
        } catch (e: Exception) { /* meglio non crashare */ }
    }

    private fun addTo(ctx: Context, key: String, component: String) {
        val cur = Settings.Secure.getString(ctx.contentResolver, key) ?: ""
        if (cur.split(":").contains(component)) return
        Settings.Secure.putString(ctx.contentResolver, key, if (cur.isBlank()) component else "$cur:$component")
    }
}
