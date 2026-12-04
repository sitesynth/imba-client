package org.olcbox.app.ui.features.home

import org.olcbox.app.ui.theme.imbaPanel
import org.olcbox.app.ui.features.home.components.VkLinkPromptDialog
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import org.olcbox.app.ui.sdui.ImbaOutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import org.olcbox.app.data.model.AppBehaviorSettings
import org.olcbox.app.data.model.CustomGroup
import org.olcbox.app.data.model.EngineType
import org.olcbox.app.ui.features.home.components.folderMemberKey
import org.olcbox.app.ui.components.StartButton
import org.olcbox.app.ui.i18n.LocalStrings
import org.olcbox.app.ui.features.home.components.AddConfigurationSheet
import org.olcbox.app.ui.features.home.components.FreeServersSheet
import org.olcbox.app.ui.features.home.components.HomeScreenAppBar
import org.olcbox.app.ui.features.home.components.ListViewSheet
import org.olcbox.app.ui.features.home.components.SessionSheet
import org.olcbox.app.ui.features.home.components.locationSelectorContent
import org.olcbox.app.ui.features.home.components.LogsSheet
import org.olcbox.app.ui.features.home.components.RelayStatus
import org.olcbox.app.ui.features.locations.LocationViewModel
import androidx.compose.ui.graphics.luminance
import org.olcbox.app.ui.i18n.LocalizationState
import org.olcbox.app.ui.auth.ImbaAuth
import org.olcbox.app.ui.sdui.SduiOverlayScreen
import org.olcbox.app.ui.sdui.LocalSduiActions
import kotlinx.datetime.toLocalDateTime
import org.olcbox.app.ui.sdui.LocalSduiOs
import org.olcbox.app.ui.sdui.LocalSduiPlatform
import org.olcbox.app.ui.sdui.BypassCities
import org.olcbox.app.ui.sdui.BypassMode
import org.olcbox.app.ui.sdui.BypassSwitch
import org.olcbox.app.ui.sdui.InboxPanel
import org.olcbox.app.ui.sdui.SduiEnv
import org.olcbox.app.ui.sdui.matches
import org.olcbox.app.ui.sdui.SduiHost
import org.olcbox.app.ui.sdui.SduiNode
import org.olcbox.app.ui.sdui.SduiNodes
import org.olcbox.app.ui.sdui.SduiRemote
import org.olcbox.app.ui.sdui.SduiScreen
import org.olcbox.app.ui.sdui.SduiWidget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeScreenViewModel,
    locationViewModel: LocationViewModel,
    scrollState: LazyListState,
    onToggleClick: () -> Unit = { viewModel.ToggleVpn() },
    onImportFileRequested: () -> Unit = {},
    onImportFromClipboardRequested: (onImported: () -> Unit, onError: (String) -> Unit) -> Unit = { _, _ -> },
    onScanQrRequested: () -> Unit = {},
    onCopyConfigRequested: () -> Unit = { viewModel.onCopyFullConfigClicked() },
    onSaveLogsRequested: (onSaved: (String) -> Unit, onError: (String) -> Unit) -> Unit = { _, _ -> },
    showAppSettingsButton: Boolean = false,
    canScanQr: Boolean = false,
    onAppSettingsClick: () -> Unit = {},
    showSplitTunnelingButton: Boolean = false,
    onSplitTunnelingClick: () -> Unit = {},
    onOpenLocationSettings: (String?) -> Unit,
    onAddLocation: () -> Unit,
    // «Создать вручную»: a new location that starts on the picked engine (AmneziaWG/WG = Standard + wireguard).
    onAddLocationOfType: (engine: EngineType, wireguard: Boolean) -> Unit = { _, _ -> onAddLocation() },
    onAddVlessLocation: () -> Unit = onAddLocation,
    onAddTurnableLocation: () -> Unit = onAddLocation,
    // The «Добавить» field: import exactly this text (subscription URLs, share links, JSON).
    onImportTextRequested: (text: String, onImported: () -> Unit, onError: (String) -> Unit) -> Unit =
        { text, onImported, onError -> viewModel.onImportFullConfig(text, onImported, onError) },
    confirmBeforeDelete: Boolean = true,
    /** How many locations to probe in parallel during a ping pass (the ping-speed knob). */
    pingParallelism: Int = AppBehaviorSettings.DEFAULT_PING_PARALLELISM,
    /** Cap on the free-servers list (AppBehaviorSettings.freeServersLimit). */
    freeServersLimit: Int = AppBehaviorSettings.DEFAULT_FREE_SERVERS_LIMIT,
    /** A newer app release is available on GitHub → show the "update app" banner above the nav bar. */
    updateAvailable: Boolean = false,
    /** Tapping the update banner's button — opens the update offer (auto/manual). */
    onUpdateClick: () -> Unit = {},
    onUnlockExperimental: () -> Unit = {},
    collapsedGroups: Set<String> = emptySet(),
    pinnedGroups: List<String> = emptyList(),
    pingSortedGroups: Set<String> = emptySet(),
    pingSortDescendingGroups: Set<String> = emptySet(),
    pinnedCustomLocations: List<String> = emptyList(),
    customLocationsPingSorted: Boolean = false,
    customLocationsPingSortDescending: Boolean = false,
    // Render the config list as a 2-column grid (app-settings toggle).
    twoColumns: Boolean = false,
    // Show the round "Авто = fastest" satellite button next to the connect button (app-settings toggle).
    showAutoButton: Boolean = true,
    showGroupAutoPick: Boolean = true,
    onToggleGroupCollapsed: (String) -> Unit = {},
    onToggleGroupPinned: (String) -> Unit = {},
    // A subscription's group key changed with its URL: (old key, new key) — pins/folders follow it.
    onSubscriptionKeyChanged: (oldKey: String, newKey: String) -> Unit = { _, _ -> },
    onToggleGroupPingSort: (String) -> Unit = {},
    onToggleCustomLocationPinned: (String) -> Unit = {},
    onToggleCustomLocationsPingSort: () -> Unit = {},
    // Folders (user-created groups).
    customGroups: List<CustomGroup> = emptyList(),
    onCreateFolder: (name: String, memberKeys: List<String>) -> Unit = { _, _ -> },
    onRenameFolder: (id: String, name: String) -> Unit = { _, _ -> },
    onDeleteFolder: (id: String) -> Unit = {},
    onAddToFolder: (id: String, memberKeys: List<String>) -> Unit = { _, _ -> },
    onRemoveFromFolder: (memberKeys: List<String>) -> Unit = {},
    onToggleFolderPinned: (String) -> Unit = {},
    onToggleFolderCollapsed: (String) -> Unit = {},
    // Desktop wide-window layout: the locations list moves into a LEFT pane while the connect
    // controls (timer/start button) stay on the right, like Happ/Hiddify desktop.
    wideLayout: Boolean = false,
    // Extra content under the start button (e.g. the desktop proxy/tunnel mode switch).
    extraConnectContent: (@Composable () -> Unit)? = null,
    // Desktop only: shows an exit button in the top bar.
    onExitClick: (() -> Unit)? = null,
    // The app behaviour settings for the ⋮ menu's «Вид списка» sheet.
    // (null hides it: the platform keeps those switches in its own settings).
    appBehavior: AppBehaviorSettings? = null,
    onAppBehaviorChanged: (AppBehaviorSettings) -> Unit = {},
    // Share a subscription (QR / link) from its sheet; null hides «Поделиться» there.
    onShareSubscriptionRequested: ((url: String) -> Unit)? = null
) {
    var isLogsSheetOpen by remember { mutableStateOf(false) }
    var isListViewSheetOpen by remember { mutableStateOf(false) }
    var isSessionSheetOpen by remember { mutableStateOf(false) }
    var isAddSheetOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    // Folder dialogs: create / rename (a small name dialog), "choose folder" target sheet, delete confirm.
    var folderDialog by remember { mutableStateOf<FolderDialog?>(null) }
    var chooseFolderForMembers by remember { mutableStateOf<List<String>?>(null) }
    var pendingFolderDelete by remember { mutableStateOf<String?>(null) }
    val s = LocalStrings.current

    // Bulk-selection: long-press a row to enter multi-select, tick several, then delete them at once.
    val selectedIds = remember { mutableStateListOf<String>() }
    var selectionMode by remember { mutableStateOf(false) }
    fun exitSelection() { selectionMode = false; selectedIds.clear() }
    fun toggleSelected(id: String) {
        if (id in selectedIds) selectedIds.remove(id) else selectedIds.add(id)
        if (selectedIds.isEmpty()) selectionMode = false
    }
    fun startSelection(id: String) {
        selectionMode = true
        if (id !in selectedIds) selectedIds.add(id)
    }

    val state by viewModel.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // The list must not fall back to the top by itself. A background change of the data (the free servers are
    // replaced by the auto-update, a refresh) can leave the list short for an instant, and LazyColumn then resets
    // its position to 0 for good. When that happens with no finger on the list, bring the position back as soon
    // as the items are there again.
    LaunchedEffect(scrollState) {
        var stable: Pair<Int, Int>? = null   // where the user last left the list (index > 0)
        var touched = false                  // the user scrolled since [stable] was taken
        var lost: Pair<Int, Int>? = null     // position to bring back after an unexpected fall to the top
        snapshotFlow {
            listOf(
                scrollState.firstVisibleItemIndex,
                scrollState.firstVisibleItemScrollOffset,
                if (scrollState.isScrollInProgress) 1 else 0,
                scrollState.layoutInfo.totalItemsCount
            )
        }.collect { (index, offset, scrolling, total) ->
            if (scrolling == 1) {
                touched = true
                lost = null
                return@collect
            }
            val back = lost
            if (back != null) {
                if (total > back.first) {
                    lost = null
                    scrollState.scrollToItem(back.first, back.second)
                }
                return@collect
            }
            val before = stable
            if (index == 0 && offset == 0 && before != null && !touched) {
                lost = before
                if (total > before.first) {
                    lost = null
                    scrollState.scrollToItem(before.first, before.second)
                }
            } else {
                stable = if (index > 0) index to offset else null
                touched = false
            }
        }
    }

    // Free servers auto-update (the group menu's switch): checked every few minutes while the app lives.
    // Only with the window in focus: a search checks thousands of servers on several threads, and run
    // behind the screen / from the background it heats the phone (Samsung "uses a lot of resources").
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    LaunchedEffect(pingParallelism, freeServersLimit) {
        delay(60_000L)
        while (true) {
            if (windowInfo.isWindowFocused) viewModel.autoUpdateFreeServersIfDue(pingParallelism, freeServersLimit)
            delay(10 * 60_000L)
        }
    }

    LaunchedEffect(state.connectError) {
        val error = state.connectError
        if (!error.isNullOrBlank()) {
            snackbarHostState.showSnackbar(error)
            viewModel.clearConnectError()
        }
    }
    // True while an "Auto = fastest" pass (ping → pick → connect) is in flight, so the Auto button
    // shows a spinner and ignores re-taps instead of launching a second concurrent pass.
    var autoRunning by remember { mutableStateOf(false) }
    // The ids a per-group auto-pick is running for (null = idle, or the whole-list Auto button).
    var autoPickTarget by remember { mutableStateOf<List<String>?>(null) }
    val pingsState = locationViewModel.pingsState
    // Pause / resume / drop of the running ping pass: the group's ping button turns into these while it runs.
    val pingPaused = (pingsState as? org.olcbox.app.ui.features.locations.PingsState.Loading)?.paused == true
    val showPingControls = org.olcbox.app.ui.features.locations.components.LocalShowPingControls.current
    val pingControls = remember(pingPaused, showPingControls) {
        if (!showPingControls) null else org.olcbox.app.ui.features.locations.components.PingControls(
            paused = pingPaused,
            onPause = { locationViewModel.pausePings() },
            onResume = { locationViewModel.resumePings() },
            onCancel = { locationViewModel.cancelPings() }
        )
    }
    // Global core = sing-box: xhttp/raw-Xray servers can't run there, so they're hidden (not deleted).
    val hideXrayOnly = appBehavior?.globalProxyCore == org.olcbox.app.data.model.ProxyCore.SingBox
    val locations = locationViewModel.locations.toList()
        .filterNot { hideXrayOnly && it.config?.requiresXray() == true }
    // Drop selected ids that no longer exist (e.g. after a delete) so the count stays accurate.
    selectedIds.retainAll(locations.map { it.storageId }.toSet())
    val hasSubscriptions = locations.any { !it.subscriptionUrl.isNullOrBlank() }

    val needsVkLink = !state.canStartVpn && !state.isVpnConnected && !state.isVpnLoading &&
        state.selectedLocation?.config?.needsVkLink() == true
    val requiresSetup = !state.canStartVpn && !state.isVpnConnected && !state.isVpnLoading && !needsVkLink
    var vkPromptOpen by remember { mutableStateOf(false) }
    if (vkPromptOpen) {
        VkLinkPromptDialog(
            onDismiss = { vkPromptOpen = false },
            onConfirm = { link ->
                vkPromptOpen = false
                state.selectedLocation?.storageId?.let { id ->
                    locationViewModel.setLocationVkLink(id, link) { viewModel.loadCurrentConfig { onToggleClick() } }
                }
            }
        )
    }

    val primaryActionLabel = when {
        requiresSetup -> s.labelSetup
        state.isVpnLoading || state.isVpnConnected -> s.labelStop
        else -> s.labelStart
    }

    fun refreshSubscriptions() {
        viewModel.refreshSubscriptions { updatedCount ->
            locationViewModel.loadLocations {
                viewModel.restartVpnIfRunning()

                val message = if (updatedCount > 0) {
                    s.subscriptionsUpdatedCount(updatedCount)
                } else {
                    s.subscriptionsUpdateFailed
                }

                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    fun refreshOneSubscription(url: String) {
        if (url.trim() == FREE_SERVERS_URL) {
            viewModel.loadFreeServers(parallelism = pingParallelism, limit = freeServersLimit, onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } })
            return
        }
        viewModel.refreshSubscription(url) { updatedCount ->
            locationViewModel.loadLocations {
                viewModel.restartVpnIfRunning()
                val message = if (updatedCount > 0) {
                    s.subscriptionsUpdatedCount(updatedCount)
                } else {
                    s.subscriptionsUpdateFailed
                }
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    // «Обход блокировок» ON: a city row stands for its WDTT channel, so it shows that channel's ping (through the
    // live tunnel when it's the connected one, a dash otherwise) — not the TCP time to the city's usual entry server.
    fun pingConfigFor(config: org.olcbox.app.data.model.LocationConfig): org.olcbox.app.data.model.LocationConfig {
        val cities = BypassCities.ids.value ?: return config
        val city = locations.firstOrNull { it.config === config && it.storageId in cities } ?: return config
        val wdttId = WdttCities.match(locations)[city.storageId] ?: return config
        return locations.firstOrNull { it.storageId == wdttId }?.config ?: config
    }

    fun refreshHttpPings(targetLocationIds: List<String>? = null) {
        locationViewModel.refreshPings(
            targetLocationIds = targetLocationIds,
            parallelism = pingParallelism,
            budgetMs = viewModel.pingBudgetMs,
            performPing = { config ->
                viewModel.performPingFor(pingConfigFor(config))
            },
        )
    }

    // "Auto = fastest": proxy-ping every ready location in parallel (the real-handshake probe, the only
    // measure that reflects whether a node actually WORKS — not just that a TCP/ICMP port answers),
    // then hand the fastest-first order to the model, which connects to the first that comes up and
    // advances on failure. App-level only; nothing about the running tunnel is touched.
    fun autoConnectFastest(onlyIds: Collection<String>? = null) {
        if (autoRunning) return
        // config.json -> maps.auto_exclude {"🇷🇺": "1"}: the lightning never picks a server whose name has one of
        // these words (the Russian flag = every Russian server). They stay in the list; only the auto pick skips them.
        val skip = org.olcbox.app.remote.AppConfig.mapKeys("auto_exclude")
        val candidates = locations.filter {
            it.config?.isComplete() == true && (onlyIds == null || it.storageId in onlyIds) &&
                (skip.isEmpty() || skip.none { w -> it.fullName.lowercase().contains(w) })
        }
        if (candidates.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar(s.autoConnectNoServers) }
            return
        }
        autoRunning = true
        autoPickTarget = onlyIds?.toList()
        // The lightning only connects: with fresh pings already on the rows it picks from them without a new
        // ping pass (the speedometer is the button that measures). Only when nothing was measured yet does it ping.
        val known = (locationViewModel.pingsState as? org.olcbox.app.ui.features.locations.PingsState.Success)?.pings.orEmpty()
        val measured = candidates.mapNotNull { c -> known[c.storageId]?.let { c.storageId to it } }.sortedBy { it.second }
        if (measured.isNotEmpty()) {
            val order = measured.map { it.first } + candidates.map { it.storageId }.filter { id -> measured.none { it.first == id } }
            viewModel.autoConnectInOrder(order) { connectedName ->
                autoRunning = false
                autoPickTarget = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (connectedName != null) s.autoConnectConnected(connectedName) else s.autoConnectFailed
                    )
                }
            }
            return
        }
        scope.launch { snackbarHostState.showSnackbar(s.autoConnectSearching) }
        locationViewModel.refreshPings(
            targetLocationIds = candidates.map { it.storageId },
            // One shared knob: the auto pass uses the same "ping parallelism" slider from settings
            // as the manual ping button, so users control both speeds in one place.
            parallelism = pingParallelism,
            budgetMs = viewModel.pingBudgetMs,
            performPing = { config -> viewModel.performPingFor(pingConfigFor(config)) },
            onComplete = { _, _ ->
                val pings = (locationViewModel.pingsState as? org.olcbox.app.ui.features.locations.PingsState.Success)
                    ?.pings.orEmpty()
                // Reachable nodes first, fastest → slowest; if none answered, still try them all in list order.
                val reachable = candidates
                    .map { it.storageId to pings[it.storageId] }
                    .filter { it.second != null }
                    .sortedBy { it.second }
                    .map { it.first }
                val order = reachable.ifEmpty { candidates.map { it.storageId } }
                viewModel.autoConnectInOrder(order) { connectedName ->
                    autoRunning = false
                    autoPickTarget = null
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (connectedName != null) s.autoConnectConnected(connectedName)
                            else s.autoConnectFailed
                        )
                    }
                }
            },
        )
    }

    // Home-screen widget "Auto" button → fastest-server search. Waits until at least one ready
    // location is loaded so a cold start (app launched by the tap) doesn't see an empty list.
    val autoSignalPending by org.olcbox.app.widget.WidgetAutoSignal.pending.collectAsState()
    LaunchedEffect(autoSignalPending, locations.size) {
        if (autoSignalPending && locations.any { it.config?.isComplete() == true }) {
            org.olcbox.app.widget.WidgetAutoSignal.consume()
            autoConnectFastest()
        }
    }

    fun afterDeletion(message: String) {
        viewModel.loadCurrentConfig()
        viewModel.restartVpnIfRunning()
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun executeDelete(request: PendingDelete) {
        when (request) {
            is PendingDelete.Subscription ->
                locationViewModel.deleteLocations(request.ids) { afterDeletion(s.subscriptionDeleted) }
            PendingDelete.AllSubscriptions ->
                locationViewModel.deleteAllSubscriptions { afterDeletion(s.subscriptionsDeleted) }
            PendingDelete.AllConfigs ->
                locationViewModel.deleteAllLocations { afterDeletion(s.configsDeleted) }
            PendingDelete.Unreachable ->
                locationViewModel.deleteUnreachableCustomLocations { count ->
                    if (count > 0) afterDeletion(s.unreachableDeleted(count))
                    else scope.launch { snackbarHostState.showSnackbar(s.noUnreachableFound) }
                }
            PendingDelete.Duplicates ->
                locationViewModel.deleteDuplicateLocations { count ->
                    if (count > 0) afterDeletion(s.duplicatesDeleted(count))
                    else scope.launch { snackbarHostState.showSnackbar(s.noDuplicatesFound) }
                }
        }
    }

    fun requestDelete(request: PendingDelete) {
        if (confirmBeforeDelete) pendingDelete = request else executeDelete(request)
    }

    var sduiOverlay by remember { mutableStateOf<String?>(null) }
    // screens opened on top of each other: back returns to the previous one
    val overlayStack = remember { mutableStateListOf<String>() }
    val bypassMode by BypassMode.mode.collectAsState()
    val userOrder by LocationOrder.names.collectAsState()
    var userStopped by remember { mutableStateOf(false) }
    var lastFallbackAt by remember { mutableStateOf(0L) }
    val isRu = org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian
    // city storage id → its WDTT channel (see WdttCities), and back
    val wdttByCity = remember(locations) { WdttCities.match(locations) }
    val cityByWdtt = remember(wdttByCity) { wdttByCity.entries.associate { (city, w) -> w to city } }
    // ON: the city rows show the crossed «БС» badge (cities without a channel are greyed out)
    LaunchedEffect(bypassMode, wdttByCity) {
        BypassCities.ids.value = if (bypassMode == BypassMode.ON) wdttByCity.keys else null
    }
    /** "🇵🇹 Lisbon" → "Lisbon". */
    fun cityName(id: String?): String? = locations.firstOrNull { it.storageId == id }
        ?.let { org.olcbox.app.util.parseEmojiAndName(it.fullName).second.trim() }?.takeIf { it.isNotBlank() }
    /** The snackbar after a connect: a WDTT channel reads «Режим обхода блокировок (Город) подключён». */
    fun connectedMessage(name: String?): String {
        if (name == null) return s.autoConnectFailed
        val wdttId = locations.firstOrNull { WdttCities.isWdtt(it) && it.config?.displayName() == name }?.storageId
            ?: return s.autoConnectConnected(name)
        val city = cityName(cityByWdtt[wdttId])
            ?: name.replace(Regex("\\s*\\((WDTT|VK-TURN)\\)\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("^\\s*IMBA\\s+", RegexOption.IGNORE_CASE), "").trim()
        return org.olcbox.app.remote.AppConfig.tr(isRu, "Режим обхода блокировок ($city) подключён", "Block bypass mode ($city) connected")
    }
    // Connect honouring «Обход блокировок»: AUTO = usual servers first, then WDTT; ON = WDTT only. OFF = as always.
    fun connectWithMode(preferWdtt: Boolean = false, reconnect: Boolean = false) {
        if (!reconnect && (state.isVpnConnected || state.isVpnLoading || bypassMode == BypassMode.OFF)) {
            userStopped = state.isVpnConnected || state.isVpnLoading
            onToggleClick()
            return
        }
        val ready = locations.filter { it.config?.isComplete() == true }
        val selected = locationViewModel.selectedLocationId
        // the selected city's own channel goes first
        val preferredWdtt = wdttByCity[selected] ?: selected
        val wdtt = ready.filter { it.config?.vkturn?.usesWdtt() == true }
            .sortedBy { if (it.storageId == preferredWdtt) 0 else 1 }
        val wdttIds = wdtt.map { it.storageId }.toSet()
        val normal = ready.filter { it.storageId !in wdttIds }.sortedBy { if (it.storageId == selected) 0 else 1 }
        // ON = the selected city's own channel only. Trying every city's channel in turn made a failed connect
        // hop the selection from city to city (it ended up on whichever was tried last, e.g. Jacksonville).
        val selectedIsCity = selected != null && selected !in wdtt.map { it.storageId }
        if (bypassMode == BypassMode.ON && selectedIsCity && selected !in wdttByCity && wdtt.isNotEmpty()) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    org.olcbox.app.remote.AppConfig.tr(isRu, "Для этого города нет режима обхода блокировок", "This city has no block bypass mode")
                )
            }
            return
        }
        val order = when {
            bypassMode == BypassMode.ON -> wdtt.filter { it.storageId == preferredWdtt }.ifEmpty { wdtt.take(1) }
            preferWdtt -> wdtt + normal
            else -> normal + wdtt
        }
        if (wdtt.isEmpty()) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    org.olcbox.app.remote.AppConfig.tr((org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian), "Каналы обхода появятся после входа в аккаунт с действующей подпиской", "Bypass channels appear after you sign in with an active subscription")
                )
            }
            if (bypassMode == BypassMode.ON) return
        }
        userStopped = false
        if (order.isEmpty()) { onToggleClick(); return }
        viewModel.autoConnectInOrder(order.map { it.storageId }) { name ->
            scope.launch { snackbarHostState.showSnackbar(connectedMessage(name)) }
        }
    }
    // One WDTT channel per server: the account's links are re-imported (a changed password → a new link),
    // which left copies with _2/_3 ids. Keep the last copy of each peer — the newest link.
    LaunchedEffect(locations.size, locationViewModel.hasLoadedLocations, state.isVpnConnected, state.isVpnLoading) {
        if (!locationViewModel.hasLoadedLocations || state.isVpnConnected || state.isVpnLoading) return@LaunchedEffect
        val extra = locations.filter(WdttCities::isWdtt)
            .groupBy { it.config?.vkturn?.wdttPeer.orEmpty() }
            .values.flatMap { copies -> copies.dropLast(1) }
            .map { it.storageId }
        if (extra.isNotEmpty()) locationViewModel.deleteLocations(extra) { viewModel.loadCurrentConfig() }
    }
    // AUTO: when the connection drops by itself, bring it back through the WDTT channel (at most once a minute)
    var wasConnected by remember { mutableStateOf(false) }
    LaunchedEffect(state.isVpnConnected) {
        val dropped = wasConnected && !state.isVpnConnected && !state.isVpnLoading
        wasConnected = state.isVpnConnected
        val now = kotlin.time.TimeSource.Monotonic.markNow()
        if (dropped && !userStopped && bypassMode == BypassMode.AUTO) {
            val t = kotlin.time.Clock.System.now().toEpochMilliseconds()
            if (t - lastFallbackAt > 60_000L) {
                lastFallbackAt = t
                connectWithMode(preferWdtt = true)
            }
        }
    }
    // Bypass not ON: the selection must be a city, not the hidden WDTT channel the bypass mode left behind —
    // otherwise the big button keeps dialling that channel with the switch OFF. (Not while a connection runs.)
    LaunchedEffect(bypassMode, cityByWdtt, locationViewModel.selectedLocationId, state.isVpnConnected, state.isVpnLoading) {
        if (bypassMode == BypassMode.ON || state.isVpnConnected || state.isVpnLoading) return@LaunchedEffect
        val city = locationViewModel.selectedLocationId?.let { cityByWdtt[it] } ?: return@LaunchedEffect
        locationViewModel.selectLocation(city) { viewModel.loadCurrentConfig() }
    }
    // ON while already connected through a usual location: switch to the WDTT channel right away
    // (autoConnectInOrder stops the current connection first). AUTO/OFF leave a working connection alone.
    var prevBypassMode by remember { mutableStateOf(bypassMode) }
    LaunchedEffect(bypassMode) {
        val prev = prevBypassMode
        prevBypassMode = bypassMode
        if (bypassMode == BypassMode.ON && prev != BypassMode.ON && state.isVpnConnected && !state.isVpnLoading) {
            val activeIsWdtt = locations.firstOrNull { it.storageId == locationViewModel.selectedLocationId }
                ?.config?.vkturn?.usesWdtt() == true
            if (!activeIsWdtt) connectWithMode(reconnect = true)
        }
    }
    val panelMessages: List<Pair<String, String>> = locations
            .mapNotNull { l ->
                val sub = l.metadata?.subscription ?: return@mapNotNull null
                val text = sub.announce?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val from = (sub.customName?.takeIf { it.isNotBlank() } ?: sub.name?.takeIf { it.isNotBlank() }) ?: "IMBA"
                from to text
            }
            .distinctBy { it.second }
    val appBarContent: @Composable (Boolean, Boolean, String?) -> Unit = { hideAdd, inboxBell, only ->
            HomeScreenAppBar(
                onHistoryClick = { isLogsSheetOpen = true },
                showAppSettingsButton = showAppSettingsButton,
                onAppSettingsClick = onAppSettingsClick,
                showSplitTunnelingButton = showSplitTunnelingButton,
                onSplitTunnelingClick = onSplitTunnelingClick,
                onAddClick = if (hideAdd) null else { { isAddSheetOpen = true } },
                onBellClick = if (inboxBell) { { sduiOverlay = "inbox" } } else null,
                showOverflowMenu = locations.isNotEmpty(),
                onDeleteUnreachable = { requestDelete(PendingDelete.Unreachable) },
                onDeleteDuplicates = { requestDelete(PendingDelete.Duplicates) },
                onDeleteAllSubscriptions = { requestDelete(PendingDelete.AllSubscriptions) },
                onDeleteAllConfigs = { requestDelete(PendingDelete.AllConfigs) },
                onListViewClick = if (appBehavior != null) {
                    { isListViewSheetOpen = true }
                } else null,
                onCreateGroupClick = { folderDialog = FolderDialog.Create(emptyList()) },
                onExitClick = onExitClick,
                messages = panelMessages,
                only = only
            )
    }
    val updateBannerContent: @Composable () -> Unit = { UpdateAvailableBanner(onClick = onUpdateClick) }
    val freeStripContent: @Composable () -> Unit = {
                androidx.compose.animation.AnimatedVisibility(visible = state.freeServersBackground) {
                    FreeServersAutoStrip(
                        progress = state.freeServersProgress,
                        paused = state.freeServersPaused,
                        onPause = { viewModel.pauseFreeServersSearch() },
                        onResume = { viewModel.resumeFreeServersPaused() },
                        onCancel = { viewModel.cancelFreeServersLoad() }
                    )
                }
    }
    val navBarContent: @Composable () -> Unit = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        NavigationBarItem(
                            selected = true,
                            onClick = {},
                            icon = { Icon(Icons.Rounded.Bolt, contentDescription = null) },
                            label = { Text(s.navConnection) }
                        )
                        NavigationBarItem(
                            selected = false,
                            onClick = onAppSettingsClick,
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(s.navSettings) }
                        )
                    }
    }
    val startControls: @Composable () -> Unit = {
                val canAutoConnect = showAutoButton && locations.any { it.config?.isComplete() == true }
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    StartButton(
                        isActive = state.isVpnConnected,
                        isLoading = state.isVpnLoading,
                        requiresSetup = requiresSetup,
                        label = primaryActionLabel,
                        enabled = true,
                        onClick = {
                            if (needsVkLink) {
                                vkPromptOpen = true
                            } else if (requiresSetup) {
                                isAddSheetOpen = true
                            } else {
                                connectWithMode()
                            }
                        }
                    )
                    if (canAutoConnect) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = 100.dp)
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(enabled = !autoRunning) { autoConnectFastest() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (autoRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(
                                    text = s.autoButtonLabel,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
    }
        // The connect controls (timer + start button + optional extras) and the locations list are
        // built as LazyListScope blocks so the narrow (single-column, Android-like) and wide
        // (two-pane desktop) layouts share the exact same content.
        fun androidx.compose.foundation.lazy.LazyListScope.connectItems() {
            item(key = "connection-timer") {
                ConnectionTimer(
                    isConnected = state.isVpnConnected,
                    connectedSinceEpochMs = state.connectedSinceEpochMs,
                    onSecretTap = onUnlockExperimental,
                )
            }

            item(key = "start-button") {
                startControls()
            }

            if (state.isVpnConnected && appBehavior?.hideSessionButton != true) {
                item(key = "session-chip") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.FilledTonalButton(onClick = { isSessionSheetOpen = true }) {
                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.sessionTitle)
                        }
                    }
                }
            }

            extraConnectContent?.let { extra ->
                item(key = "extra-connect-content") { extra() }
            }
        }

        fun androidx.compose.foundation.lazy.LazyListScope.subscriptionsRefreshItem() {
            if (hasSubscriptions) {
                item(key = "subscriptions-refresh") {
                    SubscriptionsRefreshRow(text = s.refreshSubscriptions, onClick = { refreshSubscriptions() })
                }
            }

        }

        fun androidx.compose.foundation.lazy.LazyListScope.selectionBarItem() {
            if (selectionMode) {
                item(key = "selection-bar") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().imbaPanel(RoundedCornerShape(24.dp), 3.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { exitSelection() }) {
                                Icon(Icons.Outlined.Close, contentDescription = s.cancel)
                            }
                            Text(
                                text = s.selectedCount(selectedIds.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(start = 4.dp)
                            )
                            IconButton(
                                onClick = {
                                    // Resolve selected rows to folder member keys (whole subscription or
                                    // single custom location), de-duplicated, then pick a target folder.
                                    val keys = selectedIds.toList()
                                        .mapNotNull { id -> locations.firstOrNull { it.storageId == id } }
                                        .map { it.folderMemberKey() }
                                        .distinct()
                                    if (keys.isNotEmpty()) chooseFolderForMembers = keys
                                    exitSelection()
                                },
                                enabled = selectedIds.isNotEmpty()
                            ) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = s.moveToFolder)
                            }
                            IconButton(
                                onClick = {
                                    val ids = selectedIds.toList()
                                    if (ids.isNotEmpty()) requestDelete(PendingDelete.Subscription(ids))
                                    exitSelection()
                                },
                                enabled = selectedIds.isNotEmpty()
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

        }

        // Traffic "in real time": the subscription is re-read quietly (no VPN restart) every traffic_poll_s seconds from
        // config.json (default 60, at least 15), so the traffic strip of the subscription block grows as it is used.
        val pollToken by ImbaAuth.token.collectAsState()
        LaunchedEffect(pollToken, locationViewModel.hasLoadedLocations) {
            if (pollToken == null || !locationViewModel.hasLoadedLocations) return@LaunchedEffect
            while (true) {
                val everyMs = org.olcbox.app.remote.AppConfig.number("traffic_poll_s", 60.0).coerceAtLeast(15.0).toLong() * 1000L
                kotlinx.coroutines.delay(everyMs)
                val urls = locations.mapNotNull { it.subscriptionUrl?.trim()?.takeIf { u -> u.isNotEmpty() && u != FREE_SERVERS_URL } }.distinct()
                urls.forEach { url -> viewModel.refreshSubscription(url) { locationViewModel.loadLocations() } }
            }
        }

        // The account's servers are measured as soon as the list is ready and then every minute (there is no ping
        // button in the IMBA list), so every row always shows a fresh latency.
        LaunchedEffect(locationViewModel.hasLoadedLocations, locations.isNotEmpty()) {
            if (locationViewModel.hasLoadedLocations && locations.isNotEmpty()) {
                kotlinx.coroutines.delay(1_500)
                while (true) {
                    refreshHttpPings()
                    kotlinx.coroutines.delay(60_000)
                }
            }
        }

        fun androidx.compose.foundation.lazy.LazyListScope.serverListItems(hideAdd: Boolean = false, plainGroups: Boolean = false) {
            // The user's dragged order (with «Обход блокировок» ON the list puts the cities without WDTT last).
            val shownLocations = LocationOrder.apply(
                locations.filter { it.config?.engine != org.olcbox.app.data.model.EngineType.VkTurn }, userOrder
            )
            locationSelectorContent(
                hideAddCards = hideAdd,
                plainGroups = plainGroups,
                onShareSubscription = onShareSubscriptionRequested,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                onToggleSelect = { toggleSelected(it) },
                onStartSelection = { startSelection(it) },
                onRefreshClick = { targetIds ->
                    refreshHttpPings(targetIds)
                },
                onAutoPickClick = { targetIds -> autoConnectFastest(targetIds) },
                autoPickTarget = autoPickTarget,
                showGroupAutoPick = showGroupAutoPick,
                onAddSubscriptionClick = {
                    isAddSheetOpen = true
                },
                hasLoaded = locationViewModel.hasLoadedLocations,
                twoColumns = twoColumns,
                // the WDTT channels belong to the bypass switch: they stay out of every group (no empty «Свои локации»)
                locations = shownLocations,
                onReorder = { visible, dragged, target -> LocationOrder.move(visible, dragged, target) },
                // connected through a WDTT channel (hidden from the list): its city is the one marked
                selectedLocationId = locationViewModel.selectedLocationId?.let { cityByWdtt[it] ?: it },
                pingsState = pingsState,
                onLocationSelected = { id ->
                    if (bypassMode == BypassMode.ON) {
                        // «Обход блокировок» ON: a city means its WDTT channel
                        if (id !in wdttByCity) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    org.olcbox.app.remote.AppConfig.tr(isRu, "Для этого города нет режима обхода блокировок", "This city has no block bypass mode")
                                )
                            }
                        } else {
                            // a tap on a city connects to it (reconnects when something is already up)
                            locationViewModel.selectLocation(id) {
                                viewModel.loadCurrentConfig()
                                connectWithMode(reconnect = true)
                            }
                        }
                    } else {
                        val running = state.isVpnConnected || state.isVpnLoading
                        locationViewModel.selectLocation(id) {
                            viewModel.loadCurrentConfig()
                            if (running) viewModel.restartVpnIfRunning() else connectWithMode()
                        }
                    }
                },
                // The per-server settings screen (engines, DNS, routing...) is not for IMBA users: hidden unless
                // config.json turns "server_settings" on.
                onLocationSettingsClick = { id ->
                    if (org.olcbox.app.remote.AppConfig.flag("server_settings", false)) onOpenLocationSettings(id)
                },
                onAddLocationClick = {
                    if (org.olcbox.app.remote.AppConfig.flag("server_settings", false)) onAddLocation()
                },
                onDeleteSubscription = { ids ->
                    requestDelete(PendingDelete.Subscription(ids))
                },
                onRenameSubscription = { url, name -> locationViewModel.renameSubscription(url, name) },
                onToggleFreeServerPinned = { id, pinned -> locationViewModel.setLocationPinned(id, pinned) },
                freeSearchRemaining = state.freeServersResumable,
                onContinueFreeSearch = {
                    viewModel.loadFreeServers(
                        parallelism = pingParallelism,
                        limit = freeServersLimit,
                        resume = true,
                        onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                    )
                },
                onChangeSubscriptionUrl = { oldUrl, newUrl, oldKey ->
                    locationViewModel.changeSubscriptionUrl(oldUrl, newUrl) { changed ->
                        if (changed) {
                            // The group key is `name|url`: it ends with the URL, so only that tail moves.
                            val newKey = oldKey.removeSuffix(oldUrl.trim()) + newUrl.trim()
                            onSubscriptionKeyChanged(oldKey, newKey)
                            refreshOneSubscription(newUrl.trim())
                        } else {
                            scope.launch { snackbarHostState.showSnackbar(s.subscriptionLinkRejected) }
                        }
                    }
                },
                onSetSubscriptionCascade = { url, link ->
                    locationViewModel.setSubscriptionCascade(url, link) { ok ->
                        if (ok) viewModel.restartVpnIfRunning()
                        else scope.launch { snackbarHostState.showSnackbar(s.subscriptionCascadeRejected) }
                    }
                },
                onSetSubscriptionAutoUpdate = { url, enabled ->
                    locationViewModel.setSubscriptionAutoUpdate(url, enabled)
                },
                onRefreshSubscription = { url ->
                    refreshOneSubscription(url)
                },
                collapsedGroups = collapsedGroups,
                pinnedGroups = pinnedGroups,
                pingSortedGroups = pingSortedGroups,
                pingSortDescendingGroups = pingSortDescendingGroups,
                pinnedCustomLocations = pinnedCustomLocations,
                customLocationsPingSorted = customLocationsPingSorted,
                customLocationsPingSortDescending = customLocationsPingSortDescending,
                onToggleGroupCollapsed = onToggleGroupCollapsed,
                onToggleGroupPinned = onToggleGroupPinned,
                onToggleGroupPingSort = onToggleGroupPingSort,
                onToggleCustomLocationPinned = onToggleCustomLocationPinned,
                onToggleCustomLocationsPingSort = onToggleCustomLocationsPingSort,
                customGroups = customGroups,
                onToggleFolderCollapsed = onToggleFolderCollapsed,
                onToggleFolderPinned = onToggleFolderPinned,
                onRenameFolder = { folder -> folderDialog = FolderDialog.Rename(folder.id, folder.name) },
                onDeleteFolder = { id -> pendingFolderDelete = id },
                onRequestMoveToFolder = { keys -> chooseFolderForMembers = keys }
            )

        }

        fun androidx.compose.foundation.lazy.LazyListScope.locationItems() {
            subscriptionsRefreshItem()
            selectionBarItem()
            serverListItems()
            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

    // ---- Server-driven UI: the layout comes from JSON (downloaded copy, else bundled); the logic stays here. ----
    var sduiScreen by remember { mutableStateOf<SduiScreen?>(null) }
    var loginCodeOpen by remember { mutableStateOf(false) }
    val sduiForm = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val authToken by ImbaAuth.token.collectAsState()
    val authProfile by ImbaAuth.profile.collectAsState()
    val accountVersion by ImbaAuth.version.collectAsState()
    // One account = one subscription. With a signed-in account whose subscription links are known, any OTHER
    // subscription (another account's, an old one) is removed. Nothing is removed while signed out (a lost token must
    // not wipe the servers), the free-servers list is never touched, and the WDTT channels stay with the bypass switch.
    // If the account's own subscription is missing (deleted, URL changed), it is imported again once.
    val sduiPrefs = org.olcbox.app.ui.sdui.LocalSduiPrefs.current
    val accountSubs by ImbaAuth.accountSubs.collectAsState()
    var reimported by remember { mutableStateOf(false) }
    LaunchedEffect(authToken, accountSubs, locations.size, locationViewModel.hasLoadedLocations) {
        if (!locationViewModel.hasLoadedLocations || authToken == null || accountSubs.isEmpty()) return@LaunchedEffect
        fun norm(u: String?) = u?.trim()?.trimEnd('/')?.lowercase()
        val stray = locations.filter { l ->
            val url = norm(l.subscriptionUrl)
            l.config?.engine != org.olcbox.app.data.model.EngineType.VkTurn && !url.isNullOrBlank() &&
                url != norm(org.olcbox.app.ui.features.home.FREE_SERVERS_URL) && url !in accountSubs
        }.map { it.storageId }
        if (stray.isNotEmpty()) locationViewModel.deleteLocations(stray) { viewModel.loadCurrentConfig() }
        val hasOwn = locations.any { norm(it.subscriptionUrl) in accountSubs }
        if (!hasOwn && !reimported) { reimported = true; ImbaAuth.reimport() }
    }
    // signing out drops the account's personal WDTT channels (they carry its passwords)
    LaunchedEffect(authToken, locationViewModel.hasLoadedLocations) {
        if (authToken != null || !locationViewModel.hasLoadedLocations) return@LaunchedEffect
        val wdtt = locations.filter { it.config?.engine == org.olcbox.app.data.model.EngineType.VkTurn }.map { it.storageId }
        if (wdtt.isNotEmpty()) locationViewModel.deleteLocations(wdtt) { viewModel.loadCurrentConfig() }
    }
    LaunchedEffect(Unit) {
        ImbaAuth.start()
        launch {
            ImbaAuth.imports.collect { link ->
                onImportTextRequested(
                    link,
                    { scope.launch { snackbarHostState.showSnackbar(s.importedFromClipboard) } },
                    { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                )
            }
        }
        ImbaAuth.notices.collect { snackbarHostState.showSnackbar(it) }
    }
    LaunchedEffect(Unit) {
        sduiScreen = SduiRemote.current("home")
        SduiRemote.refresh("home")
        SduiRemote.current("home")?.let { if (it != sduiScreen) sduiScreen = it }
    }
    val sduiDensity = androidx.compose.ui.platform.LocalDensity.current
    val sduiEnv = SduiEnv(
        platform = LocalSduiPlatform.current.ifEmpty { if (wideLayout) "desktop" else "mobile" },
        os = LocalSduiOs.current,
        dark = MaterialTheme.colorScheme.background.luminance() < 0.5f,
        loggedIn = authToken != null,
        hasSubscription = hasSubscriptions,
        connected = state.isVpnConnected,
        lang = LocalizationState.effective.id,
        widthDp = with(sduiDensity) { windowInfo.containerSize.width.toDp().value.toInt() },
        wide = wideLayout,
    )
    val sduiUriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val sduiClipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val connectionStatusText = when {
        state.isVpnConnected -> s.notifConnected
        state.isVpnLoading -> s.notifConnecting
        else -> s.widgetDisconnected
    }
    val sduiExtraActions = LocalSduiActions.current
    val sduiHost = SduiHost(
        env = sduiEnv,
        widgets = buildMap<String, SduiWidget> {
            put("app_bar", SduiWidget { n ->
                appBarContent(n.options?.get("hide_add") == "true", n.options?.get("bell") == "inbox", null)
            })
            // header parts for a header laid out in JSON
            put("logo", SduiWidget { appBarContent(true, true, "logo") })
            put("bell", SduiWidget { appBarContent(true, true, "bell") })
            put("overflow_menu", SduiWidget { appBarContent(true, true, "menu") })
            put("inbox", SduiWidget { InboxPanel(token = authToken, notices = panelMessages, onLogin = { sduiOverlay = "login" }, userName = authProfile["me_name"]?.takeIf { it.isNotBlank() } ?: authProfile["me_email"]) })
            put("update_banner", SduiWidget(visible = { updateAvailable }) { updateBannerContent() })
            put("free_servers_strip", SduiWidget { freeStripContent() })
            put("nav_bar", SduiWidget(visible = { showAppSettingsButton }) { navBarContent() })
            put("connection_timer", SduiWidget { n ->
                ConnectionTimer(
                    isConnected = state.isVpnConnected,
                    connectedSinceEpochMs = state.connectedSinceEpochMs,
                    onSecretTap = onUnlockExperimental,
                    options = n.options.orEmpty(),
                )
            })
            put("connect_button", SduiWidget { startControls() })
            // like a phone's status bar: live speed while connected, traffic used / available of the subscription
            put("traffic_status", SduiWidget {
                val speed = org.olcbox.app.ui.features.locations.components.LocalConnectedSpeed.current
                val sub = locations.firstNotNullOfOrNull { it.metadata?.subscription }
                val used = sub?.used?.takeIf { it.isNotBlank() }
                val total = sub?.available?.takeIf { it.isNotBlank() }
                Column(horizontalAlignment = Alignment.End) {
                    if (speed != null) {
                        Text(
                            "↓ ${org.olcbox.app.ui.features.locations.components.formatSpeedRate(speed.downBytesPerSec)}  ↑ ${org.olcbox.app.ui.features.locations.components.formatSpeedRate(speed.upBytesPerSec)}",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (used != null || total != null) {
                        Text("${used ?: "0"} / ${total ?: "∞"}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            })
            put("bypass_switch", SduiWidget { BypassSwitch(bypassMode) { BypassMode.set(it) } })
            put("session_chip", SduiWidget(visible = { state.isVpnConnected && appBehavior?.hideSessionButton != true }) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.FilledTonalButton(onClick = { isSessionSheetOpen = true }) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.sessionTitle)
                    }
                }
            })
            put("mode_switch", SduiWidget(visible = { extraConnectContent != null }) { extraConnectContent?.invoke() })
            put("connection_status", SduiWidget {
                Text(
                    text = connectionStatusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.isVpnConnected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
            })
        },
        lazyWidgets = buildMap<String, androidx.compose.foundation.lazy.LazyListScope.(SduiNode) -> Unit> {
            put("subscriptions_refresh") { subscriptionsRefreshItem() }
            put("selection_bar") { selectionBarItem() }
            put("server_list") { n ->
                val opt = n.options?.get("hide_add")
                serverListItems(hideAdd = opt == "always" || (opt == "logged_in" && authToken != null), plainGroups = n.options?.get("plain_groups") == "1")
            }
        },
        data = run {
            val vkExpiry = org.olcbox.app.ui.sdui.LocalVkCookieExpiryMs.current
            val nowMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
            val vkActive = vkExpiry > 0 && vkExpiry > nowMs
            val vkDate = if (vkExpiry > 0) {
                val inst = kotlinx.datetime.Instant.fromEpochMilliseconds(vkExpiry)
                val ld = inst.toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
                "${ld.dayOfMonth.toString().padStart(2, '0')}.${ld.monthNumber.toString().padStart(2, '0')}.${ld.year}"
            } else ""
            val okExpiry = org.olcbox.app.ui.sdui.LocalOkCookieExpiryMs.current
            val radioNow by org.olcbox.app.ui.sdui.RadioBridge.now.collectAsState()
            val okDate = if (okExpiry > 0) {
                val ld = kotlinx.datetime.Instant.fromEpochMilliseconds(okExpiry).toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
                "${ld.dayOfMonth.toString().padStart(2, '0')}.${ld.monthNumber.toString().padStart(2, '0')}.${ld.year}"
            } else ""
            mapOf("vpn_connected" to (if (state.isVpnConnected) "1" else "0"), "connection_status" to connectionStatusText, "servers_count" to locations.size.toString(), "_v" to accountVersion.toString(),
            "panel_notice" to (panelMessages.firstOrNull()?.second?.replace(Regex("\\s+"), " ")?.trim() ?: ""),
            "tab_bg_vpn" to (if (sduiOverlay == null) "#FFD731" else ""),
            "tab_bg_esim" to (if (sduiOverlay == "esim") "#FFD731" else ""),
            "tab_bg_card" to (if (sduiOverlay == "card") "#FFD731" else ""),
            "vk_cookie_active" to (if (vkActive) "1" else "0"),
            "vk_cookie_expiry_date" to vkDate,
            "ok_cookie_active" to (if (okExpiry > nowMs) "1" else "0"),
            "ok_cookie_expiry_date" to okDate,
            // the radio over the app (macOS): {{radio_available}}, {{radio_playing}}, {{radio_track}}
            "radio_available" to (if (org.olcbox.app.ui.sdui.RadioBridge.open != null) "1" else "0"),
            "radio_playing" to (if (radioNow?.playing == true) "1" else "0"),
            "radio_track" to (radioNow?.let { r -> listOf(r.artist, r.title).filter { it.isNotBlank() }.joinToString(" — ") } ?: "")) + authProfile
        },
        scrollState = scrollState,
        uriHandler = sduiUriHandler,
        form = sduiForm,
        scope = scope,
        onAction = { a ->
            when (a.name) {
                "connect_toggle" -> {
                    if (needsVkLink) vkPromptOpen = true
                    else if (requiresSetup) isAddSheetOpen = true
                    else connectWithMode()
                }
                "auto_connect" -> autoConnectFastest()
                "open_add_sheet" -> isAddSheetOpen = true
                "open_settings" -> onAppSettingsClick()
                // one flat settings screen in JSON: language (url = ru | en | system) and theme (url = light | dark)
                "set_language" -> sduiPrefs.setLanguage(org.olcbox.app.ui.i18n.AppLanguage.fromId(a.url))
                "set_theme" -> sduiPrefs.setLightTheme(a.url != "dark")
                "open_logs" -> isLogsSheetOpen = true
                "refresh_subscriptions" -> refreshSubscriptions()
                "ping_servers" -> refreshHttpPings()
                "open_session" -> if (state.isVpnConnected) isSessionSheetOpen = true
                "copy_config" -> onCopyConfigRequested()
                "exit" -> onExitClick?.invoke()
                "paste_clipboard" -> onImportFromClipboardRequested(
                    { scope.launch { snackbarHostState.showSnackbar(s.importedFromClipboard) } },
                    { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                )
                "copy" -> {
                    sduiClipboard.setText(androidx.compose.ui.text.AnnotatedString(a.text.orEmpty()))
                    scope.launch { snackbarHostState.showSnackbar(if (org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian) "Скопировано" else "Copied") }
                }
                "login" -> sduiUriHandler.openUri(ImbaAuth.loginUrl(a.url))
                "login_code" -> loginCodeOpen = true
                "logout" -> ImbaAuth.logout()
                "open_screen" -> {
                    sduiOverlay?.let { if (it != a.screen) overlayStack.add(it) }
                    sduiOverlay = a.screen
                }
                "back" -> sduiOverlay = overlayStack.removeLastOrNull()
                "switch_screen" -> { overlayStack.clear(); sduiOverlay = a.screen }
                "home" -> { overlayStack.clear(); sduiOverlay = null }
                else -> if (!sduiExtraActions(a) && a.name == "open_cabinet") {
                    val path = a.url?.takeIf { it.startsWith("/") } ?: "/dashboard"
                    sduiUriHandler.openUri(org.olcbox.app.remote.AppConfig.link("site", "https://www.imba.run").trimEnd('/') + path)
                }
            }
            Unit
        },
        sources = mapOf(
            // the account's subscriptions with every value formatted: the subscription block is a JSON template over this list
            "subscriptions" to {
                subscriptionRows(
                    locations,
                    authProfile["me_plan_name"].orEmpty(),
                    org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian,
                )
            },
        ),
    )
    val sdui = sduiScreen
    val signInScreens = setOfNotNull(sdui?.gate?.screen, "login", "register") + (sdui?.gate?.authScreens ?: emptyList())
    val overlayIsSignIn = sduiOverlay != null && sduiOverlay in signInScreens

    // Start-up flow from JSON (`gate`): splash -> sign-in -> (after sign-in) cabinet -> home. Applied once per launch.
    var gateApplied by remember { mutableStateOf(false) }
    LaunchedEffect(sduiScreen) {
        val g = sduiScreen?.gate
        if (g != null && !gateApplied) {
            gateApplied = true
            if (g.screen.isNotBlank() && g.cond.matches(sduiEnv)) sduiOverlay = g.screen
        }
    }
    // Signed out (the button, or the server dropped the session): screens that need an account give way to the sign-in
    LaunchedEffect(authToken) {
        if (authToken == null) {
            val g = sduiScreen?.gate
            val signInScreens = setOfNotNull(g?.screen, "login", "register") + (g?.authScreens ?: emptyList())
            val current = sduiOverlay
            if (current != null && current !in signInScreens) {
                overlayStack.clear()
                sduiOverlay = if (g != null && g.screen.isNotBlank() && g.cond.matches(sduiEnv)) g.screen else null
            } else if (current == null && gateApplied && g != null && g.screen.isNotBlank() && g.cond.matches(sduiEnv)) {
                sduiOverlay = g.screen          // back on the home screen after signing out: the sign-in comes first again
            }
        }
    }
    LaunchedEffect(authToken) {
        val g = sduiScreen?.gate
        val next = g?.afterLogin
        if (authToken != null) sduiForm.remove("password")
        if (authToken != null && next != null && (sduiOverlay == g.screen || sduiOverlay in g.authScreens)) {
            overlayStack.clear()
            sduiOverlay = next
        } else if (authToken != null && sduiOverlay != null && sduiOverlay in signInScreens) {
            // No `after_login` screen in the template: the sign-in screen used to stay on top of a signed-in
            // account (the toast said «Вы вошли», the window still showed the login form). Back to home.
            overlayStack.clear()
            sduiOverlay = null
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        topBar = {
            // the header stays on every screen except sign-in / sign-up, which carry their own (the site's) header
            if (overlayIsSignIn) Unit else if (sdui != null) Column { SduiNodes(sdui.top, sduiHost) } else appBarContent(false, false, null)
        },
        bottomBar = {
            Column {
                if (overlayIsSignIn) {
                    // sign-in / sign-up cover the whole window: no bars
                } else if (sdui != null) {
                    SduiNodes(sdui.bottom, sduiHost)
                } else {
                    if (updateAvailable) updateBannerContent()
                    freeStripContent()
                    if (showAppSettingsButton) navBarContent()
                }
            }
        }
    ) { innerPadding ->
        androidx.compose.runtime.CompositionLocalProvider(
            org.olcbox.app.ui.features.locations.components.LocalPingControls provides pingControls
        ) {
        if (sdui != null) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) { SduiNodes(sdui.body, sduiHost) }
        } else if (wideLayout) {
            // Desktop: the connect controls sit centred in a left pane with a status line under the
            // button, the server list fills the right pane (capped so rows don't stretch on 4K).
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                ) {
                    connectItems()
                    item(key = "connection-status") {
                        Text(
                            text = when {
                                state.isVpnConnected -> s.notifConnected
                                state.isVpnLoading -> s.notifConnecting
                                else -> s.widgetDisconnected
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.isVpnConnected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box(
                    modifier = Modifier.weight(1.15f).fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = scrollState,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxHeight()
                            .padding(start = 8.dp, end = 24.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        locationItems()
                    }
                }
            }
        } else {
            LazyColumn(
                state = scrollState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                // contentPadding, not modifier padding: the latter clipped the list 8dp short of the bars,
                // leaving a dead strip where cards were cut off.
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                connectItems()
                locationItems()
            }
        }
        }

        sduiOverlay?.let { name ->
            Box(if (overlayIsSignIn) Modifier else Modifier.padding(innerPadding)) { SduiOverlayScreen(name, sduiHost) }
        }

        if (loginCodeOpen) {
            var code by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { loginCodeOpen = false },
                title = { Text(org.olcbox.app.remote.AppConfig.tr((org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian), "Код из бота", "Code from the bot")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(org.olcbox.app.remote.AppConfig.tr((org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian), "Отправьте команду /app боту @imba_run_bot и введите 8 цифр кода.", "Send /app to @imba_run_bot and enter the 8-digit code."), style = MaterialTheme.typography.bodySmall)
                        org.olcbox.app.ui.sdui.ImbaTextField(
                            value = code,
                            onValueChange = { code = it.filter { c -> c.isDigit() }.take(8) },
                            label = org.olcbox.app.remote.AppConfig.tr((org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian), "8 цифр", "8 digits"),
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        )
                    }
                },
                confirmButton = {
                    TextButton(enabled = code.length == 8, onClick = {
                        loginCodeOpen = false
                        ImbaAuth.loginWithCode(code)
                    }) { Text(org.olcbox.app.remote.AppConfig.tr((org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian), "Войти", "Sign in")) }
                },
                dismissButton = { TextButton(onClick = { loginCodeOpen = false }) { Text(s.cancel) } }
            )
        }

        if (isLogsSheetOpen) {
            val logs by viewModel.logs.collectAsState()

            LogsSheet(
                logs = logs,
                onSaveClick = {
                    onSaveLogsRequested(
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        },
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onShareClick = {
                    viewModel.onShareLogs(
                        onShared = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        },
                        onError = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onDismiss = {
                    isLogsSheetOpen = false
                }
            )
        }

        if (isSessionSheetOpen) {
            SessionSheet(proxy = { viewModel.tunnelProxy() }, onDismiss = { isSessionSheetOpen = false })
        }

        if (isListViewSheetOpen && appBehavior != null) {
            ListViewSheet(
                settings = appBehavior,
                onChanged = onAppBehaviorChanged,
                onDismiss = { isListViewSheetOpen = false }
            )
        }

        if (isAddSheetOpen) {
            AddConfigurationSheet(
                canScanQr = canScanQr,
                onDismiss = {
                    isAddSheetOpen = false
                },
                onScanQrClick = {
                    isAddSheetOpen = false
                    onScanQrRequested()
                },
                onImportText = { text ->
                    isAddSheetOpen = false
                    onImportTextRequested(
                        text,
                        {
                            scope.launch {
                                snackbarHostState.showSnackbar(s.importedFromClipboard)
                            }
                        },
                        { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onImportFileClick = {
                    isAddSheetOpen = false
                    onImportFileRequested()
                },
                onStartFreeServers = { limit ->
                    isAddSheetOpen = false
                    viewModel.loadFreeServers(
                        parallelism = pingParallelism,
                        limit = limit,
                        onError = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                },
                onCreateManual = { engine, wireguard ->
                    isAddSheetOpen = false
                    onAddLocationOfType(engine, wireguard)
                },
                onCreateTurnable = {
                    isAddSheetOpen = false
                    onAddTurnableLocation()
                },
                onCreateVless = {
                    isAddSheetOpen = false
                    onAddVlessLocation()
                },
                freeServersSettings = appBehavior,
                onFreeServersSettingsChanged = onAppBehaviorChanged
            )
        }

        if (state.isFreeServersLoading) {
            AlertDialog(
                onDismissRequest = {},
                properties = androidx.compose.ui.window.DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = false),
                // The two everyday actions on the right: fold the search into the strip under the list, or
                // stop it and keep what it has found so far (a pass over a long list takes hours).
                confirmButton = {
                    Row {
                        // Closes the dialog; the strip under the toolbar keeps the progress and the result is saved silently.
                        TextButton(onClick = { viewModel.sendFreeServersToBackground() }) {
                            Text(s.freeServersToBackground)
                        }
                        TextButton(onClick = {
                            viewModel.stopFreeServersSearch {
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        s.freeServersNothingYet,
                                        actionLabel = s.freeServersContinue
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        viewModel.loadFreeServers(
                                            parallelism = pingParallelism,
                                            limit = freeServersLimit,
                                            resume = true,
                                            onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                                        )
                                    }
                                }
                            }
                        }) {
                            Text(s.freeServersStopKeep)
                        }
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            if (state.freeServersPaused) viewModel.resumeFreeServersPaused() else viewModel.pauseFreeServersSearch()
                        }) {
                            Text(if (state.freeServersPaused) s.pingResume else s.pingPause)
                        }
                        TextButton(onClick = { viewModel.cancelFreeServersLoad() }) {
                            Text(s.cancel)
                        }
                    }
                },
                title = { Text(s.freeServers) },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (state.freeServersPaused) Spacer(Modifier.size(36.dp)) else PingDot()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (state.freeServersPaused) s.freeServers + " · " + s.pingPausedLabel else s.freeServersLoading,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    s.freeServersWaitNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        state.freeServersProgress?.let { prog ->
                            if (prog.total > 0) {
                                LinearProgressIndicator(
                                    progress = { (prog.checked.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp)
                                )
                                Text(
                                    s.freeServersProgressText(prog.checked, prog.total, prog.found) +
                                        (prog.etaSeconds?.takeIf { !state.freeServersPaused }?.let { " · " + s.etaLeft(it) } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            )
        }

        state.availableFreeServers?.let { freeServers ->
            FreeServersSheet(
                servers = freeServers,
                onDismiss = { viewModel.dismissFreeServersSheet() },
                remaining = state.freeServersResumable,
                onContinue = {
                    viewModel.loadFreeServers(
                        parallelism = pingParallelism,
                        limit = freeServersLimit,
                        resume = true,
                        onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                    )
                },
                onAddSelected = { selected, warpIds ->
                    viewModel.saveSelectedFreeServers(
                        selectedServers = selected,
                        warpIds = warpIds,
                        onComplete = { count ->
                            scope.launch {
                                snackbarHostState.showSnackbar(s.freeServersImported(count, freeServers.size))
                            }
                        },
                        onError = { message ->
                            scope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }
            )
        }

        pendingDelete?.let { request ->
            val (title, message) = when (request) {
                is PendingDelete.Subscription -> s.deleteSubscriptionTitle to
                    s.deleteSubscriptionMessage(request.ids.size)
                PendingDelete.AllSubscriptions -> s.deleteAllSubscriptionsTitle to
                    s.deleteAllSubscriptionsMessage
                PendingDelete.AllConfigs -> s.deleteAllConfigsTitle to
                    s.deleteAllConfigsMessage
                PendingDelete.Unreachable -> s.deleteUnreachableTitle to
                    s.deleteUnreachableMessage
                PendingDelete.Duplicates -> s.deleteDuplicatesTitle to
                    s.deleteDuplicatesMessage
            }
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(title) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = {
                        executeDelete(request)
                        pendingDelete = null
                    }) {
                        Text(s.delete, color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text(s.cancel) }
                }
            )
        }

        // Create / rename folder: a single text field dialog.
        folderDialog?.let { dialog ->
            var name by remember(dialog) { mutableStateOf(dialog.initialName) }
            AlertDialog(
                onDismissRequest = { folderDialog = null },
                title = { Text(if (dialog is FolderDialog.Rename) s.folderRename else s.newFolderTitle) },
                text = {
                    ImbaOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(s.folderNameHint) }
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = {
                            val trimmed = name.trim()
                            when (dialog) {
                                is FolderDialog.Rename -> onRenameFolder(dialog.id, trimmed)
                                is FolderDialog.Create -> onCreateFolder(trimmed, dialog.memberKeys)
                            }
                            folderDialog = null
                        }
                    ) { Text(if (dialog is FolderDialog.Rename) s.folderSave else s.folderCreate) }
                },
                dismissButton = {
                    TextButton(onClick = { folderDialog = null }) { Text(s.cancel) }
                }
            )
        }

        // "Choose a folder" for the selected items: pick an existing folder or create a new one.
        chooseFolderForMembers?.let { memberKeys ->
            AlertDialog(
                onDismissRequest = { chooseFolderForMembers = null },
                title = { Text(s.chooseFolderTitle) },
                text = {
                    Column {
                        TextButton(onClick = {
                            folderDialog = FolderDialog.Create(memberKeys)
                            chooseFolderForMembers = null
                        }) { Text(s.newFolderOption) }
                        customGroups.forEach { folder ->
                            TextButton(onClick = {
                                onAddToFolder(folder.id, memberKeys)
                                chooseFolderForMembers = null
                            }) { Text(folder.name) }
                        }
                        // Pull the items out of every folder (back to the main list).
                        if (customGroups.isNotEmpty()) {
                            TextButton(onClick = {
                                onRemoveFromFolder(memberKeys)
                                chooseFolderForMembers = null
                            }) { Text(s.removeFromFolder, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { chooseFolderForMembers = null }) { Text(s.cancel) }
                }
            )
        }

        // Delete folder confirmation.
        pendingFolderDelete?.let { id ->
            AlertDialog(
                onDismissRequest = { pendingFolderDelete = null },
                title = { Text(s.folderDeleteTitle) },
                text = { Text(s.folderDeleteMessage) },
                confirmButton = {
                    TextButton(onClick = {
                        onDeleteFolder(id)
                        pendingFolderDelete = null
                    }) { Text(s.delete, color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingFolderDelete = null }) { Text(s.cancel) }
                }
            )
        }
    }
}

private sealed interface FolderDialog {
    val initialName: String
    data class Create(val memberKeys: List<String>) : FolderDialog {
        override val initialName: String get() = ""
    }
    data class Rename(val id: String, val name: String) : FolderDialog {
        override val initialName: String get() = name
    }
}

private sealed interface PendingDelete {
    data class Subscription(val ids: List<String>) : PendingDelete
    data object AllSubscriptions : PendingDelete
    data object AllConfigs : PendingDelete
    data object Unreachable : PendingDelete
    data object Duplicates : PendingDelete
}

/** Sonar-style "ping": a steady dot with a ring that swells and fades, instead of a spinner. */
@Composable
private fun PingDot(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val color = MaterialTheme.colorScheme.primary
    val t = rememberInfiniteTransition(label = "ping")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "ring")
    val pulse by t.animateFloat(0.75f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size)
                .graphicsLayer { scaleX = 0.3f + 0.7f * ring; scaleY = 0.3f + 0.7f * ring; alpha = 1f - ring }
                .background(color.copy(alpha = 0.5f), CircleShape)
        )
        Box(
            Modifier.size(size * 0.39f)
                .graphicsLayer { scaleX = pulse; scaleY = pulse }
                .background(color, CircleShape)
        )
    }
}

/**
 * Strip above the navigation bar (next to the update banner) while the free servers auto-update: a ping dot,
 * "Free servers · ~8 min left" over "Tested: 120 of 500 (working: 0)", a progress line, pause/resume and stop.
 */
@Composable
private fun FreeServersAutoStrip(
    progress: FreeServersProgress?,
    paused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val s = org.olcbox.app.ui.i18n.LocalStrings.current
    val tail = when {
        paused -> s.pingPausedLabel
        progress?.etaSeconds != null -> s.etaLeft(progress.etaSeconds)
        else -> null
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!paused) PingDot(size = 18.dp) else Spacer(Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.freeServers + (tail?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    progress?.let {
                        Text(
                            text = s.freeServersProgressText(it.checked, it.total, it.found),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = if (paused) onResume else onPause, modifier = Modifier.size(40.dp)) {
                    Icon(
                        if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        contentDescription = if (paused) s.pingResume else s.pingPause,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = s.cancel, modifier = Modifier.size(20.dp))
                }
            }
            if (progress != null && progress.total > 0) {
                LinearProgressIndicator(
                    progress = { (progress.checked.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }
        }
    }
}

@Composable
private fun UpdateAvailableBanner(onClick: () -> Unit) {
    val s = org.olcbox.app.ui.i18n.LocalStrings.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = colors.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = s.updateBannerTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            // Inverted container colours: a text button tinted `primary` vanished on a
            // dynamic-colour primaryContainer (same hue), leaving the banner without an action.
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.onPrimaryContainer,
                    contentColor = colors.primaryContainer
                )
            ) {
                Text(text = s.updateBannerAction, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
private fun ConnectionTimer(
    isConnected: Boolean,
    connectedSinceEpochMs: Long = 0L,
    onSecretTap: () -> Unit = {},
    // from the JSON node: style "flip" (default, hours:minutes; seconds = "true" adds them; scale, default 0.75) | "plain"; card / ink / shadow colors;
    // fx = a seasonal Lottie from imba.run/lottie/<fx>.json drawn over the timer, fx_loop = "false" plays once
    options: Map<String, String> = emptyMap(),
) {
    var elapsed by remember { mutableStateOf(0L) }
    // Derive the elapsed time from the REAL connection start (persisted in the VPN service, not a
    // UI-local clock), so closing and reopening the app no longer resets the timer to 0.
    LaunchedEffect(isConnected, connectedSinceEpochMs) {
        if (isConnected && connectedSinceEpochMs > 0L) {
            while (true) {
                val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                elapsed = ((now - connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                delay(1000)
            }
        } else {
            elapsed = 0L
        }
    }
    val hours = elapsed / 3600
    val minutes = (elapsed % 3600) / 60
    val seconds = elapsed % 60
    val time = "${hours.pad()}:${minutes.pad()}:${seconds.pad()}"

    var taps by remember { mutableStateOf(0) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // «Подключено» while the button is green, «Отключено» while it is yellow (instead of «Время подключения»)
        val ru = org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian
        Text(
            text = if (isConnected) org.olcbox.app.remote.AppConfig.tr(ru, "Подключено", "Connected")
                   else org.olcbox.app.remote.AppConfig.tr(ru, "Отключено", "Disconnected"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        // Tap the timer 5× to unlock Experimental settings (Android dev-options style).
        val secretTap = Modifier.clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() }
        ) {
            taps++
            if (taps >= 5) {
                taps = 0
                onSecretTap()
            }
        }
        Box(contentAlignment = Alignment.Center) {
            if (options["style"] == "plain") {
                Text(
                    text = time,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp,
                    modifier = secretTap
                )
            } else {
                val colors = FlipColors(
                    card = org.olcbox.app.ui.sdui.sduiColor(options["card"]) ?: androidx.compose.ui.graphics.Color.White,
                    ink = org.olcbox.app.ui.sdui.sduiColor(options["ink"]) ?: androidx.compose.ui.graphics.Color.Black,
                    shadow = org.olcbox.app.ui.sdui.sduiColor(options["shadow"]) ?: androidx.compose.ui.graphics.Color.Black,
                )
                FlipTimer(if (options["seconds"] == "true") time else time.substringBeforeLast(':'), colors, secretTap.padding(top = 6.dp),
                    scale = options["scale"]?.toFloatOrNull()?.coerceIn(0.4f, 2f) ?: 0.75f)
            }
            options["fx"]?.takeIf { it.isNotBlank() }?.let { fx ->
                org.olcbox.app.ui.sdui.SduiLottieView(fx, options["fx_loop"] != "false", Modifier.matchParentSize())
            }
        }
    }
}

private fun Long.pad(): String = this.toString().padStart(2, '0')

@Composable
private fun SubscriptionsRefreshRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
    }
}
