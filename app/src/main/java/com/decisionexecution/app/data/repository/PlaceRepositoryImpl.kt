package com.decisionexecution.app.data.repository

import android.content.SharedPreferences
import androidx.core.content.edit
import com.decisionexecution.app.domain.model.Place
import com.decisionexecution.app.domain.repository.PlaceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Plain shared preferences, which Android backup leaves out (see data_extraction_rules.xml):
 * where someone lives stays on this phone.
 */
class PlaceRepositoryImpl(private val prefs: SharedPreferences) : PlaceRepository {

    private val places = MutableStateFlow(read())

    override fun places(): Flow<List<Place>> = places.asStateFlow()

    override fun currentPlaces(): List<Place> = places.value

    override suspend fun save(place: Place) = change { list -> list.filterNot { it.id == place.id } + place }

    override suspend fun remove(id: String) = change { list -> list.filterNot { it.id == id } }

    @Synchronized
    private fun change(edit: (List<Place>) -> List<Place>) {
        val list = edit(places.value)
        val sorted = list.sortedBy { it.name.lowercase() }
        prefs.edit {
            putString(KEY_PLACES, JSONArray().apply {
                sorted.forEach { p ->
                    put(
                        JSONObject().put("id", p.id).put("name", p.name)
                            .put("lat", p.latitude).put("lng", p.longitude).put("radius", p.radiusMeters.toDouble())
                    )
                }
            }.toString())
        }
        places.value = sorted
    }

    // A damaged entry is skipped rather than losing the rest
    private fun read(): List<Place> {
        val array = runCatching { JSONArray(prefs.getString(KEY_PLACES, null) ?: "[]") }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                Place(o.getString("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lng"), o.optDouble("radius", Place.DEFAULT_RADIUS_METERS.toDouble()).toFloat())
            }.getOrNull()
        }
    }

    companion object {
        const val PREFS_NAME = "places"
        private const val KEY_PLACES = "places"
    }
}
