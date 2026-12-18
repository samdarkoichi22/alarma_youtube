package com.ytmalarm.app.ui.ytm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.ytmalarm.app.R
import com.ytmalarm.app.core.database.entity.CachedPlaylistEntity
import com.ytmalarm.app.ui.theme.YtmAlarmColors
import com.ytmalarm.app.ui.theme.YtmAlarmTheme

/**
 * Pantalla 4 de `DESIGN.md`: selector de playlist en `BottomSheet`.
 * Actualiza una vez al abrirse y siempre muestra la caché de Room (también sin conexión).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerSheet(
    onPlaylistSelected: (CachedPlaylistEntity) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistPickerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = YtmAlarmColors.Surface,
        contentColor = YtmAlarmColors.TextPrimary,
        modifier = modifier,
    ) {
        PlaylistPickerContent(
            state = state,
            onRefresh = viewModel::refresh,
            onPlaylistClick = onPlaylistSelected,
        )
    }
}

/** Contenido previsualizable del selector: recibe estado inmutable y callbacks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPickerContent(
    state: PlaylistPickerUiState,
    onRefresh: () -> Unit,
    onPlaylistClick: (CachedPlaylistEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(state.playlists, query) { PlaylistFilter.filter(state.playlists, query) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.playlist_picker_title),
                style = MaterialTheme.typography.titleLarge,
                color = YtmAlarmColors.TextPrimary,
            )
            IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.playlist_picker_refresh),
                    tint = YtmAlarmColors.TextPrimary,
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = YtmAlarmColors.TextSecondary,
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.playlist_picker_clear_search),
                            tint = YtmAlarmColors.TextSecondary,
                        )
                    }
                }
            } else {
                null
            },
            placeholder = { Text(text = stringResource(R.string.playlist_picker_search_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = YtmAlarmColors.PrimaryAccent,
                unfocusedBorderColor = YtmAlarmColors.Outline,
                focusedTextColor = YtmAlarmColors.TextPrimary,
                unfocusedTextColor = YtmAlarmColors.TextPrimary,
                cursorColor = YtmAlarmColors.PrimaryAccent,
                focusedPlaceholderColor = YtmAlarmColors.TextSecondary,
                unfocusedPlaceholderColor = YtmAlarmColors.TextSecondary,
            ),
        )

        val notice = state.noticeRes()
        if (notice != null) {
            PickerNotice(text = stringResource(notice.textRes), isWarning = notice.isWarning)
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 520.dp),
        ) {
            if (filtered.isEmpty()) {
                EmptyPickerMessage(
                    text = when {
                        state.playlists.isNotEmpty() -> stringResource(R.string.playlist_picker_no_results, query.trim())
                        !state.hasSession -> stringResource(R.string.playlist_picker_no_session)
                        state.refreshError == PickerRefreshError.NO_NETWORK ->
                            stringResource(R.string.playlist_picker_empty_offline)
                        else -> stringResource(R.string.playlist_picker_empty)
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(items = filtered, key = { it.playlistId }) { playlist ->
                        PlaylistRow(playlist = playlist, onClick = { onPlaylistClick(playlist) })
                    }
                }
            }
        }
    }
}

private class PickerNoticeSpec(val textRes: Int, val isWarning: Boolean)

private fun PlaylistPickerUiState.noticeRes(): PickerNoticeSpec? = when {
    refreshError == PickerRefreshError.SESSION_EXPIRED ->
        PickerNoticeSpec(R.string.playlist_picker_session_expired, isWarning = true)
    isShowingOfflineCache && refreshError == PickerRefreshError.NO_NETWORK ->
        PickerNoticeSpec(R.string.playlist_picker_offline_notice, isWarning = true)
    isShowingOfflineCache ->
        PickerNoticeSpec(R.string.playlist_picker_error_cached, isWarning = true)
    else -> null
}

@Composable
private fun PickerNotice(
    text: String,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (isWarning) YtmAlarmColors.WarningAmber else YtmAlarmColors.SecondaryAccent
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
            )
        }
    }
}

@Composable
private fun EmptyPickerMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = YtmAlarmColors.TextSecondary,
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: CachedPlaylistEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PlaylistThumbnail(thumbnailUrl = playlist.thumbnailUrl, title = playlist.title)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.titleMedium,
                color = YtmAlarmColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.trackCount > 0) {
                Text(
                    text = pluralStringResource(
                        R.plurals.playlist_track_count,
                        playlist.trackCount,
                        playlist.trackCount,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = YtmAlarmColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
internal fun PlaylistThumbnail(
    thumbnailUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(YtmAlarmColors.SurfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        if (thumbnailUrl != null) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = stringResource(R.string.playlist_thumbnail_description, title),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = YtmAlarmColors.TextSecondary,
            )
        }
    }
}

private val previewPlaylists = listOf(
    CachedPlaylistEntity("LM", "Música que me gusta", 312, null, 0L),
    CachedPlaylistEntity("PL1", "Mañanas Chill", 48, null, 0L),
    CachedPlaylistEntity("PL2", "Gym — Energía", 1, null, 0L),
)

@Preview(showBackground = true, backgroundColor = 0xFF151922)
@Composable
private fun PlaylistPickerContentOfflinePreview() {
    YtmAlarmTheme {
        PlaylistPickerContent(
            state = PlaylistPickerUiState(
                playlists = previewPlaylists,
                refreshError = PickerRefreshError.NO_NETWORK,
            ),
            onRefresh = {},
            onPlaylistClick = {},
        )
    }
}
