# DESIGN.md — Especificación UI/UX de YTMAlarm

## 1. Filosofía de Diseño

- **Dark-First (OLED-friendly):** La app se usa principalmente antes de dormir y al despertar en la oscuridad. El tema oscuro es el predeterminado para evitar deslumbramiento.
- **Claridad en 2 segundos:** Al abrir la app debes ver inmediatamente cuál es la próxima alarma, qué playlist va a sonar y cuánto durará.
- **Cero fricción medio dormido:** La pantalla de alarma sonando (`AlarmRingingActivity`) prioriza tipografía gigante, alto contraste y un gesto/botón amplio imposible de fallar.

## 2. Sistema Visual (Material 3)

### Paleta de Colores (Dark Theme por defecto)

- **Background:** `#0B0D12` (negro azulado profundo)
- **Surface / Cards:** `#151922`
- **Surface Elevated:** `#1E2433`
- **Primary Accent (Alarma activa / CTA):** `#FF4D5A` (rojo coral inspirado en YouTube Music, cálido y legible)
- **Secondary Accent (Estado conectado / OK):** `#3DDC97` (verde menta suave)
- **Warning / Fallback Offline:** `#FFB020` (ámbar)
- **Text Primary:** `#F3F5F9`
- **Text Secondary:** `#9AA4B2`
- **Outline / Divider:** `#2A3142`

### Tipografía

- Familia base: Sans-serif del sistema (Roboto / Variable Font).
- **Regla crítica para relojes:** Usar siempre cifras tabulares (`fontFeatureSettings = "tnum"`) en horas, contadores regresivos y duración para evitar saltos horizontales.
- Tamaños clave:
  - Hora en pantalla de alarma sonando: `72.sp` (Light/Medium)
  - Hora en tarjeta de alarma: `36.sp` (SemiBold)
  - Títulos de pantalla: `22.sp` (SemiBold)
  - Metadatos (playlist, duración, días): `13.sp`–`14.sp`

## 3. Arquitectura de Navegación y Pantallas

### Pantalla 1: Lista de Alarmas (`AlarmsScreen` — Inicio)

- **Top Bar:**
  - Título: "YTMAlarm"
  - Subtítulo dinámico: *"Próxima alarma en 6 h 42 min"* (o *"Sin alarmas activas"*).
  - Botón de acción: Estado de cuenta YTM (icono con punto verde si está conectada, ámbar si falta vincular o expiró) que abre `YtmAccountScreen`, e icono de Ajustes/Permisos.
- **Banner condicional (solo si falta algo crítico):**
  - Si faltan permisos críticos (Alarmas exactas, Notificaciones, Pantalla completa o Batería sin restricciones): tarjeta compacta ámbar con botón **"Configurar"**.
- **Lista de Tarjetas de Alarma (`LazyColumn`):**
  Cada tarjeta muestra:
  1. **Hora grande** (`06:30` + `AM/PM` según formato del sistema) y **Switch** a la derecha.
  2. **Etiqueta** (si tiene, ej. "Entrenar").
  3. **Fila de chips compactos:**
     - Recurrencia: `L M X J V` (días activos resaltados) o chip `Solo hoy`.
     - Duración: icono reloj de arena + `5 min`.
     - Música: icono nota musical + nombre de playlist (ej. `Mañanas Chill`) o `Tono del sistema`.
  4. Interacciones: tap en tarjeta abre edición; swipe o icono basura (con `Snackbar` de "Deshacer") elimina.
- **FAB:** Botón flotante `+` para crear nueva alarma.

### Pantalla 2: Crear / Editar Alarma (`AlarmEditorScreen`)

Formulario limpio en scroll vertical con botones `Cancelar` y `Guardar` en Top Bar:

1. **Selector de Hora:** Rueda o `TimePicker` Material 3 de fácil ajuste.
2. **Recurrencia:**
   - Selector rápido de modo: **[Solo hoy]** vs **[Repetir días]**.
   - Si elige **Repetir días**: 7 botones circulares táctiles (`L`, `M`, `X`, `J`, `V`, `S`, `D`, mínimo `48.dp` cada uno).
   - Texto de ayuda debajo que confirma la fecha exacta del próximo disparo (ej. *"Sonará hoy a las 10:30 PM"* o *"Sonará mañana a las 6:30 AM"*).
