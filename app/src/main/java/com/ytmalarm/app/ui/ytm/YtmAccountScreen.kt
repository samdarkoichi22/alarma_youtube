package com.ytmalarm.app.ui.ytm

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.ytmalarm.app.R
import com.ytmalarm.app.core.security.AccountProfile
import com.ytmalarm.app.data.ytm.MusicSourceError
import com.ytmalarm.app.data.ytm.MusicTrack
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme

/** Pantalla 3 de `DESIGN.md`: cuenta de YouTube Music (cableado: ViewModel + selector de playlist). */
@Composable
fun YtmAccountScreen(
    onNavigateBack: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: YtmAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showPicker by rememberSaveable { mutableStateOf(false) }

    YtmAccountContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onLoginClick = onOpenLogin,
        onSyncClick = viewModel::syncNow,
        onBrowseClick = { showPicker = true },
        onSignOutConfirmed = viewModel::signOut,
        onDismissPreview = viewModel::dismissPreview,
        modifier = modifier,
    )

    if (showPicker) {
        PlaylistPickerSheet(
            onPlaylistSelected = { playlist ->
                showPicker = false
                viewModel.previewPlaylist(playlist)
            },
            onDismiss = { showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmAccountContent(
    state: YtmAccountUiState,
    onNavigateBack: () -> Unit,
    onLoginClick: () -> Unit,
    onSyncClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onSignOutConfirmed: () -> Unit,
    onDismissPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = YtmAlarmColors.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.ytm_account_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = YtmAlarmColors.TextPrimary,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                            tint = YtmAlarmColors.TextPrimary,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YtmAlarmColors.Background),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val connection = state.connection) {
                YtmConnection.Loading -> Unit
                YtmConnection.Disconnected -> DisconnectedCard(onLoginClick = onLoginClick)
                is YtmConnection.Connected -> ConnectedCard(
                    connection = connection,
                    state = state,
                    onLoginClick = onLoginClick,
                    onSyncClick = onSyncClick,
                    onBrowseClick = onBrowseClick,
                    onSignOutConfirmed = onSignOutConfirmed,
                )
            }

            state.message?.let { message -> AccountStatusMessage(message = message) }
            state.preview?.let { preview -> PreviewCard(preview = preview, onDismiss = onDismissPreview) }
        }
    }
}

@Composable
private fun AccountCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = YtmAlarmColors.Surface,
        border = BorderStroke(1.dp, YtmAlarmColors.Outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun DisconnectedCard(
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AccountCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                tint = YtmAlarmColors.WarningAmber,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = stringResource(R.string.ytm_account_disconnected_title),
                style = MaterialTheme.typography.titleMedium,
                color = YtmAlarmColors.TextPrimary,
            )
        }
        Text(
            text = stringResource(R.string.ytm_account_disconnected_body),
            style = MaterialTheme.typography.bodyMedium,
            color = YtmAlarmColors.TextSecondary,
        )
        PrimaryAction(
            text = stringResource(R.string.ytm_account_login_button),
            icon = Icons.AutoMirrored.Rounded.Login,
            onClick = onLoginClick,
        )
    }
}

@Composable
private fun ConnectedCard(
    connection: YtmConnection.Connected,
    state: YtmAccountUiState,
    onLoginClick: () -> Unit,
    onSyncClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onSignOutConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    val statusColor = if (connection.sessionExpired) YtmAlarmColors.WarningAmber else YtmAlarmColors.SecondaryAccent

    AccountCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AccountAvatar(profile = connection.profile, tint = statusColor)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = connection.profile?.name ?: stringResource(R.string.ytm_account_default_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = YtmAlarmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                connection.profile?.email?.let { email ->
                    Text(
                        text = email,
                        style = MaterialTheme.typography.labelMedium,
                        color = YtmAlarmColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (connection.sessionExpired) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(
                            if (connection.sessionExpired) {
                                R.string.ytm_account_status_expired
                            } else {
                                R.string.ytm_account_status_connected
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                    )
                }
            }
        }

        if (connection.sessionExpired) {
            Text(
                text = stringResource(R.string.ytm_account_expired_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.WarningAmber,
            )
            PrimaryAction(
                text = stringResource(R.string.ytm_account_relink_button),
                icon = Icons.AutoMirrored.Rounded.Login,
                onClick = onLoginClick,
            )
        }

        SyncSummary(
            lastSyncedEpochMs = state.lastSyncedEpochMs,
            playlistCount = state.cachedPlaylistCount,
        )

        PrimaryAction(
            text = stringResource(
                if (state.isSyncing) R.string.ytm_account_syncing else R.string.ytm_account_sync_button,
            ),
            icon = Icons.Rounded.Sync,
            onClick = onSyncClick,
            enabled = !state.isSyncing,
            isLoading = state.isSyncing,
        )
        OutlinedButton(
            onClick = onBrowseClick,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, YtmAlarmColors.Outline),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = YtmAlarmColors.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.ytm_account_browse_button),
                color = YtmAlarmColors.TextPrimary,
            )
        }
        TextButton(
            onClick = { showSignOutDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(
                text = stringResource(R.string.ytm_account_sign_out_button),
                color = YtmAlarmColors.PrimaryAccent,
            )
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = YtmAlarmColors.SurfaceElevated,
            title = {
                Text(
                    text = stringResource(R.string.ytm_account_sign_out_dialog_title),
                    color = YtmAlarmColors.TextPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.ytm_account_sign_out_dialog_body),
                    color = YtmAlarmColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOutConfirmed()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.ytm_account_sign_out_confirm),
                        color = YtmAlarmColors.PrimaryAccent,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(text = stringResource(R.string.common_cancel), color = YtmAlarmColors.TextPrimary)
                }
            },
        )
    }
}

