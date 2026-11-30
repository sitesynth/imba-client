package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * A full-window screen described by JSON (login, cabinet, ...) drawn over the home screen.
 * Opened by the `open_screen` action, closed by `back`. Bundled copy first, newer downloaded copy on top.
 */
@Composable
internal fun SduiOverlayScreen(name: String, host: SduiHost) {
    var screen by remember(name) { mutableStateOf<SduiScreen?>(null) }
    LaunchedEffect(name) {
        screen = SduiRemote.current(name)
        // a screen that cannot be loaded must not leave the user on an empty window: back to the home screen
        if (screen == null) host.dispatch(SduiAction(name = "home"))
        SduiRemote.refresh(name)
        SduiRemote.current(name)?.let { if (it != screen) screen = it }
    }
    val s = screen ?: return
    LaunchedEffect(s) { s.onOpen?.let { host.dispatch(it) } }
    if (s.present == "sheet") {
        SduiSheet(s, host)
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // swallow taps so they do not reach the home screen underneath
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
    ) {
        SduiNodes(s.top, host)
        Box(Modifier.weight(1f)) { SduiNodes(s.body, host) }
        SduiNodes(s.bottom, host)
    }
}

/** The same screen as a panel sliding up from the bottom: drag down, tap outside or Esc/back closes it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SduiSheet(s: SduiScreen, host: SduiHost) {
    val state = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { host.dispatch(SduiAction(name = "back")) },
        sheetState = state,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() },
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                SduiNodes(s.top, host)
                Box(Modifier.weight(1f)) { SduiNodes(s.body, host) }
                SduiNodes(s.bottom, host)
            }
            // the same close cross on every panel (dragging down or tapping outside closes it too)
            val src = remember { MutableInteractionSource() }
            androidx.compose.material3.IconButton(
                onClick = { host.dispatch(SduiAction(name = "back")) },
                interactionSource = src,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(end = 8.dp)
                    .imbaHover(src),
            ) {
                svgIcon("close")?.let { androidx.compose.material3.Icon(it, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}
