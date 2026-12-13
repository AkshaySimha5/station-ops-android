package com.example.stationops.ui.station_detail

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.stationops.data.model.Upload
import com.example.stationops.data.repository.AuthRepository
import com.example.stationops.data.repository.StationRepository
import com.example.stationops.data.util.UploadRecoveryManager
import com.example.stationops.data.worker.FileUploadWorker
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One date header plus its uploads, already split into rows of [StationDetailViewModel.COLUMNS]. */
data class UploadSection(
    val label: String,
    val rows: List<List<Upload>>
)

class StationDetailViewModel : ViewModel() {
    companion object {
        const val COLUMNS = 3
        private const val PAGE_SIZE = 60L
    }

    private val stationRepo = StationRepository()
    private val authRepo = AuthRepository()

    /** Everything loaded so far, newest first. */
    private var loadedUploads: List<Upload> = emptyList()
    private var nextCursor: DocumentSnapshot? = null
    private var loadJob: Job? = null
    private var progressObserverStarted = false

    /** Ready-to-draw sections: grouping, row-splitting and date formatting happen here, not in UI. */
    var sections = mutableStateOf<List<UploadSection>>(emptyList())

    /** Images only, in display order, for the swipeable full-screen viewer. */
    var images = mutableStateOf<List<Upload>>(emptyList())

    /** True until the first page has loaded (the screen shows a skeleton meanwhile). */
    var isInitialLoad = mutableStateOf(true)

    /** A short blocking operation (delete) is running; shown as a thin progress bar. */
    var isBusy = mutableStateOf(false)
    var isRefreshing = mutableStateOf(false)
    var isLoadingMore = mutableStateOf(false)
    var canLoadMore = mutableStateOf(false)

    /** Upload id → transfer progress 0–100, for uploads running on this device. */
    var uploadProgress = mutableStateOf<Map<String, Int>>(emptyMap())

    var errorMessage = mutableStateOf<String?>(null)

    fun clearError() {
        errorMessage.value = null
    }

    fun runStartupRecovery(context: Context) {
        UploadRecoveryManager.triggerRecovery(context)
    }

