package com.aureo.player.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aureo.player.R
import com.aureo.player.data.BrowserEntry

@Composable
fun BrowserScreen(
    state: BrowserUiState,
    onEntryClick: (BrowserEntry) -> Unit,
    onCrumbClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    Column(modifier = modifier.fillMaxSize()) {
        Breadcrumb(stack = state.stack, onCrumbClick = onCrumbClick)

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.loading && state.entries.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))

                state.entries.isEmpty() ->
                    Text(
                        text = stringResource(R.string.browser_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )

                else -> LazyColumn(contentPadding = contentPadding) {
                    items(state.entries, key = { it.uri.toString() }) { entry ->
                        EntryRow(entry = entry, onClick = { onEntryClick(entry) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Breadcrumb(stack: List<FolderRef>, onCrumbClick: (Int) -> Unit) {
    if (stack.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        stack.forEachIndexed { index, ref ->
            if (index > 0) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = ref.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                color = if (index == stack.lastIndex) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .clickable { onCrumbClick(index) }
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun EntryRow(entry: BrowserEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val (icon, tint) = when {
            entry.isDirectory -> Icons.Filled.Folder to MaterialTheme.colorScheme.primary
            entry.isDsd -> Icons.Filled.GraphicEq to MaterialTheme.colorScheme.secondary
            else -> Icons.Filled.MusicNote to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        }
        Icon(imageVector = icon, contentDescription = null, tint = tint)
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!entry.isDirectory) {
                Text(
                    text = if (entry.isDsd) {
                        stringResource(R.string.file_type_dsd, entry.extension.uppercase())
                    } else {
                        entry.extension.uppercase()
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
            }
        }
    }
}
