package com.decisionexecution.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.decisionexecution.app.domain.model.Place
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceRepositoryImplTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("places_test", Context.MODE_PRIVATE)

    @Before
    fun clear() = prefs.edit().clear().commit().let { }

    @Test
    fun `places survive a restart, sorted by name, and can be moved or removed`() = runTest {
        val repo = PlaceRepositoryImpl(prefs)
        repo.save(Place("w", "Work", 1.5, 2.5))
        repo.save(Place("h", "Home", 12.9716, 77.5946, 200f))
        repo.save(Place("w", "Work", 3.0, 4.0))

        val reloaded = PlaceRepositoryImpl(prefs).currentPlaces()
        assertEquals(listOf("Home", "Work"), reloaded.map { it.name })
        assertEquals(Place("h", "Home", 12.9716, 77.5946, 200f), reloaded[0])
        assertEquals(3.0, reloaded[1].latitude, 0.0)

        repo.remove("h")
        assertEquals(listOf("w"), PlaceRepositoryImpl(prefs).currentPlaces().map { it.id })
    }

    @Test
    fun `a damaged list reads as no places`() {
        prefs.edit().putString("places", "not json").commit()
        assertEquals(emptyList<Place>(), PlaceRepositoryImpl(prefs).currentPlaces())
    }
}
