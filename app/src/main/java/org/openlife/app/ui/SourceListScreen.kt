package org.openlife.app.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.openlife.app.R
import org.openlife.app.ui.brand.FoldedCornerCard
import org.openlife.app.ui.brand.OpenLifeButton
import org.openlife.app.ui.brand.OpenLifeExtendedFloatingActionButton
import org.openlife.app.ui.brand.PerforationDivider
import org.openlife.app.ui.brand.StampBadge
import org.openlife.app.ui.brand.StampState
import org.openlife.vault.model.Source
import org.openlife.vault.model.SourceState
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceListScreen(
    state: SourceListUiState,
    loadThumbnail: suspend (UUID) -> android.graphics.Bitmap?,
    thumbnailGeneration: Long = 0L,
    onOpen: (UUID) -> Unit,
    onDelete: (UUID) -> Unit,
    onImportFromPhotoPicker: () -> Unit,
    onRetryVault: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onFinishReset: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    // P1-20-R3: held by the list's ViewModel, so the position survives a change of selection.
    listState: LazyListState = rememberLazyListState(),
) {
    StatusHost {
        var pendingDelete by remember { mutableStateOf<Source?>(null) }

        val pane = stringResource(R.string.list_title)
        Scaffold(
            modifier = Modifier.semantics { paneTitle = pane },
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            topBar = { ListTopBar(onOpenSearch, onOpenSettings, onOpenAbout) },
            // VISUAL_IDENTITY §7: one filled primary action per screen. An empty
            // list carries it in the body instead; loading and an unavailable
            // vault offer no import at all.
            floatingActionButton = {
                if (state is SourceListUiState.Loaded && state.sources.isNotEmpty()) {
                    // The content-slot overload keeps the label a plain Text; the
                    // icon/text overload hides it from semantics while animating.
                    OpenLifeExtendedFloatingActionButton(
                        modifier = Modifier.widthIn(max = FAB_MAX_WIDTH),
                        onClick = onImportFromPhotoPicker,
                        // VISUAL_IDENTITY §7: the primary action is filled vermilion,
                        // not the tonal container M3 uses for FABs by default.
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) { ImportActionContent(gap = 12.dp) }
                }
            },
        ) { padding ->
            Surface(modifier = Modifier.fillMaxSize().padding(padding)) {
                when (state) {
                    SourceListUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Announce(Announcement.statusOf(R.string.list_loading))
                        Text(stringResource(R.string.list_loading))
                    }

                    is SourceListUiState.VaultUnavailable -> VaultUnavailableScreen(
                        cause = state.cause,
                        onRetry = onRetryVault,
                        onOpenResetSettings = onOpenSettings,
                        onFinishReset = onFinishReset,
                    )

                    is SourceListUiState.Loaded -> {
                        if (state.sources.isEmpty()) {
                            EmptyList(onImportFromPhotoPicker)
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(bottom = LIST_BOTTOM_PADDING_FOR_FAB),
                            ) {
                                items(state.sources, key = { it.id }) { source ->
                                    SourceRow(
                                        source = source,
                                        loadThumbnail = loadThumbnail,
                                        thumbnailGeneration = thumbnailGeneration,
                                        onOpen = { onOpen(source.id) },
                                        onDeleteRequested = { pendingDelete = source },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        pendingDelete?.let { source ->
            DeleteConfirmationDialog(
                itemLabel = sourceLabel(source),
                onConfirm = {
                    onDelete(source.id)
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        }
    }
}

private val TITLE_MIN_FONT_SIZE = 16.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListTopBar(onOpenSearch: (() -> Unit)?, onOpenSettings: () -> Unit, onOpenAbout: () -> Unit) {
    TopAppBar(
        // One line that scales down to the width the two action buttons leave at 200 % font
        // (BasicText autosize, as the title role's own size is the largest it may take).
        // The title keeps the titleLarge role and the bar's content colour.
        title = {
            val style = MaterialTheme.typography.titleLarge
            BasicText(
                stringResource(R.string.list_title),
                modifier = Modifier.asHeading(),
                style = style.copy(color = LocalContentColor.current),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = TITLE_MIN_FONT_SIZE, maxFontSize = style.fontSize),
            )
        },
        actions = {
            // P2-08: local search; an empty vault simply finds nothing.
            if (onOpenSearch != null) {
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.list_search_content_description),
                    )
                }
            }
            ListOverflowMenu(onOpenSettings = onOpenSettings, onOpenAbout = onOpenAbout)
        },
    )
}

@Composable
private fun SourceRow(
    source: Source,
    loadThumbnail: suspend (UUID) -> android.graphics.Bitmap?,
    thumbnailGeneration: Long,
    onOpen: () -> Unit,
    onDeleteRequested: () -> Unit,
) {
    val deletionPending = source.state == SourceState.DELETING
    // spacedBy, not padding(start): under RTL a wrapping label's unclipped
    // bounds would otherwise sit flush against the delete control.
    Column(modifier = Modifier.fillMaxWidth()) {
        FoldedCornerCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            val openLabel = stringResource(R.string.list_open_action)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .then(
                        if (deletionPending) {
                            Modifier
                        } else {
                            Modifier.clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
                        },
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (source.state == SourceState.CORRUPT || deletionPending) {
                        Icon(Icons.Filled.Warning, contentDescription = stringResource(R.string.content_unavailable))
                    } else {
                        RowThumbnail(source.id, loadThumbnail, thumbnailGeneration)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        withDataSpan(sourceLabel(source), importedTime(source)),
                        modifier = Modifier.testTag("source_row_label"),
                    )
                    if (source.state == SourceState.READY) {
                        StampBadge(StampState.Saved, modifier = Modifier.padding(top = 4.dp))
                    } else if (source.state == SourceState.CORRUPT) {
                        Text(stringResource(R.string.content_unavailable), style = MaterialTheme.typography.bodySmall)
                    } else if (deletionPending) {
                        Text(
                            stringResource(R.string.deletion_pending_retry),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(stringResource(R.string.content_unavailable), style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = onDeleteRequested) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = if (deletionPending) {
                            stringResource(R.string.retry_deletion_content_description)
                        } else {
                            stringResource(R.string.delete_content_description, sourceLabel(source))
                        },
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        PerforationDivider(modifier = Modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun ListOverflowMenu(onOpenSettings: () -> Unit, onOpenAbout: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.list_more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_title)) },
                onClick = {
                    expanded = false
                    onOpenSettings()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.about_title)) },
                onClick = {
                    expanded = false
                    onOpenAbout()
                },
            )
        }
    }
}

/** VISUAL_IDENTITY §7: a typographic empty state with exactly one action. */
@Composable
private fun EmptyList(onImportFromPhotoPicker: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.list_empty_title),
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.asHeading(),
        )
        Text(
            stringResource(R.string.list_empty),
            modifier = Modifier.padding(top = 12.dp),
            textAlign = TextAlign.Center,
        )
        OpenLifeButton(onClick = onImportFromPhotoPicker, modifier = Modifier.padding(top = 24.dp)) {
            ImportActionContent(gap = 8.dp)
        }
    }
}

