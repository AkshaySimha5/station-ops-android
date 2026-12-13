package com.example.stationops.ui.station_detail

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.stationops.data.model.Upload
import com.example.stationops.ui.components.ConfirmDialog
import com.example.stationops.ui.components.ErrorSnackbarEffect
import com.example.stationops.ui.components.GridSkeleton
import com.example.stationops.ui.components.NameInputDialog
import com.google.firebase.Timestamp
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun StationDetailScreen(
    viewModel: StationDetailViewModel,
    stationId: String,
    isAdmin: Boolean,
    stationName: String,
    onBack: () -> Unit = {}
) {
    val sections by viewModel.sections
    val images by viewModel.images
    val isInitialLoad by viewModel.isInitialLoad
    val isBusy by viewModel.isBusy
    val isRefreshing by viewModel.isRefreshing
    val isLoadingMore by viewModel.isLoadingMore
    val canLoadMore by viewModel.canLoadMore
    val errorMessage by viewModel.errorMessage

    val context = LocalContext.current
    var currentStationName by rememberSaveable(stationName) { mutableStateOf(stationName) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var fileToDelete by remember { mutableStateOf<Upload?>(null) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var pendingDownload by remember { mutableStateOf<Upload?>(null) }
    var showUploadSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val employeeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadFilesInBackground(context, uris, stationId, isAdmin)
        }
    }

    var tempCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // Remembers whether the pending camera permission request was for a photo or a video.
    var pendingCaptureIsVideo by rememberSaveable { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = tempCameraUri
        if (success && uri != null) {
            viewModel.uploadFilesInBackground(context, listOf(uri), stationId, isAdmin)
        }
    }

    val videoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val uri = tempCameraUri
        if (success && uri != null) {
            viewModel.uploadFilesInBackground(context, listOf(uri), stationId, isAdmin)
        }
    }

    fun launchCapture(video: Boolean) {
        val uri = if (video) createVideoUri(context) else createImageUri(context)
        tempCameraUri = uri
        if (video) videoLauncher.launch(uri) else cameraLauncher.launch(uri)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchCapture(pendingCaptureIsVideo)
        } else {
            Toast.makeText(context, "Camera permission required", Toast.LENGTH_SHORT).show()
        }
    }

    fun startCapture(video: Boolean) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCapture(video)
        } else {
            pendingCaptureIsVideo = video
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Request notification permission on Android 13+ so upload progress shows
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* upload works regardless; notification just won't appear if denied */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotifPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotifPermission) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        // Recover any uploads whose WorkManager job was lost by re-enqueuing them from their sidecar
        // metadata files in filesDir/pending_uploads/
        viewModel.runStartupRecovery(context)
        viewModel.observeUploadProgress(context)
        viewModel.loadUploads(stationId)
    }

    ErrorSnackbarEffect(errorMessage, snackbarHostState) { viewModel.clearError() }

    // Infinite scroll: fetch the next page when the user is within a few rows of the end.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { viewModel.loadMore(stationId) }
    }

    // FAB shows its label at the top of the list and shrinks to an icon once scrolled.
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    val onTileClick: (Upload) -> Unit = { file ->
        if (file.type.startsWith("image")) {
            val index = images.indexOfFirst { it.id == file.id }
            if (index >= 0) viewerIndex = index
        } else {
            openExternally(context, file)
        }
    }
    val onDownloadClick: (Upload) -> Unit = { clickedFile ->
        if (isFileAlreadyDownloaded(clickedFile, stationName)) {
            pendingDownload = clickedFile
        } else {
            downloadFile(context, clickedFile.url, stationName, clickedFile.timestamp, clickedFile.type)
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentStationName,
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
                    if (isAdmin) {
                        IconButton(onClick = { showRenameDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Rename Station")
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            if (!isAdmin) {
                ExtendedFloatingActionButton(
                    onClick = { showUploadSheet = true },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Upload") }
                )
            }
        }
    ) { padding ->
        PullToRefreshBox(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refresh(stationId) }
        ) {
            when {
                isInitialLoad -> GridSkeleton()

                sections.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Box(Modifier.fillParentMaxSize()) {
                            EmptyStateView(
                                message = if (isAdmin) "No files uploaded for this station yet."
                                else "No uploads found for today.\nTap Upload to add one."
                            )
                        }
                    }
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    sections.forEach { section ->
                        stickyHeader(key = "header_${section.label}", contentType = "header") {
                            DateHeader(section.label)
                        }
                        // One lazy item per row of 3 tiles: only rows on screen are composed and
                        // only their images are loaded (previously a whole day was one item).
                        items(
                            items = section.rows,
                            key = { row -> "row_${row.first().id}" },
                            contentType = { "row" }
                        ) { row ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                            ) {
                                row.forEach { file ->
                                    FileItemView(
                                        file = file,
                                        isAdmin = isAdmin,
                                        progressState = viewModel.uploadProgress,
                                        onClick = onTileClick,
                                        onDeleteClick = { fileToDelete = it },
                                        onDownloadClick = onDownloadClick,
                                        onRetryClick = { viewModel.retryUpload(context, it, stationId) }
                                    )
                                }
                                if (row.size < StationDetailViewModel.COLUMNS) {
                                    Spacer(Modifier.weight((StationDetailViewModel.COLUMNS - row.size).toFloat()))
                                }
                            }
                        }
                    }
                    if (canLoadMore || isLoadingMore) {
                        item(key = "load_more", contentType = "loading") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            }
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                )
            }
        }

        // Upload source picker
        if (showUploadSheet) {
            UploadSourceSheet(
                onDismiss = { showUploadSheet = false },
                onTakePhoto = { startCapture(video = false) },
                onRecordVideo = { startCapture(video = true) },
                onPickFromGallery = { employeeLauncher.launch(arrayOf("image/*", "video/*")) }
            )
        }

        // Full screen image viewer
        viewerIndex?.let { index ->
            Dialog(
                onDismissRequest = { viewerIndex = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                FullScreenImageViewer(
                    images = images,
                    initialIndex = index,
                    onDismiss = { viewerIndex = null }
                )
            }
        }

        // Download exists confirmation dialog
        pendingDownload?.let { dl ->
            ConfirmDialog(
                title = "File Already Downloaded",
                message = "This file already exists locally. Download again?",
                confirmText = "Yes",
                dismissText = "No",
                onConfirm = {
                    downloadFile(context, dl.url, stationName, dl.timestamp, dl.type)
                    pendingDownload = null
                },
                onDismiss = { pendingDownload = null }
            )
        }

        // Delete confirmation dialog
        fileToDelete?.let { file ->
            ConfirmDialog(
                title = "Delete File?",
                message = "This action cannot be undone.",
                confirmText = "Delete",
                destructive = true,
                icon = Icons.Default.Delete,
                onConfirm = {
                    viewModel.deleteFile(file, stationId)
                    fileToDelete = null
                },
                onDismiss = { fileToDelete = null }
            )
        }

        // Rename Station Dialog
        if (showRenameDialog) {
            NameInputDialog(
                title = "Rename Station",
                label = "Station Name",
                confirmText = "Save",
                initialValue = currentStationName,
                onConfirm = { newName ->
                    viewModel.renameStation(stationId, newName) {
                        currentStationName = newName
                    }
                    showRenameDialog = false
                },
                onDismiss = { showRenameDialog = false }
            )
        }
    }
}

