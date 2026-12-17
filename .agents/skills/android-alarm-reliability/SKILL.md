---
name: android-alarm-reliability
description: "Reglas críticas e innegociables de confiabilidad para alarmas en Android (YTMAlarm): setAlarmClock, WakeLock, ForegroundService mediaPlayback, FullScreenIntent, AudioAttributes.USAGE_ALARM, watchdog de 8 segundos con fallback garantizado, auto-detención por duración y seguridad de credenciales."
---

# Android Alarm Reliability (YTMAlarm)

Aplica esta skill siempre que trabajes en `service/`, `ui/ringing/`, `data/alarm/`, `core/network/`, `core/security/` o en `AndroidManifest.xml`.

## 1. Programación Exacta de Alarmas (`AlarmManager`)

- **Usar SIEMPRE `AlarmManager.setAlarmClock(AlarmClockInfo(triggerAtMillis, showIntent), operationIntent)`**.
  - Nunca usar `set()`, `setInexactRepeating()`, `WorkManager` ni `JobScheduler` para disparar alarmas.
- **`PendingIntent` determinístico por `alarmId`:**
  - `requestCode = alarmId.toInt()` (o derivado determinístico estable).
  - Flags obligatorios: `PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE`.
- **Verificación de permiso en Android 12+ (API 31+):**
  - Comprobar `alarmManager.canScheduleExactAlarms()` antes de programar y exponer estado en diagnóstico (`SettingsScreen`) con acceso directo a `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`.
