package com.example.stationops.data.util

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.workDataOf
import com.example.stationops.data.worker.FileUploadWorker
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * App/session-wide manager for recovering orphaned file uploads.
 * Recovery runs:
 * 1. Once per process launch on app startup.
 * 2. Whenever Firebase auth state transitions from signed-out to signed-in.
 */
object UploadRecoveryManager {

    private const val TAG = "UploadRecoveryManager"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recoveredUserIds = ConcurrentHashMap.newKeySet<String>()
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true

        val appContext = context.applicationContext
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            val userId = auth.currentUser?.uid
            if (userId != null) {
                triggerRecovery(appContext, userId)
            } else {
                recoveredUserIds.clear()
            }
        }
    }

    fun triggerRecovery(context: Context, userId: String? = FirebaseAuth.getInstance().currentUser?.uid) {
        val uid = userId ?: return
        if (recoveredUserIds.contains(uid)) return

        val appContext = context.applicationContext
        scope.launch {
            try {
                recoverOrphanedUploads(appContext, uid)
                recoveredUserIds.add(uid)
            } catch (e: Exception) {
                Log.e(TAG, "Error recovering orphaned uploads for $uid: ${e.message}", e)
            }
        }
    }

    private suspend fun recoverOrphanedUploads(context: Context, userId: String) {
        withContext(Dispatchers.IO) {
            val pendingDir = File(context.filesDir, "pending_uploads")
            if (!pendingDir.exists()) return@withContext

            val metaFiles = pendingDir.listFiles { f -> f.name.endsWith(".meta") }
                ?: return@withContext
            if (metaFiles.isEmpty()) return@withContext

            Log.d(TAG, "recoverOrphanedUploads: scanning ${metaFiles.size} sidecar(s) for userId=$userId")
            val workManager = WorkManager.getInstance(context)

            metaFiles.forEach { metaFile ->
                val meta = try {
                    JSONObject(metaFile.readText())
                } catch (e: Exception) {
                    Log.e(TAG, "recoverOrphanedUploads: corrupt sidecar ${metaFile.name}, skipping")
                    return@forEach
                }

                val uploadId = meta.optString("uploadId").ifEmpty {
                    metaFile.name.removePrefix("upload_").removeSuffix(".meta")
                }
                val filePath = meta.optString("filePath")
                val mediaFile = if (filePath.isNotEmpty()) File(filePath) else File(metaFile.absolutePath.removeSuffix(".meta"))

                if (!mediaFile.exists()) {
                    metaFile.delete()
                    Log.w(TAG, "recoverOrphanedUploads: removed stale sidecar ${metaFile.name}")
                    return@forEach
                }

                val stationId = meta.optString("stationId").ifEmpty {
                    Log.e(TAG, "recoverOrphanedUploads: missing stationId in ${metaFile.name}, skipping")
                    return@forEach
                }

                // Only recover this user's uploads. Sidecars from another account stay on disk
                // and are picked up when that user signs in again (the auth listener clears
                // recoveredUserIds on sign-out).
                val ownerId = meta.optString("userId").ifEmpty { userId }
                if (ownerId != userId) {
                    Log.d(TAG, "recoverOrphanedUploads: upload $uploadId belongs to another user, skipping")
                    return@forEach
                }

                val activeWork = workManager
                    .getWorkInfosForUniqueWork("upload_$uploadId")
                    .get()
                    .filter { !it.state.isFinished }

                if (activeWork.isNotEmpty()) {
                    Log.d(TAG, "recoverOrphanedUploads: active worker exists for upload $uploadId, skipping")
                    return@forEach
                }

                Log.w(TAG, "recoverOrphanedUploads: re-enqueuing orphaned upload $uploadId for station $stationId")

                enqueueUploadRequest(
                    context = context,
                    uploadId = uploadId,
                    filePath = mediaFile.absolutePath,
                    mimeType = meta.optString("mimeType", "application/octet-stream"),
                    stationId = stationId,
                    userId = ownerId,
                    isAdmin = meta.optBoolean("isAdmin", false)
                )
            }
        }
    }

    fun enqueueUploadRequest(
        context: Context,
        uploadId: String,
        filePath: String,
        mimeType: String,
        stationId: String,
        userId: String,
        isAdmin: Boolean
    ): OneTimeWorkRequest {
        val inputData = workDataOf(
            FileUploadWorker.KEY_UPLOAD_ID to uploadId,
            FileUploadWorker.KEY_FILE_PATH to filePath,
            FileUploadWorker.KEY_MIME_TYPE to mimeType,
            FileUploadWorker.KEY_STATION_ID to stationId,
            FileUploadWorker.KEY_USER_ID to userId,
            FileUploadWorker.KEY_IS_ADMIN to isAdmin
        )

        val request = OneTimeWorkRequestBuilder<FileUploadWorker>()
            .setInputData(inputData)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag("station_upload")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "upload_$uploadId",
            ExistingWorkPolicy.REPLACE,
            request
        )

        return request
    }
}
