package com.example.stationops.ui.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.stationops.data.model.Station
import com.example.stationops.ui.components.ConfirmDialog
import com.example.stationops.ui.components.ErrorSnackbarEffect
import com.example.stationops.ui.components.ListSkeleton
import com.example.stationops.ui.components.NameInputDialog
import com.example.stationops.ui.components.StationActions
import com.example.stationops.ui.components.StationCard
import com.example.stationops.ui.groups.GroupListContent
import com.example.stationops.ui.groups.GroupViewModel
import com.example.stationops.ui.station_detail.EmptyStateView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    isAdmin: Boolean,
    onStationClick: (String, String) -> Unit,
    onGroupClick: (String, String) -> Unit = { _, _ -> },
    onLogout: () -> Unit
) {
    val isRefreshing by viewModel.isRefreshing
    val isInitialLoad by viewModel.isInitialLoad
    val currentFilter by viewModel.stationFilter
    val searchQuery by viewModel.searchQuery
    val errorMessage by viewModel.errorMessage

    var showAddDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var stationToDelete by remember { mutableStateOf<Station?>(null) }
    var stationToRename by remember { mutableStateOf<Station?>(null) }
    var showFilterMenu by remember { mutableStateOf(false) }

    // Saveable so the selected tab survives opening a group/station and coming back.
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val adminTabs = remember { listOf("Stations", "Groups") }

    val groupViewModel: GroupViewModel = viewModel()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // A pinned bar only changes colour while scrolling. The previous collapsing LargeTopAppBar
    // changed height every frame, forcing the tabs, search field and list to re-layout.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    LaunchedEffect(Unit) {
        // First visit shows a skeleton; coming back from a station refreshes silently so
        // renames made on the detail screen show up.
        viewModel.loadStations(isAdmin)
    }

    ErrorSnackbarEffect(errorMessage, snackbarHostState) { viewModel.clearError() }

    val onToggle: (Station) -> Unit = { station ->
        viewModel.toggleStation(station)
        scope.showUndoSnackbar(
            snackbarHostState,
            message = if (station.isUploadEnabled) "Uploads locked for ${station.name}"
            else "Uploads enabled for ${station.name}"
        ) {
            viewModel.toggleStation(station.copy(isUploadEnabled = !station.isUploadEnabled))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isAdmin) "Admin Dashboard" else "Stations",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                actions = {
                    if (isAdmin && selectedTab == 0) {
                        Box {
                            IconButton(onClick = { showFilterMenu = true }) {
                                Icon(Icons.Default.FilterList, contentDescription = "Filter Stations")
                            }
                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false }
                            ) {
                                StationFilter.entries.forEach { filter ->
                                    DropdownMenuItem(
                                        text = { Text(filter.label) },
                                        onClick = {
                                            viewModel.setFilter(filter)
                                            showFilterMenu = false
                                        },
                                        leadingIcon = {
                                            RadioButton(
                                                selected = currentFilter == filter,
                                                onClick = null
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showAddDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Add Station")
                        }
                    }
                    IconButton(onClick = { showLogoutDialog = true }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Logout")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (isAdmin) {
                TabRow(selectedTabIndex = selectedTab) {
                    adminTabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title) }
                        )
                    }
                }
            }

            if (!isAdmin || selectedTab == 0) {
                StationSearchBar(
                    query = searchQuery,
                    onQueryChange = { viewModel.setSearchQuery(it) }
                )
                val pullState = rememberPullToRefreshState()
                PullToRefreshBox(
                    modifier = Modifier.fillMaxSize(),
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refreshStations(isAdmin) },
                    state = pullState
                ) {
                    val stations = viewModel.filteredStations
                    when {
                        isInitialLoad -> ListSkeleton()
                        stations.isEmpty() -> EmptyStations(
                            isSearching = searchQuery.isNotBlank(),
                            isAdmin = isAdmin
                        )
                        else -> StationListContent(
                            stations = stations,
                            isAdmin = isAdmin,
                            onStationClick = onStationClick,
                            onRenameStation = { stationToRename = it },
                            onDeleteStation = { stationToDelete = it },
                            onToggleStation = onToggle
                        )
                    }
                }
            } else {
                GroupListContent(
                    viewModel = groupViewModel,
                    onGroupClick = onGroupClick,
                    snackbarHostState = snackbarHostState
                )
            }
        }

        // ── Add Station Dialog ─────────────────────────────────────────────
        if (showAddDialog) {
            NameInputDialog(
                title = "Add Station",
                label = "Station Name",
                confirmText = "Create",
                onConfirm = { name ->
                    viewModel.addStation(name)
                    showAddDialog = false
                },
                onDismiss = { showAddDialog = false }
            )
        }

        // ── Logout Dialog ──────────────────────────────────────────────────
        if (showLogoutDialog) {
            ConfirmDialog(
                title = "Logout",
                message = "Are you sure you want to log out?",
                confirmText = "Logout",
                onConfirm = {
                    showLogoutDialog = false
                    viewModel.logoutUser()
                    onLogout()
                },
                onDismiss = { showLogoutDialog = false }
            )
        }

        // ── Delete Confirmation Dialog ─────────────────────────────────────
        stationToDelete?.let { station ->
            ConfirmDialog(
                title = "Delete Station?",
                message = "Warning: This will permanently remove '${station.name}' from the online database.\n\n" +
                        "This action cannot be undone. Please verify that you have downloaded any necessary files locally before proceeding.",
                confirmText = "Delete Permanently",
                destructive = true,
                icon = Icons.Default.Delete,
                onConfirm = {
                    viewModel.deleteStation(station.id)
                    stationToDelete = null
                },
                onDismiss = { stationToDelete = null }
            )
        }

        // ── Rename Station Dialog ──────────────────────────────────────────
        stationToRename?.let { station ->
            NameInputDialog(
                title = "Rename Station",
                label = "Station Name",
                confirmText = "Save",
                initialValue = station.name,
                onConfirm = { newName ->
                    viewModel.renameStation(station.id, newName, isAdmin)
                    stationToRename = null
                },
                onDismiss = { stationToRename = null }
            )
        }
    }
}