3. **Duración de la alarma (Auto-apagado):**
   - Presets en chips: `1 min`, `3 min`, `5 min`, `10 min`, `15 min`, `Personalizado`.
   - Si elige `Personalizado`: slider + campo numérico de `1` a `120` minutos.
   - Nota explicativa corta: *"Se detendrá sola al cumplirse este tiempo."*
4. **Playlist de YouTube Music:**
   - Tarjeta seleccionable que muestra carátula, nombre de la playlist y número de canciones. Al tocarla abre `PlaylistPickerSheet` (BottomSheet).
   - Toggle **Reproducción aleatoria (Shuffle)** (activado por defecto para no despertar siempre con la misma canción).
   - Opción explícita **"Usar tono predeterminado del teléfono"** por si el usuario quiere una alarma sin streaming.
   - Subtexto informativo: *"Si no hay internet al sonar, usará automáticamente tu tono predeterminado."*
5. **Etiqueta opcional:** Campo de texto corto (ej. "Universidad", "Gym").
6. **Botón "Probar alarma (15 seg)":** Permite verificar en el momento que el audio de la playlist (o el fallback) suena correctamente.

### Pantalla 3: Cuenta de YouTube Music (`YtmAccountScreen`)

- **Estado desconectado:** Explicación clara de que la sesión se guarda solo cifrada en tu celular para leer playlists y reproducir música dentro de la app. Botón **"Iniciar sesión en YouTube Music"** (abre `WebView` hacia `https://music.youtube.com`).
- **Estado conectado:** Muestra nombre/avatar de cuenta (si está disponible), última sincronización, botón **"Sincronizar playlists ahora"** y botón **"Cerrar sesión"**.

### Pantalla 4: Selector de Playlist (`PlaylistPickerSheet`)

- Buscador local rápido por nombre.
- Lista de playlists de la cuenta (incluyendo "Música que me gusta" si está disponible en la librería) con miniatura, título y cantidad de pistas.
- Botón de recarga (pull-to-refresh) para actualizar desde YouTube Music.
- Estado vacío / sin conexión: muestra playlists en caché con aviso *"Mostrando playlists guardadas (sin conexión)"*.

### Pantalla 5: Alarma Sonando (`AlarmRingingActivity`)

Se lanza sobre la pantalla bloqueada (`setShowWhenLocked(true)`, `setTurnScreenOn(true)`):

- Fondo oscuro con degradado sutil teñido por la carátula de la canción (o tono cálido oscuro si está en fallback).
- **Centro superior:** Hora actual gigante (`72.sp`) + Etiqueta de la alarma.
- **Centro:**
  - Carátula de la canción actual (esquinas redondeadas `20.dp`) + Título de la canción + Artista + nombre de la playlist.
  - Si está en fallback: icono de alarma + badge ámbar **"Sin conexión — Tono predeterminado"**.
  - **Barra de progreso / contador de auto-apagado:** *"Se detiene automáticamente en 04:12"*.
- **Zona inferior (ergonomía de pulgar):**
  - Botón/deslizador principal grande (`height = 64.dp`): **"DETENER ALARMA"**.
  - Controles secundarios discretos (solo si reproduce playlist): botón **"Siguiente canción"** (`SkipNext`).

### Pantalla 6: Diagnóstico y Permisos (`SettingsScreen`)

Lista de verificación en vivo (verde = listo, rojo/ámbar = acción requerida) con botón directo a la pantalla correspondiente de Ajustes de Android:

1. Notificaciones (`POST_NOTIFICATIONS`)
2. Alarmas exactas (`SCHEDULE_EXACT_ALARM`)
3. Mostrar sobre pantalla bloqueada (`USE_FULL_SCREEN_INTENT`)
4. Ignorar optimización de batería (crítico para que Android no mate la app de madrugada)
5. Botón **"Probar fallback offline"** (simula alarma sin red para confirmar que suena el tono del sistema).
