package com.ytmalarm.app.ui.ringing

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ytmalarm.app.R
import com.ytmalarm.app.service.AlarmRingingState
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

@Composable
fun AlarmRingingScreen(
    state: AlarmRingingState.Active,
    onStopAlarm: () -> Unit,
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
        modifier = modifier,
    )
}

@Composable
fun AlarmRingingContent(
    state: AlarmRingingState.Active,
    clock: FormattedClock,
    onStopAlarm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                YtmAlarmColors.WarningAmber.copy(alpha = 0.14f),
                YtmAlarmColors.Background,
                YtmAlarmColors.PrimaryAccent.copy(alpha = 0.10f),
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(YtmAlarmColors.Background)
            .background(backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top center: Giant current time + alarm label
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 16.dp),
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

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = state.label.ifBlank { stringResource(R.string.ringing_default_label) },
                    style = MaterialTheme.typography.titleLarge,
                    color = YtmAlarmColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Center: Fallback alarm badge + auto-stop countdown progress
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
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

                val badgeText = if (state.playlistTitle != null && state.isFallbackMode) {
                    stringResource(R.string.ringing_fallback_badge_offline)
                } else {
                    stringResource(R.string.ringing_fallback_badge_system)
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = YtmAlarmColors.WarningAmber.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, YtmAlarmColors.WarningAmber.copy(alpha = 0.50f)),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = YtmAlarmColors.WarningAmber,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = YtmAlarmColors.Surface,
                    border = BorderStroke(1.dp, YtmAlarmColors.Outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val countdownMessage = if (state.isFadingOut) {
                            stringResource(R.string.ringing_fading_out)
                        } else {
                            val formattedRemaining = RingingTimeFormatter.formatRemainingCountdown(
                                state.remainingMillis,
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
                            progress = { state.progress },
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

            // Bottom thumb zone: Large high-contrast STOP button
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

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun AlarmRingingContentPreview() {
    YtmAlarmTheme {
        AlarmRingingContent(
            state = AlarmRingingState.Active(
                sessionId = 1L,
                alarmId = 1L,
                label = "Entrenar",
                durationMinutes = 5,
                remainingMillis = 252_000L,
                totalDurationMillis = 300_000L,
                isFallbackMode = true,
                isFadingOut = false,
            ),
            clock = FormattedClock(timeText = "06:30", periodText = "AM"),
            onStopAlarm = {},
        )
    }
}
