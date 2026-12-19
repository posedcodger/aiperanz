package com.aiperanz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

class PhoneStateReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        Assistant.init(c.applicationContext)
        Assistant.onPhoneState(
            i.getStringExtra(TelephonyManager.EXTRA_STATE),
            i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        )
    }
}
