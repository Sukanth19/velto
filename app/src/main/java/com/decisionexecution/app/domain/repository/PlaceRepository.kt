package com.decisionexecution.app.domain.repository

import com.decisionexecution.app.domain.model.Place
import kotlinx.coroutines.flow.Flow

/** The user's saved places, sorted by name */
interface PlaceRepository {
    fun places(): Flow<List<Place>>
    fun currentPlaces(): List<Place>
    /** Adds the place, or replaces the one with the same id */
    suspend fun save(place: Place)
    suspend fun remove(id: String)
}
