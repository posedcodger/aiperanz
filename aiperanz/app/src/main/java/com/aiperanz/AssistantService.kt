package com.aiperanz

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Servizio sempre attivo: tiene sveglio l'ascolto della parola d'attivazione e "ripara" i permessi che il telefono spegne. */
class AssistantService : Service() {

    companion object {
        private const val CH = "assistente"
        fun start(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, AssistantService::class.java))
    }

    private var wl: PowerManager.WakeLock? = null
    private val h = Handler(Looper.getMainLooper())
    private val keepAlive = object : Runnable {
        override fun run() {
            SecureAccess.ensure(this@AssistantService)       // riattiva accessibilità/notifiche se spente
            WakeWord.start(this@AssistantService)            // riavvia l'ascolto se si fosse fermato
            h.postDelayed(this, 30_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Assistant.init(applicationContext)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Assistente attivo", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Assistente attivo")
            .setContentText("Sono in ascolto")
            .setContentIntent(open)
            .setOngoing(true).build()
        try {
            ServiceCompat.startForeground(
                this, 1, n,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            )
        } catch (e: Exception) { stopSelf(); return }   // microfono non ancora autorizzato

        wl = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aiperanz:ascolto").apply { acquire() }
        h.post(keepAlive)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null
    override fun onDestroy() { h.removeCallbacks(keepAlive); wl?.release(); super.onDestroy() }
}
