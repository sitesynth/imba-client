package org.olcbox.app.ui.features.home.components

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import org.olcbox.app.ui.sdui.imbaHover
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenAppBar(
    onHistoryClick: () -> Unit = {},
    showAppSettingsButton: Boolean = false,
    onAppSettingsClick: () -> Unit = {},
    showSplitTunnelingButton: Boolean = false,
    onSplitTunnelingClick: () -> Unit = {},
    // null hides the «+» button (accounts get their subscription automatically)
    onAddClick: (() -> Unit)? = {},
    // when set, the bell opens this (the combined notices + support chat) instead of the notices dialog
    onBellClick: (() -> Unit)? = null,
    showOverflowMenu: Boolean = false,
    onDeleteUnreachable: () -> Unit = {},
    onDeleteDuplicates: () -> Unit = {},
    onDeleteAllSubscriptions: () -> Unit = {},
    onDeleteAllConfigs: () -> Unit = {},
    // Settings that change the home screen itself live in this menu, next to the list they affect.
    onListViewClick: (() -> Unit)? = null,
    onCreateGroupClick: (() -> Unit)? = null,
    // Desktop only: a way out of the app from the main window (the tray menu can be unavailable).
    onExitClick: (() -> Unit)? = null,
    // Messages from the panel (subscription `announce` header): (subscription name, text). Shown behind the bell.
    messages: List<Pair<String, String>> = emptyList(),
    // "logo" | "bell" | "menu": draw only that part (for headers laid out from JSON); null = the whole bar
    only: String? = null
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    var bellOpen by remember { mutableStateOf(false) }
    var seenKey by remember { mutableStateOf<String?>(null) }
    val messagesKey = messages.joinToString("|") { it.second }
    if (bellOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { bellOpen = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { bellOpen = false }) { Text("OK") }
            },
            title = { Text("Сообщения") },
            text = {
                Column(
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    if (messages.isEmpty()) {
                        Text("Пока нет сообщений", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    messages.forEach { (from, text) ->
                        Column {
                            Text(from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(org.olcbox.app.ui.features.locations.components.rememberLinkified(text), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        )
    }
    val bellButton: @Composable () -> Unit = {
            val bellSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            IconButton(
                onClick = { if (onBellClick != null) onBellClick() else { bellOpen = true; seenKey = messagesKey } },
                modifier = Modifier.imbaHover(bellSource),
                interactionSource = bellSource,
            ) {
                androidx.compose.material3.BadgedBox(
                    badge = {
                        if (messages.isNotEmpty() && seenKey != messagesKey) {
                            androidx.compose.material3.Badge(containerColor = androidx.compose.ui.graphics.Color(0xFFFF7A3D))
                        }
                    }
                ) {
                    Icon(
                        imageVector = org.olcbox.app.ui.sdui.svgIconOrBlank("bell"),
                        contentDescription = "Сообщения",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
    }
    val menuButton: @Composable () -> Unit = {
            val hasViewItems = onListViewClick != null || onCreateGroupClick != null
            if (showOverflowMenu || hasViewItems) {
                val menuSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                IconButton(onClick = { overflowExpanded = true }, modifier = Modifier.imbaHover(menuSource), interactionSource = menuSource) {
                    Icon(
                        imageVector = org.olcbox.app.ui.sdui.svgIconOrBlank("more"),
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false }
                ) {
                    val s = org.olcbox.app.ui.i18n.LocalStrings.current
                    onListViewClick?.let { open ->
                        DropdownMenuItem(
                            text = { Text(s.listViewTitle) },
                            leadingIcon = { Icon(Icons.Outlined.GridView, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                open()
                            }
                        )
                    }
                    onCreateGroupClick?.let { create ->
                        DropdownMenuItem(
                            text = { Text(s.createFolder) },
                            leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                create()
                            }
                        )
                    }
                    if (showOverflowMenu) {
                        if (hasViewItems) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = s.menuCleanupSection.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(org.olcbox.app.ui.i18n.LocalStrings.current.menuDeleteUnreachable) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onDeleteUnreachable()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(org.olcbox.app.ui.i18n.LocalStrings.current.menuDeleteDuplicates) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onDeleteDuplicates()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(org.olcbox.app.ui.i18n.LocalStrings.current.menuDeleteAllSubscriptions) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onDeleteAllSubscriptions()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(org.olcbox.app.ui.i18n.LocalStrings.current.menuDeleteAllConfigs) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                            onClick = {
                                overflowExpanded = false
                                onDeleteAllConfigs()
                            }
                        )
                    }
                }
            }
    }
    // Single parts for screens laid out from JSON (logo / bell / ⋮ menu on their own).
    when (only) {
        "logo" -> { org.olcbox.app.ui.theme.ImbaLogo(markHeight = 16.dp); return }
        "bell" -> { bellButton(); return }
        "menu" -> { menuButton(); return }
    }
    CenterAlignedTopAppBar(
        title = {
            org.olcbox.app.ui.theme.ImbaLogo(markHeight = 14.dp)
        },
        navigationIcon = {
            if (showAppSettingsButton) {
                IconButton(onClick = onAppSettingsClick) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Application settings",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                IconButton(onClick = onHistoryClick) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = "History",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        actions = {
            if (showSplitTunnelingButton) {
                IconButton(onClick = onSplitTunnelingClick) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = "Split tunneling",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            bellButton()
            if (onAddClick != null) {
                IconButton(onClick = onAddClick) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add configuration",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (onExitClick != null) {
                IconButton(onClick = onExitClick) {
                    Icon(
                        imageVector = Icons.Outlined.PowerSettingsNew,
                        contentDescription = org.olcbox.app.ui.i18n.LocalStrings.current.exitApp,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            menuButton()
        }
    )
}
