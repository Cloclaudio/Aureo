package com.aureo.player.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.aureo.player.R
import com.aureo.player.data.SortOrder

/** Main top bar: title, sort menu, USB output shortcut and the overflow menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AureoTopBar(
    sortOrder: SortOrder,
    onSetSortOrder: (SortOrder) -> Unit,
    onShowUsb: () -> Unit,
    onShowEqualizer: () -> Unit,
    onShowAbout: () -> Unit,
    onChangeRoot: () -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = {
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(Icons.Filled.SwapVert, contentDescription = stringResource(R.string.action_sort))
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = { Text(stringResource(order.labelRes)) },
                            onClick = {
                                onSetSortOrder(order)
                                sortMenuOpen = false
                            },
                            trailingIcon = {
                                if (order == sortOrder) {
                                    Icon(Icons.Filled.Check, contentDescription = null)
                                }
                            },
                        )
                    }
                }
            }
            IconButton(onClick = onShowUsb) {
                Icon(Icons.Filled.Usb, contentDescription = stringResource(R.string.action_usb_output))
            }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_equalizer)) },
                        onClick = {
                            overflowOpen = false
                            onShowEqualizer()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_change_folder)) },
                        onClick = {
                            overflowOpen = false
                            onChangeRoot()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_about)) },
                        onClick = {
                            overflowOpen = false
                            onShowAbout()
                        },
                    )
                }
            }
        },
    )
}
