#!/usr/bin/env bash
# Da eseguire UNA VOLTA dal computer, col telefono della persona collegato via USB
# con "Debug USB" attivo (Impostazioni > Opzioni sviluppatore). Non serve il root.
# Concede all'app tutti i permessi speciali che altrimenti richiedono 10 passaggi a mano.
P=com.aiperanz
set -e
adb get-state >/dev/null || { echo "Telefono non trovato: controlla cavo e Debug USB"; exit 1; }

for perm in RECORD_AUDIO READ_CONTACTS CALL_PHONE ANSWER_PHONE_CALLS READ_PHONE_STATE READ_CALL_LOG POST_NOTIFICATIONS; do
  adb shell pm grant $P android.permission.$perm 2>/dev/null || echo "  (salto $perm: non necessario su questa versione)"
done
# permesso che permette all'app di riattivare da sola accessibilità e notifiche
adb shell pm grant $P android.permission.WRITE_SECURE_SETTINGS
# "sopra le altre app" (serve per aprire WhatsApp e per partire all'accensione)
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
# Android 13+: sblocca le "impostazioni limitate" per le app installate a mano
adb shell appops set $P ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null || true
# mai addormentare l'app
adb shell dumpsys deviceidle whitelist +$P
adb shell appops set $P RUN_IN_BACKGROUND allow 2>/dev/null || true
adb shell appops set $P RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true
# avvia l'app: attiverà da sola accessibilità e notifiche
adb shell am start -n $P/.MainActivity
echo "Fatto. Ora nell'app: scarica il riconoscimento vocale e inserisci la chiave gratuita."