@Composable
private fun AccountAvatar(
    profile: AccountProfile?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val avatarUrl = profile?.avatarUrl
    if (avatarUrl != null) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = stringResource(R.string.ytm_account_avatar_description),
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(56.dp)
                .clip(CircleShape),
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.AccountCircle,
            contentDescription = stringResource(R.string.ytm_account_avatar_description),
            tint = tint,
            modifier = modifier.size(56.dp),
        )
    }
}

@Composable
private fun SyncSummary(
    lastSyncedEpochMs: Long?,
    playlistCount: Int,
    modifier: Modifier = Modifier,
) {
    val lastSyncText = if (lastSyncedEpochMs == null) {
        stringResource(R.string.ytm_account_never_synced)
    } else {
        val relative = remember(lastSyncedEpochMs) {
            DateUtils.getRelativeTimeSpanString(
                lastSyncedEpochMs,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
        }
        stringResource(R.string.ytm_account_last_sync, relative)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = lastSyncText,
            style = MaterialTheme.typography.bodyMedium,
            color = YtmAlarmColors.TextPrimary,
        )
        Text(
            text = pluralStringResource(R.plurals.ytm_account_cached_playlists, playlistCount, playlistCount),
            style = MaterialTheme.typography.labelMedium,
            color = YtmAlarmColors.TextSecondary,
        )
    }
}

@Composable
private fun PrimaryAction(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = YtmAlarmColors.PrimaryAccent,
            contentColor = YtmAlarmColors.TextPrimary,
            disabledContainerColor = YtmAlarmColors.SurfaceElevated,
            disabledContentColor = YtmAlarmColors.TextSecondary,
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = YtmAlarmColors.TextSecondary,
            )
        } else {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun AccountStatusMessage(
    message: AccountMessage,
    modifier: Modifier = Modifier,
) {
    val isError = message is AccountMessage.Failed ||
        message is AccountMessage.StorageFailed ||
        message is AccountMessage.InvalidLogin
    val text = when (message) {
        is AccountMessage.SyncSucceeded ->
            pluralStringResource(R.plurals.ytm_message_sync_ok, message.playlistCount, message.playlistCount)
        AccountMessage.LoginSaved -> stringResource(R.string.ytm_message_login_saved)
        AccountMessage.StorageFailed -> stringResource(R.string.ytm_message_storage_failed)
        AccountMessage.InvalidLogin -> stringResource(R.string.ytm_message_invalid_login)
        is AccountMessage.Failed -> stringResource(message.error.messageRes())
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) YtmAlarmColors.WarningAmber else YtmAlarmColors.SecondaryAccent,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun MusicSourceError.messageRes(): Int = when (this) {
    is MusicSourceError.SessionExpired -> R.string.ytm_error_session_expired
    is MusicSourceError.NoNetwork -> R.string.ytm_error_no_network
    is MusicSourceError.EmptyPlaylist -> R.string.ytm_error_empty_playlist
    is MusicSourceError.ExtractionFailed -> R.string.ytm_error_extraction
}

@Composable
private fun PreviewCard(
    preview: PlaylistPreview,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AccountCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.ytm_preview_title, preview.playlistTitle),
                style = MaterialTheme.typography.titleMedium,
                color = YtmAlarmColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.ytm_preview_dismiss), color = YtmAlarmColors.TextSecondary)
            }
        }
        when (preview) {
            is PlaylistPreview.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = YtmAlarmColors.SecondaryAccent,
                )
                Text(
                    text = stringResource(R.string.ytm_preview_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = YtmAlarmColors.TextSecondary,
                )
            }

            is PlaylistPreview.Failed -> Text(
                text = stringResource(preview.error.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.WarningAmber,
            )

            is PlaylistPreview.Loaded -> {
                Text(
                    text = pluralStringResource(
                        R.plurals.ytm_preview_track_count,
                        preview.tracks.size,
                        preview.tracks.size,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = YtmAlarmColors.SecondaryAccent,
                )
                preview.tracks.take(PREVIEW_TRACK_LIMIT).forEach { track ->
                    TrackLine(track = track)
                }
            }
        }
    }
}

@Composable
private fun TrackLine(
    track: MusicTrack,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PlaylistThumbnail(thumbnailUrl = track.thumbnailUrl, title = track.title, size = 44.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                color = YtmAlarmColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelMedium,
                    color = YtmAlarmColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val PREVIEW_TRACK_LIMIT = 5

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun YtmAccountContentConnectedPreview() {
    YtmAlarmTheme {
        YtmAccountContent(
            state = YtmAccountUiState(
                connection = YtmConnection.Connected(
                    profile = AccountProfile(name = "Samuel", email = "samuel@example.com"),
                    sessionExpired = false,
                ),
                cachedPlaylistCount = 12,
                lastSyncedEpochMs = System.currentTimeMillis() - 3_600_000L,
                message = AccountMessage.SyncSucceeded(12),
                preview = PlaylistPreview.Loaded(
                    playlistTitle = "Mañanas Chill",
                    tracks = listOf(
                        MusicTrack("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", null),
                    ),
                ),
            ),
            onNavigateBack = {},
            onLoginClick = {},
            onSyncClick = {},
            onBrowseClick = {},
            onSignOutConfirmed = {},
            onDismissPreview = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D12)
@Composable
private fun YtmAccountContentDisconnectedPreview() {
    YtmAlarmTheme {
        YtmAccountContent(
            state = YtmAccountUiState(connection = YtmConnection.Disconnected),
            onNavigateBack = {},
            onLoginClick = {},
            onSyncClick = {},
            onBrowseClick = {},
            onSignOutConfirmed = {},
            onDismissPreview = {},
        )
    }
}
