# IMPLEMENTATION_PLAN.md — Plan de Ejecución por Fases (YTMAlarm)

> **Regla de avance:** Completar y validar cada fase antes de pasar a la siguiente. Al cerrar cada fase, actualizar `MEMORY.md` y comprobar que el workflow de GitHub Actions compila el APK en verde.

---

## Fase 0: Estructura del Proyecto, Gradle y CI/CD para APK (Sin Android Studio)

**Objetivo:** Tener un proyecto Android Kotlin + Compose mínimo que compile un `.apk` instalable automáticamente en GitHub Actions.

- [x] **0.1** Inicializar estructura estándar Android Gradle (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle/wrapper/*`).
  - Configurar `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`, `jvmToolchain(17)`.
  - Agregar repositorios: `google()`, `mavenCentral()` y `maven("https://jitpack.io")`.
  - Declarar dependencias en `libs.versions.toml`: Compose BOM, Material 3, Navigation Compose, Hilt + KSP, Room + KSP, Media3 ExoPlayer `1.11.0`, InnerTubeX `v0.14.0`, OkHttp, Coil (carátulas), DataStore, Security Crypto / Tink, JUnit5/JUnit4 + Coroutines Test.
- [x] **0.2** Crear skill local `.agents/skills/android-alarm-reliability/SKILL.md` con las reglas de `setAlarmClock`, `FullScreenIntent`, `WakeLock`, `USAGE_ALARM` y el watchdog de 8 segundos.
- [x] **0.3** Crear `AndroidManifest.xml` con permisos requeridos (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `USE_FULL_SCREEN_INTENT`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
- [x] **0.4** Crear `MainActivity` mínima en Compose ("YTMAlarm Bootstrapped") + `YtmAlarmApplication` (`@HiltAndroidApp`).
- [x] **0.5** Crear `.github/workflows/build-apk.yml`:
  - Trigger en `push` a `main` y `workflow_dispatch`.
  - Setup JDK 17 + Gradle cache.
  - Ejecutar `./gradlew testDebugUnitTest assembleDebug`.
  - Subir `app/build/outputs/apk/debug/app-debug.apk` como Artifact descargable.
- **Criterio de salida:** El workflow en GitHub Actions pasa en verde y genera un `app-debug.apk` que instala y abre correctamente en el celular.

---

## Fase 1: Persistencia (Room) y Motor de Cálculo de Alarmas

**Objetivo:** Toda la lógica de datos y cálculo exacto del próximo disparo funcionando y probada con unit tests.

- [x] **1.1** Implementar entidades Room (`AlarmEntity`, `CachedPlaylistEntity`), DAOs (`AlarmDao`, `PlaylistDao`) y `AppDatabase`.
- [x] **1.2** Implementar `NextTriggerCalculator` (lógica pura en Kotlin sin dependencias de Android):
  - Caso `repeatDaysBitmask == 0` ("Solo hoy"): si `hora:minuto` es mayor que `now`, dispara hoy; si ya pasó, dispara mañana.
  - Caso días seleccionados (bitmask Lun–Dom): calcula el `ZonedDateTime` exacto más cercano (incluyendo si hoy está marcado y la hora aún no pasa, o la próxima semana si ya pasó hoy).
  - Manejar correctamente cambios de mes, año y horario de verano (`ZoneId.systemDefault()`).
- [x] **1.3** Escribir batería completa de tests unitarios para `NextTriggerCalculator` (mínimo 12 casos borde) y ejecutar `./gradlew testDebugUnitTest`.
- [x] **1.4** Implementar `AlarmRepository` y `AlarmScheduler` usando `AlarmManager.setAlarmClock()` con `PendingIntent` determinístico por `alarmId` (`FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE`).
- **Criterio de salida:** Todos los unit tests en verde; crear, editar, desactivar y borrar alarmas programa/cancela correctamente en `AlarmManager`.

---

## Fase 2: Motor de Disparo, Duración Automática y Fallback Offline

**Objetivo:** Una alarma 100% confiable que suena con el tono predeterminado del teléfono sobre pantalla bloqueada y se detiene sola al terminar su duración. (Aún sin YouTube Music, para aislar y perfeccionar la confiabilidad).

- [x] **2.1** Implementar `AlarmReceiver` (`BroadcastReceiver`):
  - Adquiere `PARTIAL_WAKE_LOCK` temporal (10 s) y arranca `AlarmPlaybackService` vía `startForegroundService()`.
- [x] **2.2** Implementar `BootReceiver` para reprogramar todas las alarmas activas (`isEnabled == true`) tras reinicio o cambio de hora/zona horaria.
- [x] **2.3** Implementar `FallbackAudioController`:
  - Obtiene `RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)` (con respaldo a `TYPE_NOTIFICATION` / `TYPE_RINGTONE`).
  - Reproduce en bucle usando `MediaPlayer` o `ExoPlayer` configurado con `AudioAttributes.USAGE_ALARM`.
- [x] **2.4** Implementar `AlarmPlaybackService` (`ForegroundService` tipo `mediaPlayback`):
  - Construye notificación de alta prioridad (`IMPORTANCE_HIGH`, `CATEGORY_ALARM`) con `setFullScreenIntent()` apuntando a `AlarmRingingActivity` y acción rápida "Detener".
  - Implementa temporizador de auto-apagado basado en `durationMinutes` (`elapsedRealtime`) con fade-out de 2 s y cierre limpio.
  - Al finalizar (manual o automáticamente): desactiva la alarma si `repeatDaysBitmask == 0`, o la reprograma para la próxima ocurrencia si es recurrente.
- [x] **2.5** Implementar `AlarmRingingActivity` (Compose) con `setShowWhenLocked(true)`, `setTurnScreenOn(true)`, hora gigante, contador regresivo de auto-apagado y botón "DETENER ALARMA".
- **Criterio de salida:** Prueba real en el celular con pantalla apagada/bloqueada y en modo silencio: la alarma suena a la hora exacta, enciende la pantalla y se detiene sola al cumplirse `durationMinutes` (ej. 1 minuto) o al pulsar Detener.

---

## Fase 3: Integración con Cuenta de YouTube Music y Playlists

**Objetivo:** Conectar la cuenta de YouTube Music del usuario, listar sus playlists y resolver streams de audio directamente dentro de la app.

- [x] **3.1** Implementar `EncryptedSessionStore`: guarda y recupera cookies de YouTube Music cifradas con Android Keystore (nunca en texto plano ni en logs).
- [x] **3.2** Implementar `YtmLoginWebViewScreen`:
  - Carga `https://music.youtube.com` con `CookieManager`.
  - Detecta inicio de sesión exitoso (presencia de `SAPISID` / `__Secure-3PAPISID`), guarda cookies cifradas, limpia sesión del WebView si procede y notifica éxito.
- [x] **3.3** Implementar `YtmMusicSourceRepository` usando `InnerTubeX`:
  - `syncUserPlaylists()`: obtiene playlists de la librería del usuario y las guarda en `CachedPlaylistEntity` (Room).
  - `getPlaylistTracks(playlistId)`: obtiene lista de `videoId`, título, artista y carátula.
  - `resolveAudioStream(videoId)`: extrae la URL directa del stream de audio de mejor calidad compatible con ExoPlayer (M4A/Opus).
  - Sanitizar excepciones (401/403 -> `SessionExpired`, sin red -> `NoNetwork`, fallo de extracción -> `ExtractionFailed`).
- [x] **3.4** Construir `YtmAccountScreen` y `PlaylistPickerSheet` según `DESIGN.md`.
- **Criterio de salida:** Puedes iniciar sesión con tu cuenta de YouTube Music dentro de la app, ver tus playlists personales y obtener las pistas de una playlist seleccionada.

---

## Fase 4: Reproducción In-App de Playlists + Watchdog de 8 Segundos

**Objetivo:** Conectar el motor de YouTube Music con `AlarmPlaybackService` y ExoPlayer, garantizando el fallback automático cuando no hay internet o algo falla.

- [x] **4.1** Integrar `ExoPlayer` (Media3) dentro de `AlarmPlaybackService` con `AudioAttributes.USAGE_ALARM` y `handleAudioBecomingNoisy = false` (una alarma no debe pausarse si se desconectan audífonos).
- [x] **4.2** Implementar `AlarmAudioOrchestrator` con **Watchdog de 8 segundos**:
  1. Verifica `NetworkMonitor.hasValidatedInternet()`. Si es `false` -> dispara `FallbackAudioController` inmediatamente (0 s de espera).
  2. Si hay internet y la alarma tiene `playlistId`: inicia timeout estricto de 8 s para obtener pistas (barajar si `shufflePlaylist == true`), resolver el primer stream y llevar ExoPlayer a `STATE_READY`.
  3. Si ocurre cualquier error o vence el timeout de 8 s -> cancela streaming y dispara `FallbackAudioController` de inmediato.
  4. Mientras reproduce una playlist, encadena automáticamente la siguiente canción al terminar cada pista hasta cumplir `durationMinutes` (si falla el stream de la siguiente pista en mitad de la alarma, intenta la siguiente o cae a fallback sin quedarse en silencio).
- [x] **4.3** Exponer `StateFlow<RingingUiState>` desde el servicio hacia `AlarmRingingActivity` (canción actual, artista, carátula, tiempo restante, indicador de modo fallback, botón "Siguiente canción").
- [x] **4.4** Escribir tests unitarios del `AlarmAudioOrchestrator` simulando: red OK, sin red, timeout mayor a 8 s, cookie expirada y playlist vacía.
- **Criterio de salida:** La alarma reproduce tu playlist de YouTube Music dentro de la propia app; al activar modo avión y disparar la alarma, suena al instante el tono predeterminado del teléfono.

---

## Fase 5: UI Completa, Permisos y Empaquetado Release APK

**Objetivo:** Pulir todas las pantallas de `DESIGN.md`, validar permisos en Android 12–15 y generar el APK firmado listo para uso diario.

- [ ] **5.1** Completar `AlarmsScreen`, `AlarmEditorScreen` (incluyendo "Probar alarma 15 seg") y `SettingsScreen` (diagnóstico interactivo de permisos y optimización de batería).
- [ ] **5.2** Revisar toda la UI en Compose aplicando las skills `compose-state-and-effects`, `compose-component-design` y `modern-jetpack-compose` (estados estables, accesibilidad, modo oscuro).
- [ ] **5.3** Configurar firma de `release` APK en `app/build.gradle.kts` usando variables de entorno / GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) con R8/ProGuard conservando reglas de Room, Hilt, Media3 e InnerTubeX.
- [ ] **5.4** Agregar job `build-release` en `.github/workflows/build-apk.yml` (o crear workflow de Release por tag `v*.*.*`).
- [ ] **5.5** Checklist de validación física en tu celular:
  - [ ] Alarma con Wi-Fi: suena playlist de YouTube Music con pantalla bloqueada.
  - [ ] Alarma en Modo Avión: suena tono predeterminado del teléfono en menos de 2 s.
  - [ ] Auto-apagado: alarma configurada a 1 min se detiene sola sin tocar el teléfono.
  - [ ] Interrupción manual: botón Detener silencia al instante y libera recursos.
  - [ ] "Solo hoy": se desactiva tras sonar; recurrente: queda programada para el próximo día seleccionado.
  - [ ] Reinicio del celular: la alarma sigue sonando después de reiniciar.
- **Criterio de salida:** `.apk` firmado descargado desde GitHub Actions, instalado en el celular y superando las 6 pruebas físicas.