@Composable
private fun DateHeader(label: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UploadSourceSheet(
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onRecordVideo: () -> Unit,
    onPickFromGallery: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Close the sheet with its animation, then run the chosen action.
    fun choose(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            action()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                text = "Add to this station",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            SheetOption(Icons.Default.PhotoCamera, "Take photo", "Use the camera") { choose(onTakePhoto) }
            SheetOption(Icons.Default.Videocam, "Record video", "Use the camera") { choose(onRecordVideo) }
            SheetOption(Icons.Default.PhotoLibrary, "Choose from gallery", "Pick one or more photos or videos") {
                choose(onPickFromGallery)
            }
        }
    }
}

@Composable
private fun SheetOption(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
fun RowScope.FileItemView(
    file: Upload,
    isAdmin: Boolean,
    progressState: State<Map<String, Int>>,
    onClick: (Upload) -> Unit,
    onDeleteClick: (Upload) -> Unit,
    onDownloadClick: (Upload) -> Unit,
    onRetryClick: (Upload) -> Unit
) {
    val isImage = file.type.startsWith("image")
    val isVideo = file.type.startsWith("video")
    val thumbnailUrl = file.previewUrl.ifEmpty { file.url }

    // Flat card: a grid shows 30+ tiles at once and per-tile shadows are costly to draw.
    Card(
        onClick = { onClick(file) },
        modifier = Modifier
            .weight(1f)
            .aspectRatio(1f)
            .padding(3.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isImage || (isVideo && thumbnailUrl.isNotEmpty() && thumbnailUrl != file.url) -> {
                    Thumbnail(url = thumbnailUrl)
                    if (isVideo) PlayBadge(Modifier.align(Alignment.Center))
                }
                isVideo -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.DarkGray),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = "Document",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isAdmin) {
                if (file.uploadStatus == "COMPLETED" && file.url.isNotEmpty()) {
                    TileIconButton(
                        icon = Icons.Default.Download,
                        contentDescription = "Download",
                        onClick = { onDownloadClick(file) },
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
                TileIconButton(
                    icon = Icons.Default.Delete,
                    contentDescription = "Delete",
                    onClick = { onDeleteClick(file) },
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }

            // Upload status: failed uploads get a Retry badge; running ones show live progress.
            if (file.uploadStatus != "COMPLETED") {
                UploadStatusBadge(
                    failed = file.isFailed,
                    // Read the progress map only here, so a progress tick redraws this one
                    // badge instead of the whole screen and every visible tile.
                    progress = progressState.value[file.id],
                    onRetry = { onRetryClick(file) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                )
            }
        }
    }
}

@Composable
private fun Thumbnail(url: String) {
    val context = LocalContext.current
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(150)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        placeholder = placeholder,
        error = placeholder,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun PlayBadge(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Default.PlayArrow,
        contentDescription = "Video",
        tint = Color.White,
        modifier = modifier
            .size(44.dp)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .padding(8.dp)
    )
}

@Composable
private fun TileIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 40dp touch target around a 28dp visual chip.
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Box(
            Modifier
                .size(28.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun UploadStatusBadge(
    failed: Boolean,
    progress: Int?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    if (failed) {
        Row(
            modifier = modifier
                .background(MaterialTheme.colorScheme.error, shape)
                .clickable(onClick = onRetry)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onError,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "Failed · Retry",
                color = MaterialTheme.colorScheme.onError,
                style = MaterialTheme.typography.labelSmall
            )
        }
    } else {
        Row(
            modifier = modifier
                .background(Color.Black.copy(alpha = 0.6f), shape)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (progress != null) {
                CircularProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.size(10.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f),
                    strokeWidth = 1.5.dp
                )
            }
            Text(
                text = if (progress != null) "$progress%" else "Uploading…",
                color = Color.White,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun EmptyStateView(
    message: String,
    icon: ImageVector = Icons.Default.FolderOff
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(96.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private fun openExternally(context: Context, file: Upload) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.url.toUri(), file.type)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun isFileAlreadyDownloaded(upload: Upload, stationName: String): Boolean {
    val date = upload.timestamp.toDate()
    val format = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.getDefault())
    val dateString = format.format(date)
    val safeStationName = stationName.replace(" ", "_")
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(upload.type) ?: "bin"
    val finalFileName = "${safeStationName}_$dateString.$extension"
    val folderPath = "Work_Photos_Videos/$safeStationName"
    val file = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "$folderPath/$finalFileName"
    )
    return file.exists()
}

private fun downloadFile(
    context: Context,
    url: String,
    stationName: String,
    timestamp: Timestamp,
    mimeType: String
) {
    fun enqueueWithMime(resolvedMime: String) {
        try {
            val date = timestamp.toDate()
            val format = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.getDefault())
            val dateString = format.format(date)
            val safeStationName = stationName.replace(" ", "_")
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime) ?: "bin"
            val finalFileName = "${safeStationName}_${dateString}.$extension"
            val folderPath = "Work_Photos_Videos/$safeStationName"

            val request = DownloadManager.Request(url.toUri())
                .setTitle(finalFileName)
                .setDescription("Downloading file from Station Ops...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "$folderPath/$finalFileName")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)

            Toast.makeText(context, "Downloading $finalFileName", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Download Failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    if (mimeType.contains("/")) {
        enqueueWithMime(mimeType)
        return
    }

    try {
        val storage = FirebaseStorage.getInstance()
        val ref = storage.getReferenceFromUrl(url)
        ref.metadata.addOnSuccessListener { metadata ->
            val ct = metadata.contentType ?: mimeType
            enqueueWithMime(ct)
        }.addOnFailureListener {
            enqueueWithMime(mimeType)
        }
    } catch (_: Exception) {
        enqueueWithMime(mimeType)
    }
}

fun createImageUri(context: Context): Uri {
    val directory = File(context.cacheDir, "images")
    directory.mkdirs()
    val file = File.createTempFile("selected_image_", ".jpg", directory)
    val authority = "${context.packageName}.fileprovider"
    return FileProvider.getUriForFile(context, authority, file)
}

fun createVideoUri(context: Context): Uri {
    val directory = File(context.cacheDir, "videos")
    directory.mkdirs()
    val file = File.createTempFile("selected_video_", ".mp4", directory)
    val authority = "${context.packageName}.fileprovider"
    return FileProvider.getUriForFile(context, authority, file)
}