/**
 * Shows a snackbar with an Undo action, replacing any snackbar already on screen so
 * rapid actions don't queue up a long line of messages.
 */
fun CoroutineScope.showUndoSnackbar(
    snackbarHostState: SnackbarHostState,
    message: String,
    onUndo: () -> Unit
) {
    launch {
        snackbarHostState.currentSnackbarData?.dismiss()
        // Material 3 defaults a snackbar with an action to SnackbarDuration.Indefinite, which
        // left the Undo message on screen forever. Long ≈ 10 s: enough time to tap Undo.
        val result = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = "Undo",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}

@Composable
private fun EmptyStations(isSearching: Boolean, isAdmin: Boolean) {
    // Inside a scrollable list so pull-to-refresh still works on an empty screen.
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize()) {
                EmptyStateView(
                    message = when {
                        isSearching -> "No stations match your search."
                        isAdmin -> "No stations yet.\nTap + to add one."
                        else -> "No stations are open for uploads right now."
                    },
                    icon = if (isSearching) Icons.Default.SearchOff else Icons.Outlined.Business
                )
            }
        }
    }
}

/**
 * Station list used by both the Stations tab and the employee view.
 */
@Composable
private fun StationListContent(
    stations: List<Station>,
    isAdmin: Boolean,
    onStationClick: (String, String) -> Unit,
    onRenameStation: (Station) -> Unit,
    onDeleteStation: (Station) -> Unit,
    onToggleStation: (Station) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        items(stations, key = { it.id }, contentType = { "station" }) { station ->
            StationCard(
                station = station,
                onClick = { onStationClick(station.id, station.name) },
                modifier = Modifier.animateItem(),
                showAdminControls = isAdmin,
                onToggle = { onToggleStation(station) },
                menuActions = if (isAdmin) {
                    listOf(
                        StationActions.rename { onRenameStation(station) },
                        StationActions.delete { onDeleteStation(station) }
                    )
                } else emptyList()
            )
        }
    }
}
