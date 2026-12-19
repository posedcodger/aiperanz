package com.aiperanz

import android.content.Context

object Prefs {
    const val API_KEY = "api_key"
    const val MODEL = "model"
    const val NAME = "name"
    const val EMERGENCY = "emergency"
    const val EMERGENCY_NAME = "emergency_name"
    const val COUNTRY = "country"
    const val RATE = "rate"
    const val CONFIRM = "confirm"
    const val PROVIDER = "provider"
    const val WAKE = "wake"
    const val HELP_WORD = "help_word"

    private fun sp(c: Context) = c.getSharedPreferences("aiperanz", Context.MODE_PRIVATE)
    fun get(c: Context, k: String, d: String = ""): String = sp(c).getString(k, d) ?: d
    fun set(c: Context, k: String, v: String) = sp(c).edit().putString(k, v).apply()
    fun flag(c: Context, k: String, d: Boolean = true) = sp(c).getBoolean(k, d)
    fun setFlag(c: Context, k: String, v: Boolean) = sp(c).edit().putBoolean(k, v).apply()
}