/** The import action's icon and label, for the FAB and the empty-list button. */
@Composable
private fun ImportActionContent(gap: Dp) {
    // Decorative: the text beside it names the action.
    Icon(Icons.Filled.Add, contentDescription = null)
    Text(stringResource(R.string.list_import_from_photos), modifier = Modifier.padding(start = gap))
}

private val LIST_BOTTOM_PADDING_FOR_FAB = 96.dp

/** At 200 % font the import label wraps inside this width instead of running past the screen edge. */
private val FAB_MAX_WIDTH = 240.dp

/**
 * A negative load shows the unavailable warning rather than an empty box
 * (P1-13-R4). The bitmap belongs to the view model's cache, which may hand it
 * to a later composition, so this row never recycles it (P1-13-R6).
 */
@Composable
private fun RowThumbnail(
    sourceId: UUID,
    loadThumbnail: suspend (UUID) -> android.graphics.Bitmap?,
    thumbnailGeneration: Long,
) {
    val thumbnail by produceState<ThumbnailState>(ThumbnailState.Loading, sourceId, thumbnailGeneration) {
        value = loadThumbnail(sourceId)?.let(ThumbnailState::Shown) ?: ThumbnailState.Unavailable
    }
    when (val current = thumbnail) {
        ThumbnailState.Loading -> Unit

        is ThumbnailState.Shown -> Image(
            bitmap = current.bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.saved_image_thumbnail_content_description),
        )

        ThumbnailState.Unavailable -> Icon(
            Icons.Filled.Warning,
            contentDescription = stringResource(R.string.content_unavailable),
        )
    }
}

private sealed interface ThumbnailState {
    data object Loading : ThumbnailState
    class Shown(val bitmap: android.graphics.Bitmap) : ThumbnailState
    data object Unavailable : ThumbnailState
}
