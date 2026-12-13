package com.example.stationops.ui.dashboard

import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.stationops.data.model.Station
import com.example.stationops.data.repository.AuthRepository
import com.example.stationops.data.repository.GroupRepository
import com.example.stationops.data.repository.StationRepository
import kotlinx.coroutines.launch

enum class StationFilter(val label: String) {
    ALL("All Stations"),
    ACTIVE("Active Only"),
    LOCKED("Locked Only")
}

class DashboardViewModel : ViewModel() {
    private val stationRepo = StationRepository()
    private val authRepo = AuthRepository()
    private val groupRepo = GroupRepository()

    var stations = mutableStateOf<List<Station>>(emptyList())
    var isLoading = mutableStateOf(false)
    var errorMessage = mutableStateOf<String?>(null)
    var isRefreshing = mutableStateOf(false)

    /** True until the first load finishes; the screen shows a skeleton instead of an empty list. */
    var isInitialLoad = mutableStateOf(true)

    fun clearError() {
        errorMessage.value = null
    }

    var stationFilter = mutableStateOf(StationFilter.ALL)

    // ── Search ────────────────────────────────────────────────────────────
    var searchQuery = mutableStateOf("")

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Applies status filter → search filter → alphabetical sort.
     *
     * All three steps operate on the already-loaded in-memory list, so
     * no extra network calls are made when the query or filter changes.
     * Wrapped in derivedStateOf so the filter + sort only re-runs when the stations,
     * filter or query actually change, not on every recomposition of the screen.
     */
    val filteredStations: List<Station> by derivedStateOf {
        val statusFiltered = when (stationFilter.value) {
            StationFilter.ALL -> stations.value
            StationFilter.ACTIVE -> stations.value.filter { it.isUploadEnabled }
            StationFilter.LOCKED -> stations.value.filter { !it.isUploadEnabled }
        }
        filterStationsByQuery(statusFiltered, searchQuery.value)
            .sortedBy { it.name.lowercase() }
    }

    fun setFilter(filter: StationFilter) {
        stationFilter.value = filter
    }

    fun loadStations(isAdmin: Boolean) {
        viewModelScope.launch {
            if (!isRefreshing.value) {
                isLoading.value = true
            }
            try {
                stations.value = stationRepo.getStations(isAdmin)
            } catch (e: Exception) {
                errorMessage.value = "Error loading: ${e.message}"
                Log.e("DashboardVM", "Load Error", e)
            } finally {
                isLoading.value = false
                isRefreshing.value = false
                isInitialLoad.value = false
            }
        }
    }

    fun refreshStations(isAdmin: Boolean) {
        isRefreshing.value = true
        loadStations(isAdmin)
    }

    fun addStation(name: String) {
        val adminId = authRepo.getCurrentUserId() ?: return
        viewModelScope.launch {
            try {
                stationRepo.addStation(name, adminId)
                loadStations(true)
            } catch (e: Exception) {
                errorMessage.value = "Could not add station: ${e.message}"
                Log.e("DashboardVM", "Add Error", e)
            }
        }
    }

    fun toggleStation(station: Station) {
        viewModelScope.launch {
            try {
                val updatedList = stations.value.map {
                    if (it.id == station.id) it.copy(isUploadEnabled = !it.isUploadEnabled) else it
                }
                stations.value = updatedList
                stationRepo.toggleStationStatus(station.id, !station.isUploadEnabled)
            } catch (e: Exception) {
                loadStations(true)
                errorMessage.value = "Update failed: ${e.message}"
                Log.e("DashboardVM", "Toggle Error", e)
            }
        }
    }

    fun renameStation(stationId: String, newName: String, isAdmin: Boolean) {
        viewModelScope.launch {
            try {
                stationRepo.updateStationName(stationId, newName)
                loadStations(isAdmin)
            } catch (e: Exception) {
                errorMessage.value = "Could not rename station: ${e.message}"
                Log.e("DashboardVM", "Rename Error", e)
            }
        }
    }

    fun deleteStation(stationId: String) {
        viewModelScope.launch {
            try {
                stationRepo.deleteStation(stationId)
                groupRepo.removeStationFromAllGroups(stationId)
                loadStations(true)
            } catch (e: Exception) {
                errorMessage.value = "Delete failed: ${e.message}"
                Log.e("DashboardVM", "Delete Error", e)
            }
        }
    }

    fun logoutUser() {
        authRepo.logout()
    }
}