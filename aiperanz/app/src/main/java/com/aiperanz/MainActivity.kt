package com.aiperanz

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Schermata semplificata: un solo enorme pulsante giallo su nero. Basta toccare per parlare. */
class MainActivity : Activity() {
    private var askedSetup = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val big = TextView(this).apply {
            text = "TOCCA QUI\nPER PARLARE"
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.YELLOW)
            contentDescription = "Tocca per parlare con l'assistente"
            setOnClickListener { Assistant.post(Event.Activate) }
        }
        root.addView(big, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { setMargins(24, 24, 24, 12) })
        val setup = Button(this).apply {
            text = "Impostazioni (per i familiari)"
            setOnClickListener { startActivity(Intent(this@MainActivity, SetupActivity::class.java)) }
        }
        root.addView(setup, LinearLayout.LayoutParams(MATCH_PARENT, 160).apply { setMargins(24, 0, 24, 24) })
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        if (Status.permsOk(this)) AssistantService.start(this)
        else if (!askedSetup) { askedSetup = true; startActivity(Intent(this, SetupActivity::class.java)) }
        if (intent.getBooleanExtra("boot", false))
            Handler(Looper.getMainLooper()).postDelayed({ finish() }, 800)   // avvio automatico: si richiude da sola
    }
}