    fun renameStation(stationId: String, newName: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                stationRepo.updateStationName(stationId, newName)
                onSuccess()
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Rename error: ${e.message}")
                errorMessage.value = "Could not rename station: ${e.message}"
            }
        }
    }

    /**
     * (Re)loads the newest uploads. Keeps at least as many items as are already on screen, so a
     * refresh after an upload finishes doesn't throw away pages the user has scrolled through.
     */
    fun loadUploads(stationId: String) {
        authRepo.getCurrentUserId() ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val size = maxOf(PAGE_SIZE, loadedUploads.size.toLong())
                val page = stationRepo.getUploadsPage(stationId, size)
                loadedUploads = page.uploads
                nextCursor = page.nextCursor
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Load error: ${e.message}")
                errorMessage.value = "Could not load files: ${e.message}"
            } finally {
                isInitialLoad.value = false
                isRefreshing.value = false
            }
        }
    }

    fun refresh(stationId: String) {
        isRefreshing.value = true
        loadUploads(stationId)
    }

    fun loadMore(stationId: String) {
        val cursor = nextCursor ?: return
        if (isLoadingMore.value || loadJob?.isActive == true) return
        isLoadingMore.value = true
        loadJob = viewModelScope.launch {
            try {
                val page = stationRepo.getUploadsPage(stationId, PAGE_SIZE, after = cursor)
                val seen = loadedUploads.mapTo(HashSet()) { it.id }
                loadedUploads = loadedUploads + page.uploads.filter { it.id !in seen }
                nextCursor = page.nextCursor
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Load more error: ${e.message}")
                errorMessage.value = "Could not load older files: ${e.message}"
            } finally {
                isLoadingMore.value = false
            }
        }
    }

    private suspend fun publish() {
        val uploads = loadedUploads
        val built = withContext(Dispatchers.Default) {
            val format = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            val grouped = uploads.groupBy { format.format(it.timestamp.toDate()) }
            val sectionList = grouped.map { (dateLabel, items) ->
                UploadSection(
                    label = friendlyDateLabel(items.first().timestamp.toDate(), dateLabel),
                    rows = items.chunked(COLUMNS)
                )
            }
            sectionList to uploads.filter { it.type.startsWith("image") }
        }
        sections.value = built.first
        images.value = built.second
        canLoadMore.value = nextCursor != null
    }

    private fun friendlyDateLabel(date: Date, fallback: String): String = when {
        DateUtils.isToday(date.time) -> "Today"
        DateUtils.isToday(date.time + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        else -> fallback
    }

    /**
     * Follows WorkManager progress for uploads running on this device so tiles can show a
     * percentage instead of a plain "Uploading…" label.
     */
    fun observeUploadProgress(context: Context) {
        if (progressObserverStarted) return
        progressObserverStarted = true
        val workManager = WorkManager.getInstance(context.applicationContext)
        viewModelScope.launch {
            workManager.getWorkInfosByTagFlow("station_upload").collect { infos ->
                uploadProgress.value = infos
                    .filter { it.state == WorkInfo.State.RUNNING }
                    .mapNotNull { info ->
                        val id = info.tags
                            .firstOrNull { it.startsWith(FileUploadWorker.TAG_UPLOAD_ID_PREFIX) }
                            ?.removePrefix(FileUploadWorker.TAG_UPLOAD_ID_PREFIX)
                            ?: return@mapNotNull null
                        id to info.progress.getInt(FileUploadWorker.KEY_PROGRESS, 0)
                    }
                    .toMap()
            }
        }
    }

    /** Re-queues a failed upload from its local copy; reports when this device has no copy. */
    fun retryUpload(context: Context, upload: Upload, stationId: String) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val queued = UploadRecoveryManager.retryUpload(appContext, upload.id)
            if (!queued) {
                errorMessage.value =
                    "This file can only be retried on the phone that uploaded it."
                return@launch
            }
            Toast.makeText(appContext, "Retrying upload…", Toast.LENGTH_SHORT).show()
            WorkManager.getInstance(appContext)
                .getWorkInfosForUniqueWorkFlow("upload_${upload.id}")
                .filter { list -> list.isNotEmpty() && list.all { it.state.isFinished } }
                .first()
            loadUploads(stationId)
        }
    }

    fun uploadFilesInBackground(context: Context, uris: List<Uri>, stationId: String, isAdmin: Boolean) {
        val userId = authRepo.getCurrentUserId() ?: return
        // Use the application context: the copy can outlive the screen (rotation, back press),
        // and holding the Activity here would leak it.
        val appContext = context.applicationContext

        viewModelScope.launch {
            val workManager = WorkManager.getInstance(appContext)

            // Copying large videos must not run on the main thread (it would freeze the UI
            // and can trigger "App Not Responding"), so all file I/O happens on Dispatchers.IO.
            val (requests, failures) = withContext(Dispatchers.IO) {
                val tempDir = File(appContext.filesDir, "pending_uploads").also { it.mkdirs() }
                val queued = mutableListOf<OneTimeWorkRequest>()
                var failed = 0

                uris.forEach { uri ->
                    val mimeType = appContext.contentResolver.getType(uri) ?: "application/octet-stream"
                    val uploadId = UUID.randomUUID().toString()

                    val extension = when {
                        mimeType.startsWith("image") -> ".jpg"
                        mimeType.startsWith("video") -> ".mp4"
                        else -> ".bin"
                    }

                    val tempFile = File(tempDir, "upload_$uploadId$extension")
                    val metaFile = File(tempDir, "upload_$uploadId.meta")

                    try {
                        val stream = appContext.contentResolver.openInputStream(uri)
                            ?: throw IOException("Could not open stream for URI: $uri — permission may have been revoked")

                        stream.use { input ->
                            tempFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }

                        if (tempFile.length() == 0L) {
                            throw IOException("Copied file is 0 bytes for URI: $uri — source media may be empty or unreadable")
                        }

                        val meta = JSONObject().apply {
                            put("uploadId", uploadId)
                            put("stationId", stationId)
                            put("userId", userId)
                            put("mimeType", mimeType)
                            put("isAdmin", isAdmin)
                            put("filePath", tempFile.absolutePath)
                            put("enqueuedAt", System.currentTimeMillis())
                        }
                        metaFile.writeText(meta.toString())

                        queued += UploadRecoveryManager.enqueueUploadRequest(
                            context = appContext,
                            uploadId = uploadId,
                            filePath = tempFile.absolutePath,
                            mimeType = mimeType,
                            stationId = stationId,
                            userId = userId,
                            isAdmin = isAdmin
                        )
                    } catch (e: CancellationException) {
                        tempFile.delete()
                        metaFile.delete()
                        throw e
                    } catch (e: Exception) {
                        // Skip this file but keep going with the rest of the selection.
                        Log.e("StationDetailVM", "Could not queue $uri: ${e.message}", e)
                        tempFile.delete()
                        metaFile.delete()
                        failed++
                    }
                }
                queued to failed
            }

            val message = when {
                failures == 0 -> "${requests.size} upload(s) queued in background"
                requests.isEmpty() -> "Could not read the selected file(s). Nothing was uploaded."
                else -> "${requests.size} upload(s) queued, $failures file(s) could not be read"
            }
            Toast.makeText(
                appContext,
                message,
                if (failures == 0) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
            ).show()

            // Reload uploads upon completion of any request
            requests.forEach { req ->
                viewModelScope.launch {
                    workManager.getWorkInfoByIdFlow(req.id)
                        .filter { it?.state?.isFinished == true }
                        .first()
                    loadUploads(stationId)
                }
            }
        }
    }

    fun deleteFile(upload: Upload, stationId: String) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                stationRepo.deleteFile(upload)
                // Drop it locally right away; the reload below confirms against the server.
                loadedUploads = loadedUploads.filter { it.id != upload.id }
                publish()
                loadUploads(stationId)
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Delete failed: ${e.message}")
                errorMessage.value = "Delete failed: ${e.message}"
            } finally {
                isBusy.value = false
            }
        }
    }
}
