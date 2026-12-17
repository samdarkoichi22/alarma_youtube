# AGENTS.md — YTMAlarm (Android Alarm App con YouTube Music)

## 1. Propósito del Proyecto

Aplicación nativa de alarma para Android (`minSdk = 26`, `targetSdk = 35`) escrita en **Kotlin + Jetpack Compose** que reproduce playlists de la cuenta de **YouTube Music** directamente **dentro de la propia app** (sin lanzar la app externa de YouTube Music).
El proyecto se desarrolla completamente en **Antigravity IDE** sin depender de Android Studio; la compilación del `.apk` se realiza vía **Gradle Wrapper** (CI en GitHub Actions o CLI local con Android Command-Line Tools).

## 2. Reglas Críticas del Dominio (Innegociables)

1. **Cero dependencia de apps externas:** Nunca usar `Intent` hacia YouTube Music ni Spotify para reproducir audio. Toda la reproducción ocurre dentro de `AlarmPlaybackService` mediante `androidx.media3:media3-exoplayer`.
2. **Confiabilidad absoluta de alarma:**
   - Programar SIEMPRE con `AlarmManager.setAlarmClock()`.
   - Reproducir siempre con `AudioAttributes.USAGE_ALARM` y `CONTENT_TYPE_MUSIC` (debe sonar aunque el volumen multimedia esté en 0 o el teléfono en modo silencio/No Molestar).
   - Adquirir `PowerManager.PARTIAL_WAKE_LOCK` con timeout de seguridad al dispararse el `BroadcastReceiver` hasta que el `ForegroundService` tome control.
   - Reprogramar todas las alarmas activas en `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` y `MY_PACKAGE_REPLACED`.
3. **Fallback offline/error garantizado (Watchdog de 8 segundos):**
   - Antes de intentar streaming, verificar conectividad real (`NetworkCapabilities.NET_CAPABILITY_VALIDATED`).
   - Si no hay internet, si falta sesión de YouTube Music, si falla la extracción del stream o si ExoPlayer no entra en `STATE_READY` en **8 segundos**, conmutar inmediatamente al tono predeterminado del dispositivo (`RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)` en bucle).
   - El fallback NUNCA debe crashear; si `TYPE_ALARM` es nulo, caer a `TYPE_NOTIFICATION` o `TYPE_RINGTONE`.
4. **Auto-detención por duración configurable:**
   - Cada alarma tiene `durationMinutes` (entero positivo, por defecto `5`, editable de `1` a `120`).
   - Al cumplirse `durationMinutes`, el servicio ejecuta un fade-out de 2 segundos, detiene la reproducción, libera el `WakeLock`, cierra la pantalla de alarma y actualiza el estado (desactiva si es "solo hoy", o reprograma siguiente día si es recurrente).
   - El usuario siempre puede detenerla manualmente antes de que expire el tiempo.
5. **Privacidad y seguridad de credenciales:**
   - Las cookies de sesión de YouTube Music (`SAPISID`, `SID`, etc.) se almacenan exclusivamente cifradas en el dispositivo (Android Keystore + `EncryptedSharedPreferences` o Tink + DataStore).
   - **PROHIBIDO** imprimir cookies, headers de autenticación, tokens o URLs firmadas de audio en `Logcat` o archivos de debug.

## 3. Stack Técnico Fijado

- **Lenguaje:** Kotlin 2.x (JVM target 17)
- **UI:** Jetpack Compose + Material 3 + Navigation Compose (type-safe)
- **Inyección de dependencias:** Hilt (KSP, no KAPT) o Koin (preferencia: **Hilt con KSP**)
- **Persistencia:** Room (alarmas y caché de playlists) + DataStore cifrado (sesión YTM y ajustes)
- **Audio:** AndroidX Media3 ExoPlayer (`1.11.0`)
- **Cliente YouTube Music:** `com.github.MetrolistGroup.innertubex:innertubex:v0.14.0` (JitPack) + OkHttp/Ktor. Encapsulado tras una interfaz `MusicSourceRepository` para facilitar actualizaciones si YouTube cambia su API interna.
- **Build & CI:** Gradle Kotlin DSL (`*.gradle.kts`) con `gradle/libs.versions.toml` + GitHub Actions para compilar `.apk`.

## 4. Estructura de Paquetes (`com.ytmalarm.app`)

- `core/database/` — Entidades Room, DAOs y migraciones.
- `core/security/` — Almacenamiento cifrado de cookies de sesión.
- `core/network/` — Monitor de conectividad y cliente HTTP.
- `data/ytm/` — Integración con InnerTubeX, WebView login extractor, caché de playlists y resolutor de streams.
- `data/alarm/` — Repositorio de alarmas y calculador de próxima ocurrencia (`NextTriggerCalculator`).
- `service/` — `AlarmReceiver`, `BootReceiver`, `AlarmScheduler`, `AlarmPlaybackService`, `FallbackAudioController`.
- `ui/alarms/` — Lista de alarmas y creación/edición.
- `ui/ytm/` — Vinculación de cuenta YouTube Music y selector de playlists.
- `ui/ringing/` — `AlarmRingingActivity` (sobre pantalla bloqueada).
- `ui/theme/` — Tema Material 3 definido en `DESIGN.md`.

## 5. Uso Obligatorio de Skills

Antes de modificar archivos de cada área, consulta y aplica la skill correspondiente:

- **Gradle, `libs.versions.toml`, plugins o CI:** usar `gradle-best-practices` / `gradle-wrapper-upgrade` (`gradle/gradle-skills`) y `gradle-run` (`chrisbanes/skills`).
- **Pantallas Compose, ViewModels y estado:** usar `compose-state-and-effects`, `compose-component-design` (`chrisbanes/skills`) y `modern-jetpack-compose` (`anhvt52/jetpack-compose-skills`).
- **Corrutinas, `Flow`, timers y streaming:** usar `kotlin-concurrency-and-flow` (`chrisbanes/skills`).
- **Servicios de alarma, WakeLocks, permisos y fallback:** usar la skill local `.agents/skills/android-alarm-reliability/SKILL.md` (si existe en el repositorio).

## 6. Flujo de Trabajo para Agentes

1. **Leer antes de escribir:** Al iniciar cualquier sesión, leer `MEMORY.md` y la fase activa en `IMPLEMENTATION_PLAN.md`.
2. **Cambios pequeños y verificables:** Implementar una sub-tarea a la vez. No mezclar refactorizaciones grandes con nuevas funcionalidades.
3. **Pruebas obligatorias para lógica crítica:**
   - Todo cambio en `NextTriggerCalculator` (días de semana, "solo hoy", cambio de medianoche, horario de verano) DEBE tener tests unitarios JUnit.
   - Todo cambio en la máquina de estados del Watchdog / Fallback DEBE tener tests unitarios con `TestDispatcher`.
4. **No asumir Android Studio:** Si el entorno local no tiene Android SDK instalado, validar sintaxis/tests disponibles y asegurar que `.github/workflows/build-apk.yml` compile limpio.
5. **Actualizar `MEMORY.md`:** Al terminar cada hito o resolver un bloqueo técnico, registrar el estado real, decisiones y pendientes en `MEMORY.md`.
