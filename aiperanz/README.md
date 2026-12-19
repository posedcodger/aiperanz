# Aiperanz — AI per anziani

Assistente vocale per Android per chi non vede bene. Sempre in ascolto (offline), legge e risponde ai messaggi
WhatsApp/SMS, risponde alle chiamate, chiama i contatti, risponde a qualsiasi domanda con una IA GRATUITA
e chiama un familiare se la persona dice "aiuto".

## Installazione (circa 15 minuti, una volta sola)
1. Apri la cartella in **Android Studio** e premi Run con il telefono collegato (Debug USB attivo).
2. Dal computer, col telefono ancora collegato, esegui **setup_adb.sh** (Mac/Linux) o **setup_adb.bat** (Windows).
   Serve `adb` (incluso in Android Studio, cartella platform-tools). Concede da solo permessi, accessibilità, notifiche,
   "sopra le altre app" e batteria. Senza questo passo devi fare i 5 passaggi manuali della pagina Configurazione.
   Xiaomi/Redmi: attiva anche "Debug USB (impostazioni di sicurezza)".
3. Nell'app (pagina Configurazione): premi **Scarica il riconoscimento vocale** (50 MB, Wi-Fi), scegli **Groq**,
   incolla la chiave gratuita (console.groq.com → API Keys, nessuna carta), inserisci numero di emergenza, **Avvia**.

## Uso
Dire **"assistente"** (la parola si può cambiare) da qualunque punto della stanza, anche a schermo spento.
Dire **"aiuto"**: annuncia che chiama il familiare e dà 5 secondi per dire "stop"; altrimenti chiama.
Il resto come prima: messaggi in arrivo letti e risposti a voce, chiamate in arrivo con vivavoce, "chiama Marco",
"scrivi a Anna che arrivo tardi", "che ore sono", domande libere.

## Limiti onesti
- Il microfono sempre acceso consuma batteria (stima: qualche punto percentuale l'ora): tenere il telefono in carica di notte.
- Se la TV dice "assistente" o "aiuto" può partire per errore. Si può disattivare "aiuto" nella configurazione.
- Inviare un NUOVO messaggio WhatsApp ("scrivi a Anna...") richiede il telefono sbloccato. Rispondere a un messaggio arrivato,
  invece, funziona anche con il telefono bloccato.
- La parola d'attivazione deve esistere nel vocabolario italiano del modello: se non scatta mai, provane un'altra.
- Non ho potuto compilare e provare l'app su un telefono: aspettati qualche ritocco al primo avvio.

## Scaricare l'APK direttamente da GitHub
Ad ogni modifica caricata sul repository, GitHub compila l'app da solo (scheda **Actions**, circa 5-8 minuti)
e pubblica `Aiperanz.apk` tra le **Releases**. Link fisso all'ultima versione:
`https://github.com/TUO-UTENTE/NOME-REPO/releases/latest/download/Aiperanz.apk`
(l'APK è firmato sempre con la stessa chiave, quindi le versioni nuove si installano sopra le vecchie.)
Nota: la chiave di firma (`app/aiperanz.jks`) è nel repository. Va bene per un'app personale installata a mano;
non pubblicare l'app su un negozio con questa chiave.
