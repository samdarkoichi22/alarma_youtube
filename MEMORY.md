# MEMORY.md — Estado Vivo del Proyecto YTMAlarm

> **Instrucción para agentes:** Actualizar este archivo al cierre de cada fase o cuando se tome una decisión arquitectónica relevante. Mantenerlo conciso y factual.

## Estado Actual

- **Fase activa:** Fase 3 implementada (tareas 3.1–3.4; pendiente validación `./gradlew testDebugUnitTest assembleDebug` en GitHub Actions por ausencia de Android SDK local y prueba física en celular). Lista para validar y avanzar a Fase 4.
- **Último build APK exitoso:** Pendiente de ejecución en GitHub Actions (sin Android SDK local).
- **Versión actual:** `0.1.0-alpha` (`versionCode = 1`).

## Versiones Fijadas (Fase 0/3 — `compileSdk = 37`, `targetSdk = 35`, `minSdk = 26`, JVM 21)

- **Gradle:** `9.3.1` (`-bin.zip`, `distributionSha256Sum = b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06`, wrapper JAR SHA-256 `b3a875ddc1f044746e1b1a55f645584505f4a10438c1afea9f15e92a7c42ec13`)
- **AGP:** `9.1.1` (soporte nativo para `compileSdk = 37` / `platforms;android-37.0` y Kotlin integrado)
- **Kotlin:** `2.5.0` (`kotlin-compose`, `kotlin-serialization`; `kotlin-android` omitido por soporte integrado en AGP 9.x; alineado con `innertubex:v0.14.0` compilado con Kotlin 2.5.0)
- **KSP:** `2.3.6`
- **Hilt:** `2.61` + `androidx.hilt:hilt-navigation-compose:1.2.0` (con `kotlin-metadata-jvm` alineado a `2.5.0` en `app/build.gradle.kts`)
- **Room:** `2.7.1`
- **Compose BOM:** `2025.05.00` (compatible con `compileSdk = 35`; `2025.08.00`+ requiere `compileSdk = 36`)
- **AndroidX Core / Activity / Lifecycle / Navigation:** `core-ktx:1.16.0`, `activity-compose:1.10.1`, `lifecycle-*:2.9.0`, `navigation-compose:2.9.0`
- **Media3:** `1.11.0` (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-exoplayer-dash`, `media3-session`)
- **InnerTubeX:** `com.github.MetrolistGroup.innertubex:innertubex:v0.14.0` (JitPack, filtro de contenido incluyendo `com.github.MetrolistGroup.innertubex` y `com.github.MetrolistGroup.quackjs`) + Ktor `3.6.2` (`ktor-client-okhttp`, `ktor-client-content-negotiation`, `ktor-serialization-kotlinx-json`, y `ktor-client-mock` en tests)
- **Red, Imágenes, Persistencia y Seguridad:** `okhttp:4.12.0`, `coil3:3.1.0` (`coil-compose`, `coil-network-okhttp`), `datastore-preferences:1.1.7`, `tink-android:1.17.0`
- **Corrutinas / Serialización / Tests:** `kotlinx-coroutines-*:1.10.2`, `kotlinx-serialization-json:1.8.1`, `junit:4.13.2`
- **Notas del setup:** La máquina local tiene JDK 25 y no tiene Android SDK ni `gradle` instalado; el wrapper se generó directamente desde `gradle-9.3.1-bin.zip` oficial y el build/test se ejecuta en GitHub Actions con Temurin JDK 21 (`ubuntu-latest`). Se fijó `compileSdk = 37` (manteniendo `targetSdk = 35` y `minSdk = 26`) con AGP `9.1.1` + Gradle `9.3.1` y `jvmToolchain(21)` / Java 21 porque `media3:1.11.0` exige `compileSdk >= 36`, e `innertubex:v0.14.0` / `quackjs-android:0.1.4` exigen `compileSdk >= 37` y están compilados con JVM 21 (bytecode versión 65.0). El workflow `.github/workflows/build-apk.yml` instala `platforms;android-37.0` vía `sdkmanager`.

## Decisiones Arquitectónicas Tomadas (ADR)

- **[ADR-001] Stack Nativo sin Android Studio:** Se eligió Kotlin + Jetpack Compose + Gradle CLI + GitHub Actions para garantizar compatibilidad total con `AlarmManager.setAlarmClock()`, `FullScreenIntent`, `ForegroundService` y Media3 sin requerir Android Studio local.
- **[ADR-002] Motor de YouTube Music:** Se encapsulará `InnerTubeX` (`v0.14.0`) detrás de la interfaz `MusicSourceRepository`. La autenticación se realiza mediante `WebView` a `music.youtube.com` capturando cookies de sesión cifradas localmente.
- **[ADR-003] Estrategia de Fallback:** Timeout máximo de **8 segundos** desde que se dispara la alarma hasta que ExoPlayer entra en `STATE_READY`. Cualquier fallo (sin red, 403, cookie vencida, playlist vacía, excepción de extractor) conmuta al tono de alarma predeterminado del sistema (`RingtoneManager.TYPE_ALARM`).
- **[ADR-004] Comportamiento de "Solo hoy":** Cuando `repeatDaysBitmask == 0`, la alarma calcula la próxima vez que ocurra esa hora (hoy si es futura; mañana si ya pasó hoy, mostrándolo explícitamente al usuario) y se desactiva automáticamente (`isEnabled = false`) al terminar o ser detenida.
- **[ADR-005] Auto-apagado por duración:** Cada alarma tiene `durationMinutes` (default `5 min`). El timer corre dentro de `AlarmPlaybackService` con `SystemClock.elapsedRealtime()` para resistir cambios de reloj del sistema.
- **[ADR-006] Integración real con InnerTubeX `v0.14.0`:**
  - `InnerTube(httpClient)` requiere que el `HttpClient(OkHttp)` del host instale `ContentNegotiation` (`json(Json { ignoreUnknownKeys = true })`) y `HttpTimeout` (porque `authenticatedPostClient` hereda la configuración del caller y `InnerTube`/`YtConfigParserImpl`/`YouTubeCipherService` invocan `timeout { ... }`), además de `followRedirects = false` para no filtrar cookies. Se usa `InnerTubeLogger.NONE` por defecto.
  - Las cookies de sesión se aplican vía `innerTube.replaceSession(cookie, visitorData = null, dataSyncId = null, authUser = "0", useLoginForBrowse = true)`; InnerTubeX calcula internamente `SAPISIDHASH` a partir de `SAPISID` / `__Secure-3PAPISID` / `__Secure-1PAPISID`.
  - Las playlists de la biblioteca se consultan con `browsePage("FEmusic_liked_playlists", setLogin = true)` (+ continuaciones `moreItems`/`moreSections`), filtrando `SE` ("Episodios para más tarde") e inyectando `LM` ("Música que me gusta") si la biblioteca no la lista. Como InnerTube no devuelve el conteo numérico en la tarjeta, se parsea del subtítulo localizado (`PlaylistSubtitleParser`) y se actualiza con el conteo real al abrir la playlist (`playlistPage(playlistId, setLogin = true)`).
  - El perfil de cuenta se consulta con `accountMenu(YouTubeClient.WEB_REMIX)` decodificado a `AccountMenuResponse`.
  - La extracción de audio usa `InnerTubeExtractor` + `YtConfigParserImpl` + `YouTubeCipherService` + `RemotePlayerConfigStore(PlayerConfigRepository.disabled())` con `ContentHints(wantVideo = false).withStreamCapabilities(allowHls = true, allowSabr = false, allowBoundedRange = false, allowProgressive = true)` y `AudioQuality.HIGH`, obteniendo URLs directas (Opus/M4A, HLS vía `media3-exoplayer-hls` o progresivo de respaldo) sin requerir DataSource SABR ni rangos acotados.
  - Se añadió `NetworkMonitor` (`core/network/`, verificando `NET_CAPABILITY_INTERNET` + `NET_CAPABILITY_VALIDATED`) para fallar en 0 ms con `MusicSourceError.NoNetwork` sin esperar reintentos de InnerTubeX, y listo para reutilizar en el Watchdog de Fase 4.
- **[ADR-007] Cifrado de sesión YTM:** `EncryptedSessionStore` persiste la sesión como un único blob JSON cifrado con AES-256-GCM vía Tink `1.17.0` (`AndroidKeysetManager` con llave maestra `android-keystore://ytm_session_master_key`, `RegistryConfiguration.get()`, inicialización perezosa en `IoDispatcher`) sobre DataStore Preferences. `YtmSession`, `AccountProfile` y `AudioStream` redactan `toString()`, las excepciones (`SessionStoreException`, `MusicSourceError`) nunca propagan `cause` ni payloads originales, y `YtmLoginWebViewScreen` limpia cookies/caché/WebStorage del WebView al capturar o salir.

## Modelo de Datos Base (Referencia Rápida)

- `AlarmEntity`:
  - `id: Long` (PK, autoincrement)
  - `hour: Int` (0..23)
  - `minute: Int` (0..59)
  - `label: String`
  - `isEnabled: Boolean`
  - `repeatDaysBitmask: Int` (0 = una sola vez / solo hoy; bits 0..6 = Lun..Dom)
  - `durationMinutes: Int` (1..120, default 5)
  - `playlistId: String?` (null = usar tono del sistema directamente)
  - `playlistTitle: String?`
  - `shufflePlaylist: Boolean` (default true)
  - `createdAtEpochMs: Long`
- `CachedPlaylistEntity`:
  - `playlistId: String` (PK)
  - `title: String`
  - `trackCount: Int`
  - `thumbnailUrl: String?`
  - `lastSyncedEpochMs: Long`

## Riesgos Conocidos y Mitigaciones

- **Fabricantes con ahorro de batería agresivo (Xiaomi/MIUI, Samsung, Oppo):** Agregar en la pantalla de ajustes una guía rápida con accesos directos a `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, permiso de alarmas exactas y `USE_FULL_SCREEN_INTENT` (Android 14+).
- **Cambios internos en YouTube/InnerTube:** Mantener el extractor aislado en `data/ytm/` para poder actualizar versión de `InnerTubeX` o sustituir por `NewPipeExtractor` sin tocar el motor de alarmas.
- **Expiración de cookies de YouTube Music:** Detectar errores `401/403` al sincronizar playlists y mostrar banner no intrusivo "Sesión expirada — Re-vincular YouTube Music" en la pantalla principal (mientras tanto, las alarmas seguirán sonando con el tono fallback).

## Historial de Sesiones

- **[Inicialización]:** Creados `AGENTS.md`, `MEMORY.md`, `DESIGN.md` e `IMPLEMENTATION_PLAN.md`. Pendiente ejecutar Fase 0.
- **[Fase 0]:** Configurado proyecto Gradle Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`), Gradle Wrapper `8.13` (`-bin.zip` con checksums verificados), skill `.agents/skills/android-alarm-reliability/SKILL.md`, `AndroidManifest.xml` con los 10 permisos requeridos, `YtmAlarmApplication`, `MainActivity` mínima en Compose, `BootstrapUnitTest` y `.github/workflows/build-apk.yml`. Pendiente primer `git push` para validar el workflow en GitHub Actions.
- **[Fase 1]:** Implementada persistencia Room (`AlarmEntity`, `CachedPlaylistEntity`, `AlarmDao`, `PlaylistDao`, `AppDatabase`, `DatabaseModule`), motor puro `NextTriggerCalculator` + `RepeatDays` con 18 unit tests en `NextTriggerCalculatorTest` (cubre "Solo hoy", misma hora exacta, segundos > 0, medianoche, fin de mes/año, bisiesto, recurrencia múltiple y DST spring-forward/fall-back), `AndroidAlarmScheduler` (`AlarmManager.setAlarmClock()` + `PendingIntent` determinístico por `alarmId` con `FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE`), `DefaultAlarmRepository` + `AlarmModule` y 6 unit tests en `AlarmRepositoryTest`. Pendiente ejecutar `./gradlew testDebugUnitTest assembleDebug` en CI (sin Android SDK local).
- **[Fase 2]:** Implementado motor completo de disparo y fallback offline sin YouTube Music: `AlarmWakeLockHolder` (handoff `PARTIAL_WAKE_LOCK` 10 s desde receiver y `(durationMinutes + 1) min` en servicio), `AlarmReceiver`, `BootReceiver` (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED` con `goAsync()` + guardia Direct Boot), `AndroidFallbackAudioController` (`RingtoneManager.TYPE_ALARM` → `TYPE_NOTIFICATION` → `TYPE_RINGTONE` en bucle sobre `AudioAttributes.USAGE_ALARM`), `AlarmAutoStopRunner` (`SystemClock.elapsedRealtime()` + fade-out de 2 s), `AlarmCompletionHandler` (desactiva "Solo hoy" o reprograma recurrentes en Room/`AlarmManager`), `AlarmPlaybackStateHolder`, `AlarmNotificationHelper` (`IMPORTANCE_HIGH`, `CATEGORY_ALARM`, canal silencioso, `FullScreenIntent` y acción "Detener"), `AlarmPlaybackService` (`ForegroundService` `mediaPlayback`), `YtmAlarmTheme`, `AlarmRingingActivity`/`AlarmRingingScreen` (Pantalla 5 sobre pantalla bloqueada), y pantalla temporal en `MainActivity` + `Phase2TestViewModel` para disparar una alarma real de 1 min en 15 s y verificar permisos críticos. Agregados 5 suites de unit tests (`AlarmAutoStopRunnerTest`, `AlarmCompletionHandlerTest`, `FallbackToneSelectorTest`, `AlarmPlaybackStateHolderTest`, `RingingTimeFormatterTest`). Pendiente validar build/tests en GitHub Actions y prueba física en celular.
- **[Fase 3]:** Implementada integración completa con cuenta de YouTube Music y playlists: `EncryptedSessionStore` + `KeystoreAead`/`LazyAead` + `SecurityModule` (`core/security/`, Tink AES-256-GCM sobre Android Keystore + DataStore), `NetworkMonitor`/`AndroidNetworkMonitor` + `NetworkModule` (`core/network/`), `MusicSourceRepository`, `MusicSourceError` (`SessionExpired`, `NoNetwork`, `EmptyPlaylist`, `ExtractionFailed`), `YtmMusicSourceRepository`, `YtmCookies`, `PlaylistSubtitleParser` y `YtmModule` (`data/ytm/`, InnerTubeX `v0.14.0` + Ktor OkHttp `3.6.2`), `YtmLoginWebViewScreen` (carga `https://music.youtube.com`, detecta `SAPISID`/`__Secure-3PAPISID`, bloquea esquemas no HTTPS como `intent://`, persiste cifrado y limpia WebView), `YtmAccountScreen`/`YtmAccountViewModel` (Pantalla 3), `PlaylistPickerSheet`/`PlaylistPickerViewModel`/`PlaylistFilter` (Pantalla 4 con búsqueda local sin acentos, pull-to-refresh y caché offline) y `AppNavHost` (Navigation Compose type-safe desde `MainActivity`). Agregadas 8 suites de unit tests (`EncryptedSessionStoreTest`, `YtmCookiesTest`, `PlaylistSubtitleParserTest`, `MusicSourceErrorMapperTest`, `YtmMusicSourceRepositoryTest`, `PlaylistFilterTest`, `YtmAccountViewModelTest`, `PlaylistPickerViewModelTest`). Pendiente ejecutar `./gradlew testDebugUnitTest assembleDebug` en GitHub Actions (sin Android SDK local) y prueba física de login/playlists en celular.
