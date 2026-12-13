package com.example.stationops.ui.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.stationops.data.model.Station
import com.example.stationops.ui.components.ConfirmDialog
import com.example.stationops.ui.components.ErrorSnackbarEffect
import com.example.stationops.ui.components.ListSkeleton
import com.example.stationops.ui.components.NameInputDialog
import com.example.stationops.ui.components.StationActions
import com.example.stationops.ui.components.StationCard
import com.example.stationops.ui.dashboard.showUndoSnackbar
import com.example.stationops.ui.station_detail.EmptyStateView

/**
 * Full-screen detail view for a single group.
 * Shows the stations that belong to the group with controls to
 * add/remove stations, create new stations, rename group/stations, toggle, and delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailScreen(
    viewModel: GroupViewModel,
    groupId: String,
    groupName: String,
    onStationClick: (String, String) -> Unit,
    onBack: () -> Unit
) {
    val selectedGroup by viewModel.selectedGroup
    val displayGroupName = selectedGroup?.name ?: groupName
    val stations by viewModel.groupStations
    val isRefreshing by viewModel.isRefreshing
    val isInitialLoad by viewModel.detailInitialLoad
    val errorMessage by viewModel.errorMessage

    var showAddExistingDialog by remember { mutableStateOf(false) }
    var showCreateStationDialog by remember { mutableStateOf(false) }
    var showRenameGroupDialog by remember { mutableStateOf(false) }
    var stationToRename by remember { mutableStateOf<Station?>(null) }
    var stationToDelete by remember { mutableStateOf<Station?>(null) }

    val pullState = rememberPullToRefreshState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(groupId) {
        viewModel.loadGroupDetail(groupId)
    }

    ErrorSnackbarEffect(errorMessage, snackbarHostState) { viewModel.clearError() }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = displayGroupName,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showRenameGroupDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename Group")
                    }
                    IconButton(onClick = { showCreateStationDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Create Station")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        PullToRefreshBox(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshGroupDetail(groupId) },
            state = pullState
        ) {
            if (isInitialLoad) {
                ListSkeleton()
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    item(key = "add_existing", contentType = "button") {
                        FilledTonalButton(
                            onClick = { showAddExistingDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Add Existing Stations")
                        }
                    }

                    if (stations.isEmpty()) {
                        item(key = "empty", contentType = "empty") {
                            Box(Modifier.fillParentMaxSize()) {
                                EmptyStateView(
                                    message = "This group has no stations yet.",
                                    icon = Icons.Outlined.Business
                                )
                            }
                        }
                    }

                    items(stations, key = { it.id }, contentType = { "station" }) { station ->
                        StationCard(
                            station = station,
                            onClick = { onStationClick(station.id, station.name) },
                            modifier = Modifier.animateItem(),
                            showAdminControls = true,
                            onToggle = {
                                viewModel.toggleStation(station, groupId)
                                scope.showUndoSnackbar(
                                    snackbarHostState,
                                    message = if (station.isUploadEnabled) "Uploads locked for ${station.name}"
                                    else "Uploads enabled for ${station.name}"
                                ) {
                                    viewModel.toggleStation(
                                        station.copy(isUploadEnabled = !station.isUploadEnabled),
                                        groupId
                                    )
                                }
                            },
                            menuActions = listOf(
                                StationActions.rename { stationToRename = station },
                                // Removing only unlinks the station from this group, so it is
                                // done straight away with an Undo instead of a confirmation.
                                StationActions.removeFromGroup {
                                    viewModel.removeStationFromGroup(groupId, station.id)
                                    scope.showUndoSnackbar(
                                        snackbarHostState,
                                        message = "Removed ${station.name} from group"
                                    ) {
                                        viewModel.addStationsToGroup(groupId, listOf(station.id))
                                    }
                                },
                                StationActions.delete { stationToDelete = station }
                            )
                        )
                    }
                }
            }
        }

        // Rename Group Dialog
        if (showRenameGroupDialog) {
            NameInputDialog(
                title = "Rename Group",
                label = "Group Name",
                confirmText = "Save",
                initialValue = displayGroupName,
                onConfirm = { newName ->
                    viewModel.renameGroup(groupId, newName)
                    showRenameGroupDialog = false
                },
                onDismiss = { showRenameGroupDialog = false }
            )
        }

        // Rename Station Dialog
        stationToRename?.let { station ->
            NameInputDialog(
                title = "Rename Station",
                label = "Station Name",
                confirmText = "Save",
                initialValue = station.name,
                onConfirm = { newName ->
                    viewModel.renameStationInGroup(station.id, newName, groupId)
                    stationToRename = null
                },
                onDismiss = { stationToRename = null }
            )
        }

        // Add existing stations dialog — multi-selection support
        if (showAddExistingDialog) {
            AddExistingStationsDialog(
                available = viewModel.availableStations,
                onConfirm = { ids ->
                    viewModel.addStationsToGroup(groupId, ids)
                    showAddExistingDialog = false
                },
                onDismiss = { showAddExistingDialog = false }
            )
        }

        // Create new station dialog
        if (showCreateStationDialog) {
            NameInputDialog(
                title = "Create Station in Group",
                label = "Station Name",
                confirmText = "Create",
                onConfirm = { name ->
                    viewModel.createStationInGroup(name, groupId)
                    showCreateStationDialog = false
                },
                onDismiss = { showCreateStationDialog = false }
            )
        }

        // Delete station permanently confirmation
        stationToDelete?.let { station ->
            ConfirmDialog(
                title = "Delete Station?",
                message = "Warning: This will permanently remove '${station.name}' " +
                        "from the online database and from all groups.\n\n" +
                        "This action cannot be undone.",
                confirmText = "Delete Permanently",
                destructive = true,
                icon = Icons.Default.Delete,
                onConfirm = {
                    viewModel.deleteStation(station.id, groupId)
                    stationToDelete = null
                },
                onDismiss = { stationToDelete = null }
            )
        }
    }
}

@Composable
private fun AddExistingStationsDialog(
    available: List<Station>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedStationIds = remember { mutableStateListOf<String>() }

    fun toggle(id: String) {
        if (id in selectedStationIds) selectedStationIds.remove(id) else selectedStationIds.add(id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Stations to Group") },
        text = {
            if (available.isEmpty()) {
                Text("All stations are already in this group.")
            } else {
                LazyColumn {
                    items(available, key = { it.id }) { station ->
                        val isSelected = station.id in selectedStationIds
                        Card(
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .fillMaxWidth()
                                .clickable { toggle(station.id) },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { toggle(station.id) }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = station.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (available.isNotEmpty()) {
                Button(
                    onClick = { onConfirm(selectedStationIds.toList()) },
                    enabled = selectedStationIds.isNotEmpty()
                ) {
                    Text(
                        if (selectedStationIds.isNotEmpty()) "Add (${selectedStationIds.size})"
                        else "Add Selected"
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (available.isEmpty()) "Close" else "Cancel") }
        }
    )
}