- **Reprogramación en eventos del sistema (`BootReceiver`):**
  - Escuchar `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `TIME_SET` (`TIME_CHANGED`), `TIMEZONE_CHANGED` y `MY_PACKAGE_REPLACED`.
  - Al recibir cualquiera de estos broadcasts, consultar todas las alarmas activas (`isEnabled == true`) en Room usando `goAsync()` + coroutine y reprogramarlas en `AlarmManager`.

## 2. WakeLock y Transición al ForegroundService

- **En `AlarmReceiver.onReceive()`:**
  - Adquirir inmediatamente un `PowerManager.PARTIAL_WAKE_LOCK` con timeout de seguridad de **10 segundos** (`wakeLock.acquire(10_000L)`).
  - Iniciar `AlarmPlaybackService` mediante `ContextCompat.startForegroundService(context, serviceIntent)`.
  - Nunca hacer trabajo largo ni de red dentro del `BroadcastReceiver`.
- **En `AlarmPlaybackService`:**
  - Llamar a `startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` de inmediato en `onStartCommand()` (antes de cualquier operación asíncrona).
  - Adquirir un `PARTIAL_WAKE_LOCK` propio del servicio con timeout máximo igual a `(durationMinutes + 1) * 60_000L` ms, y liberarlo siempre en `onDestroy()` o al detener la alarma (usando `if (wakeLock.isHeld) wakeLock.release()`).

## 3. Notificación de Alarma y `FullScreenIntent`

- **Canal de notificación:**
  - `NotificationManager.IMPORTANCE_HIGH`
  - `setCategory(NotificationCompat.CATEGORY_ALARM)`
  - `setVisibility(NotificationCompat.VISIBILITY_PUBLIC)`
  - `setOngoing(true)` y `setAutoCancel(false)`
  - Sin sonido propio en el canal (`setSound(null, null)`), porque el audio lo controla `AlarmPlaybackService` con `USAGE_ALARM`.
- **`FullScreenIntent`:**
  - Apuntar a `AlarmRingingActivity` con `setFullScreenIntent(fullScreenPendingIntent, true)`.
  - Incluir acción rápida **"Detener"** directamente en la notificación.
  - En Android 14+ (API 34+), verificar `NotificationManager.canUseFullScreenIntent()` en diagnóstico y guiar a `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT` si falta.
- **`AlarmRingingActivity`:**
  - Configurar `setShowWhenLocked(true)` y `setTurnScreenOn(true)` (API 27+, `minSdk = 26` con fallback de flags `FLAG_SHOW_WHEN_LOCKED` / `FLAG_TURN_SCREEN_ON` en API 26) + `FLAG_KEEP_SCREEN_ON`.

## 4. Audio de Alarma y Cero Dependencia Externa

- **Cero `Intent` externos:** Prohibido abrir la app de YouTube Music, Spotify o navegador para reproducir la alarma. Toda reproducción ocurre dentro de `AlarmPlaybackService`.
- **Atributos de audio obligatorios:**
  - `AudioAttributes.USAGE_ALARM` y `AudioAttributes.CONTENT_TYPE_MUSIC` (tanto en ExoPlayer como en `FallbackAudioController`).
  - En ExoPlayer: `setAudioAttributes(alarmAudioAttributes, /* handleAudioFocus = */ false)` (o manejo explícito sin ceder ante notificaciones) y `setHandleAudioBecomingNoisy(false)` para que la alarma NO se pause si se desconectan audífonos.
  - La alarma debe sonar incluso si el volumen multimedia está en 0 o el teléfono está en modo Silencio / No Molestar.

## 5. Watchdog de 8 Segundos y Fallback Offline Garantizado

Toda alarma con `playlistId != null` pasa por esta máquina de estados estricta:

1. **Pre-check de red (0 s):**
   - Verificar `ConnectivityManager` con `NetworkCapabilities.NET_CAPABILITY_VALIDATED`.
   - Si es `false` -> disparar `FallbackAudioController` inmediatamente sin esperar timeout.
2. **Timeout estricto de 8 segundos:**
   - Si hay internet validado, iniciar `withTimeout(8_000L)` para: obtener pistas de la playlist (barajar si `shufflePlaylist == true`), resolver la URL de stream de audio, preparar ExoPlayer y alcanzar `Player.STATE_READY`.
3. **Conmutación inmediata ante cualquier fallo:**
   - Si vence el timeout de 8 s, si `session` falta o expiró (`401`/`403`), si la playlist está vacía, si falla el extractor o si ExoPlayer reporta `onPlayerError` antes de `STATE_READY` -> cancelar el streaming y arrancar `FallbackAudioController` de inmediato.
4. **Resiliencia en mitad de la reproducción:**
   - Si falla la resolución de la siguiente pista durante la alarma, intentar la siguiente pista o conmutar a `FallbackAudioController` — nunca quedarse en silencio.
5. **Cadena de tonos del sistema en `FallbackAudioController`:**
   - Intentar en orden: `RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)` -> `TYPE_NOTIFICATION` -> `TYPE_RINGTONE`.
   - Reproducir en bucle con `USAGE_ALARM`. El fallback NUNCA debe lanzar excepción ni crashear.

## 6. Auto-detención por Duración (`durationMinutes`)

- `durationMinutes` es entero positivo en `[1, 120]`, por defecto `5`.
- Medir el tiempo transcurrido usando **`SystemClock.elapsedRealtime()`** (inmune a cambios de reloj del sistema).
- Al cumplirse `durationMinutes`:
  1. Ejecutar fade-out suave de **2 segundos**.
  2. Detener ExoPlayer / `FallbackAudioController`.
  3. Liberar `WakeLock` y detener `AlarmPlaybackService` (`stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`).
  4. Cerrar `AlarmRingingActivity`.
  5. Actualizar estado en Room: si `repeatDaysBitmask == 0` ("Solo hoy"), poner `isEnabled = false`; si es recurrente, programar la siguiente ocurrencia con `AlarmScheduler`.
- El usuario siempre puede detener la alarma manualmente antes de que expire el tiempo, ejecutando los pasos 2–5 de inmediato.

## 7. Seguridad y Privacidad de Credenciales

- Cookies de YouTube Music (`SAPISID`, `SID`, `__Secure-3PAPISID`, etc.) se almacenan **exclusivamente cifradas** en el dispositivo (Android Keystore + Tink / DataStore cifrado).
- **PROHIBIDO** imprimir cookies, headers `Authorization`/`Cookie`, tokens o URLs firmadas de audio en `Logcat` o archivos de debug.
