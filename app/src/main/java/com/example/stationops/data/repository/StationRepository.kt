package com.example.stationops.data.repository

import android.util.Log
import com.example.stationops.data.model.Station
import com.example.stationops.data.model.Upload
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.tasks.await

class StationRepository {
    private val db = FirebaseFirestore.getInstance()
    private val storage = FirebaseStorage.getInstance()

    suspend fun getStations(isAdmin: Boolean): List<Station> {
        val collection = db.collection("stations")
        val snapshot = if (isAdmin) {
            collection.get().await()
        } else {
            collection.whereEqualTo("isUploadEnabled", true).get().await()
        }
        return snapshot.toObjects(Station::class.java).sortedBy { it.name.lowercase() }
    }

    suspend fun addStation(name: String, adminId: String) {
        val ref = db.collection("stations").document()
        val station = Station(id = ref.id, name = name, isUploadEnabled = true, createdBy = adminId)
        ref.set(station).await()
    }

    suspend fun toggleStationStatus(stationId: String, isEnabled: Boolean) {
        db.collection("stations").document(stationId)
            .update("isUploadEnabled", isEnabled)
            .await()
    }

    suspend fun updateStationName(stationId: String, newName: String) {
        db.collection("stations").document(stationId)
            .update("name", newName.trim())
            .await()
    }

    suspend fun deleteStation(stationId: String) {
        db.collection("stations").document(stationId).delete().await()
    }

    suspend fun getUploads(stationId: String): List<Upload> {
        val snapshot = db.collection("uploads")
            .whereEqualTo("stationId", stationId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .get()
            .await()
        return snapshot.documents.mapNotNull { doc ->
            val upload = doc.toObject(Upload::class.java)
            upload?.copy(id = doc.id)
        }
    }

    suspend fun deleteFile(upload: Upload) {
        // Delete full media from Storage
        try {
            if (upload.url.isNotEmpty()) {
                val storageRef = storage.getReferenceFromUrl(upload.url)
                storageRef.delete().await()
            }
        } catch (e: Exception) {
            Log.w("StationRepo", "Storage delete failed: ${e.message}")
        }

        // Delete preview from Storage
        try {
            if (upload.previewUrl.isNotEmpty()) {
                val previewRef = storage.getReferenceFromUrl(upload.previewUrl)
                previewRef.delete().await()
            }
        } catch (e: Exception) {
            Log.w("StationRepo", "Preview delete failed: ${e.message}")
        }

        if (upload.id.isNotEmpty()) {
            db.collection("uploads").document(upload.id).delete().await()
        } else {
            throw Exception("Cannot delete: File ID is missing")
        }
    }
}
