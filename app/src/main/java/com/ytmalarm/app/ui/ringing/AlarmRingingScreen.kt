package com.ytmalarm.app.ui.ringing

import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ytmalarm.app.R
import com.ytmalarm.app.service.FallbackReason
import com.ytmalarm.app.service.RingingPlaybackMode
import com.ytmalarm.app.service.RingingUiState
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

@Composable
fun AlarmRingingScreen(
    state: RingingUiState.Active,
    onStopAlarm: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var formattedClock by remember(is24Hour) {
        mutableStateOf(RingingTimeFormatter.formatCurrentClock(LocalTime.now(), is24Hour))
    }

    LaunchedEffect(is24Hour) {
        while (true) {
            formattedClock = RingingTimeFormatter.formatCurrentClock(LocalTime.now(), is24Hour)
            delay(1_000L)
        }
    }

    AlarmRingingContent(
        state = state,
        clock = formattedClock,
        onStopAlarm = onStopAlarm,
        onSkipNext = onSkipNext,
        modifier = modifier,
    )
}

@Composable
fun AlarmRingingContent(
    state: RingingUiState.Active,
    clock: FormattedClock,
    onStopAlarm: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFallback = state.playbackMode is RingingPlaybackMode.Fallback
    val artworkUrl = state.trackArtworkUrl

    val fallbackBackgroundBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                YtmAlarmColors.WarningAmber.copy(alpha = 0.14f),
                YtmAlarmColors.Background,
                YtmAlarmColors.PrimaryAccent.copy(alpha = 0.10f),
            ),
        )
    }

    val musicBackgroundBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                YtmAlarmColors.PrimaryAccent.copy(alpha = 0.16f),
                YtmAlarmColors.Background.copy(alpha = 0.90f),
                YtmAlarmColors.Background,
            ),
        )
    }

    val artworkScrimBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                YtmAlarmColors.Background.copy(alpha = 0.62f),
                YtmAlarmColors.Background.copy(alpha = 0.86f),
                YtmAlarmColors.Background,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(YtmAlarmColors.Background),
    ) {
        // Subtle OLED-safe background tinted by the current track artwork (or warm dark amber in fallback).
        if (!isFallback && artworkUrl != null) {
            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.blur(56.dp)
            } else {
                Modifier
            }
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
                    .alpha(0.24f),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(artworkScrimBrush),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isFallback) fallbackBackgroundBrush else musicBackgroundBrush),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top center: Giant current time + alarm label
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = clock.timeText,
                        style = MaterialTheme.typography.displayLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                    if (clock.periodText != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = clock.periodText,
                            style = MaterialTheme.typography.titleLarge,
                            color = YtmAlarmColors.TextSecondary,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = state.label.ifBlank { stringResource(R.string.ringing_default_label) },
                    style = MaterialTheme.typography.titleLarge,
                    color = YtmAlarmColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Center: Now playing / Loading / Fallback indicator + auto-stop countdown
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
            ) {
                when (val mode = state.playbackMode) {
                    is RingingPlaybackMode.PlayingPlaylist -> {
                        PlayingPlaylistSection(
                            mode = mode,
                            playlistTitle = state.playlistTitle,
                        )
                    }
                    RingingPlaybackMode.LoadingPlaylist -> {
                        LoadingPlaylistSection(playlistTitle = state.playlistTitle)
                    }
                    is RingingPlaybackMode.Fallback -> {
                        FallbackSection(
                            reason = mode.reason,
                            playlistTitle = state.playlistTitle,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                AutoStopCountdownCard(
                    remainingMillis = state.remainingMillis,
                    progress = state.progress,
                    isFadingOut = state.isFadingOut,
                )
            }

            // Bottom thumb zone: Secondary skip-next (playlist only) + primary STOP button
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val playingMode = state.playbackMode as? RingingPlaybackMode.PlayingPlaylist
                if (playingMode != null) {
                    OutlinedButton(
                        onClick = onSkipNext,
                        enabled = state.canSkipNext,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (state.canSkipNext) {
                                YtmAlarmColors.Outline
                            } else {
                                YtmAlarmColors.Outline.copy(alpha = 0.45f)
                            },
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = YtmAlarmColors.Surface.copy(alpha = 0.72f),
                            contentColor = YtmAlarmColors.TextPrimary,
                            disabledContentColor = YtmAlarmColors.TextSecondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        if (playingMode.isSwitchingTrack) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = YtmAlarmColors.TextSecondary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ringing_switching_track),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ringing_next_track_button),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }

                Button(
                    onClick = onStopAlarm,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = YtmAlarmColors.PrimaryAccent,
                        contentColor = YtmAlarmColors.TextPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.ringing_stop_button),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayingPlaylistSection(
    mode: RingingPlaybackMode.PlayingPlaylist,
    playlistTitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = YtmAlarmColors.SurfaceElevated,
            border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            modifier = Modifier.size(184.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = YtmAlarmColors.TextSecondary,
                    modifier = Modifier.size(56.dp),
                )
                if (!mode.trackArtworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = mode.trackArtworkUrl,
                        contentDescription = stringResource(
                            R.string.ringing_track_artwork_description,
                            mode.trackTitle,
                        ),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = mode.trackTitle,
            style = MaterialTheme.typography.titleLarge,
            color = YtmAlarmColors.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (mode.trackArtist.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = mode.trackArtist,
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!playlistTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = YtmAlarmColors.SurfaceElevated.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = YtmAlarmColors.PrimaryAccent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = playlistTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = YtmAlarmColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingPlaylistSection(
    playlistTitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = YtmAlarmColors.SurfaceElevated,
            border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            modifier = Modifier.size(120.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = YtmAlarmColors.PrimaryAccent,
                    trackColor = YtmAlarmColors.Outline,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.ringing_loading_playlist),
            style = MaterialTheme.typography.titleMedium,
            color = YtmAlarmColors.TextPrimary,
            textAlign = TextAlign.Center,
        )

        if (!playlistTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = playlistTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FallbackSection(
    reason: FallbackReason,
    playlistTitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = YtmAlarmColors.SurfaceElevated,
            border = BorderStroke(1.dp, YtmAlarmColors.WarningAmber.copy(alpha = 0.45f)),
            modifier = Modifier.size(112.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = stringResource(R.string.ringing_alarm_icon_description),
                    tint = YtmAlarmColors.WarningAmber,
                    modifier = Modifier.size(56.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = YtmAlarmColors.WarningAmber.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, YtmAlarmColors.WarningAmber.copy(alpha = 0.50f)),
        ) {
            Text(
                text = stringResource(reason.badgeStringRes()),
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.WarningAmber,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (!playlistTitle.isNullOrBlank() && reason != FallbackReason.SYSTEM_TONE_CONFIGURED) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = playlistTitle,
                style = MaterialTheme.typography.labelMedium,
                color = YtmAlarmColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AutoStopCountdownCard(
    remainingMillis: Long,
    progress: Float,
    isFadingOut: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = YtmAlarmColors.Surface,
        border = BorderStroke(1.dp, YtmAlarmColors.Outline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val countdownMessage = if (isFadingOut) {
                stringResource(R.string.ringing_fading_out)
            } else {
                val formattedRemaining = RingingTimeFormatter.formatRemainingCountdown(
                    remainingMillis,
                )
                stringResource(R.string.ringing_auto_stop_countdown, formattedRemaining)
            }

            Text(
                text = countdownMessage,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium,
                ),
                color = YtmAlarmColors.TextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = YtmAlarmColors.PrimaryAccent,
                trackColor = YtmAlarmColors.Outline,
                strokeCap = StrokeCap.Round,
            )
        }
    }
}

private fun FallbackReason.badgeStringRes(): Int = when (this) {
    FallbackReason.SYSTEM_TONE_CONFIGURED -> R.string.ringing_fallback_badge_system
    FallbackReason.NO_NETWORK -> R.string.ringing_fallback_badge_offline
    FallbackReason.SESSION_EXPIRED -> R.string.ringing_fallback_badge_session_expired
    FallbackReason.EMPTY_PLAYLIST -> R.string.ringing_fallback_badge_empty_playlist
    FallbackReason.WATCHDOG_TIMEOUT -> R.string.ringing_fallback_badge_timeout
    FallbackReason.PLAYBACK_ERROR -> R.string.ringing_fallback_badge_error
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun AlarmRingingContentPlaylistPreview() {
    YtmAlarmTheme {
        AlarmRingingContent(
            state = RingingUiState.Active(
                sessionId = 1L,
                alarmId = 1L,
                label = "Entrenar",
                durationMinutes = 5,
                remainingMillis = 252_000L,
                totalDurationMillis = 300_000L,
                playlistTitle = "Mañanas Chill",
                playbackMode = RingingPlaybackMode.PlayingPlaylist(
                    trackTitle = "Sunrise Groove",
                    trackArtist = "Lo-Fi Collective",
                    trackArtworkUrl = null,
                    canSkipNext = true,
                ),
                isFadingOut = false,
            ),
            clock = FormattedClock(timeText = "06:30", periodText = "AM"),
            onStopAlarm = {},
            onSkipNext = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun AlarmRingingContentFallbackPreview() {
    YtmAlarmTheme {
        AlarmRingingContent(
            state = RingingUiState.Active(
                sessionId = 2L,
                alarmId = 1L,
                label = "Universidad",
                durationMinutes = 5,
                remainingMillis = 252_000L,
                totalDurationMillis = 300_000L,
                playlistTitle = "Mañanas Chill",
                playbackMode = RingingPlaybackMode.Fallback(FallbackReason.NO_NETWORK),
                isFadingOut = false,
            ),
            clock = FormattedClock(timeText = "06:30", periodText = "AM"),
            onStopAlarm = {},
            onSkipNext = {},
        )
    }
}
