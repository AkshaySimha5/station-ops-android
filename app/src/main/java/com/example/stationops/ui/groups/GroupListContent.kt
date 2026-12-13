package com.example.stationops.ui.groups

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.stationops.data.model.StationGroup
import com.example.stationops.ui.components.CardMenuAction
import com.example.stationops.ui.components.ConfirmDialog
import com.example.stationops.ui.components.ErrorSnackbarEffect
import com.example.stationops.ui.components.ListSkeleton
import com.example.stationops.ui.components.NameInputDialog
import com.example.stationops.ui.components.OverflowMenu
import com.example.stationops.ui.station_detail.EmptyStateView

/**
 * Content composable for the Groups tab inside the admin dashboard.
 * Shows the list of groups with create / edit / delete controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupListContent(
    viewModel: GroupViewModel,
    onGroupClick: (String, String) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val groups by viewModel.groups
    val isRefreshing by viewModel.isRefreshing
    val isInitialLoad by viewModel.groupsInitialLoad
    val errorMessage by viewModel.errorMessage

    var showAddDialog by remember { mutableStateOf(false) }
    var groupToDelete by remember { mutableStateOf<StationGroup?>(null) }
    var groupToRename by remember { mutableStateOf<StationGroup?>(null) }

    val pullState = rememberPullToRefreshState()

    LaunchedEffect(Unit) {
        viewModel.loadGroups()
    }

    ErrorSnackbarEffect(errorMessage, snackbarHostState) { viewModel.clearError() }

    PullToRefreshBox(
        modifier = modifier.fillMaxSize(),
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshGroups() },
        state = pullState
    ) {
        if (isInitialLoad) {
            ListSkeleton()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // "Create Group" button at the top of the list
                item(key = "new_group", contentType = "button") {
                    FilledTonalButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("New Group")
                    }
                }

                if (groups.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Box(Modifier.fillParentMaxSize()) {
                            EmptyStateView(
                                message = "No groups yet.\nGroups let you organise stations together.",
                                icon = Icons.Default.FolderOpen
                            )
                        }
                    }
                }

                items(groups, key = { it.id }, contentType = { "group" }) { group ->
                    GroupCard(
                        group = group,
                        onClick = { onGroupClick(group.id, group.name) },
                        onRename = { groupToRename = group },
                        onDelete = { groupToDelete = group },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    // Create Group Dialog
    if (showAddDialog) {
        NameInputDialog(
            title = "Create Group",
            label = "Group Name",
            confirmText = "Create",
            onConfirm = { name ->
                viewModel.addGroup(name)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }

    // Rename Group Dialog
    groupToRename?.let { group ->
        NameInputDialog(
            title = "Rename Group",
            label = "Group Name",
            confirmText = "Save",
            initialValue = group.name,
            onConfirm = { newName ->
                viewModel.renameGroup(group.id, newName)
                groupToRename = null
            },
            onDismiss = { groupToRename = null }
        )
    }

    // Delete Group Dialog
    groupToDelete?.let { group ->
        ConfirmDialog(
            title = "Delete Group?",
            message = "This will delete the group '${group.name}'. " +
                    "Stations inside the group will NOT be deleted.",
            confirmText = "Delete",
            destructive = true,
            icon = Icons.Default.Delete,
            onConfirm = {
                viewModel.deleteGroup(group.id)
                groupToDelete = null
            },
            onDismiss = { groupToDelete = null }
        )
    }
}

@Composable
private fun GroupCard(
    group: StationGroup,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val count = group.stationIds.size
    ElevatedCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$count station${if (count != 1) "s" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OverflowMenu(
                actions = listOf(
                    CardMenuAction("Rename", Icons.Default.Edit, onClick = onRename),
                    CardMenuAction("Delete", Icons.Default.Delete, destructive = true, onClick = onDelete)
                )
            )
        }
    }
}
