package com.decisionexecution.app.domain.model

/**
 * Somewhere the user saved by standing in it, like Home or Work. Tasks tied to it remind on
 * arrival. Only the coordinates are kept, on the phone.
 */
data class Place(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = DEFAULT_RADIUS_METERS
) {
    companion object {
        /** Big enough to catch arriving even with a rough fix, small enough to mean "here" */
        const val DEFAULT_RADIUS_METERS = 150f
        val SUGGESTED_NAMES = listOf("Home", "Work", "School", "Gym")
    }
}
