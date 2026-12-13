package com.example.stationops.ui.station_detail

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.example.stationops.data.model.Upload
import com.example.stationops.data.repository.AuthRepository
import com.example.stationops.data.repository.StationRepository
import com.example.stationops.data.util.UploadRecoveryManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

class StationDetailViewModel : ViewModel() {
    private val stationRepo = StationRepository()
    private val authRepo = AuthRepository()

    var groupedUploads = mutableStateOf<Map<String, List<Upload>>>(emptyMap())
    var isLoading = mutableStateOf(false)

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
            }
        }
    }

    fun loadUploads(stationId: String) {
        authRepo.getCurrentUserId() ?: return
        viewModelScope.launch {
            isLoading.value = true
            try {
                val rawList = stationRepo.getUploads(stationId)
                val grouped = rawList.groupBy { upload ->
                    val date = upload.timestamp.toDate()
                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)
                }
                groupedUploads.value = grouped
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Load error: ${e.message}")
            } finally {
                isLoading.value = false
            }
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
            isLoading.value = true
            try {
                stationRepo.deleteFile(upload)
                loadUploads(stationId)
            } catch (e: Exception) {
                Log.e("StationDetailVM", "Delete failed: ${e.message}")
            } finally {
                isLoading.value = false
            }
        }
    }
}
