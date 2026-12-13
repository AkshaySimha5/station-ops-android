package com.example.stationops.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Exclude

data class Upload(
    val id: String = "",
    val url: String = "",
    val previewUrl: String = "",
    val type: String = "image",
    val uploadStatus: String = "COMPLETED",
    val uploaderId: String = "",
    val stationId: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val failedAt: Timestamp? = null,
    // Set to "BLOCKED" by older app versions on permanent failure (without uploadStatus = FAILED)
    val internalState: String = ""
) {
    /** True for uploads that failed, including ones written by older app versions. */
    @get:Exclude
    val isFailed: Boolean
        get() = uploadStatus == "FAILED" || internalState == "BLOCKED"
}