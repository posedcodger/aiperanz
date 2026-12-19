@echo off
REM Da eseguire UNA VOLTA dal computer Windows col telefono collegato via USB e Debug USB attivo.
set P=com.aiperanz
for %%p in (RECORD_AUDIO READ_CONTACTS CALL_PHONE ANSWER_PHONE_CALLS READ_PHONE_STATE READ_CALL_LOG POST_NOTIFICATIONS) do adb shell pm grant %P% android.permission.%%p
adb shell pm grant %P% android.permission.WRITE_SECURE_SETTINGS
adb shell appops set %P% SYSTEM_ALERT_WINDOW allow
adb shell appops set %P% ACCESS_RESTRICTED_SETTINGS allow
adb shell dumpsys deviceidle whitelist +%P%
adb shell appops set %P% RUN_IN_BACKGROUND allow
adb shell appops set %P% RUN_ANY_IN_BACKGROUND allow
adb shell am start -n %P%/.MainActivity
echo Fatto.
pause
