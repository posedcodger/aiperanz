package com.aiperanz

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/**
 * Due compiti:
 * 1) premere "Invia" in WhatsApp dopo aver aperto la chat col testo già scritto;
 * 2) attivare l'assistente tenendo premuti insieme VOLUME + e VOLUME - (anche a schermo spento).
 */
class AccessService : AccessibilityService() {

    companion object { @Volatile var instance: AccessService? = null }

    private var up = false
    private var down = false
    private var fired = false

    override fun onServiceConnected() { instance = this; Assistant.init(applicationContext) }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode
        if (k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val pressed = e.action == KeyEvent.ACTION_DOWN
        if (k == KeyEvent.KEYCODE_VOLUME_UP) up = pressed else down = pressed
        if (up && down && !fired) { fired = true; Assistant.post(Event.Activate) }
        val consume = fired
        if (!up && !down) fired = false
        return consume
    }

    suspend fun clickSend(): Boolean {
        repeat(24) {                       // prova per circa 12 secondi
            delay(500)
            val root = rootInActiveWindow
            if (root != null) {
                val node: AccessibilityNodeInfo? =
                    listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send")
                        .flatMap { root.findAccessibilityNodeInfosByViewId(it) }.firstOrNull()
                        ?: listOf("Invia", "Send").flatMap { root.findAccessibilityNodeInfosByText(it) }
                            .firstOrNull { it.isClickable }
                if (node != null) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    delay(900)
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    return true
                }
            }
        }
        return false
    }
}
