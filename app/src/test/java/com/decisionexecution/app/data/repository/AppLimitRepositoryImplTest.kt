package com.decisionexecution.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.PendingFocusUnlock
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.presentation.applimits.isEarned
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLimitRepositoryImplTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("app_limits_test", Context.MODE_PRIVATE)

    @Before
    fun clear() = prefs.edit().clear().commit().let { }

    @Test
    fun `limits survive a restart, sorted by name, one per app`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        repo.saveLimit(AppLimit("com.yt", "YouTube", 60))
        repo.saveLimit(AppLimit("com.insta", "Instagram", 30, UnlockChallenge.BREATHE))
        repo.saveLimit(AppLimit("com.yt", "YouTube", 45))
        repo.setEnabled(true)

        val reloaded = AppLimitRepositoryImpl(prefs).settings().first()
        assertTrue(reloaded.enabled)
        assertEquals(listOf("Instagram", "YouTube"), reloaded.limits.map { it.label })
        assertEquals(45, reloaded.limitFor("com.yt")?.dailyLimitMinutes)
        assertEquals(UnlockChallenge.BREATHE, reloaded.limitFor("com.insta")?.challenge)
    }

    @Test
    fun `limits are kept within range and can be removed`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        repo.saveLimit(AppLimit("com.yt", "YouTube", 0))
        assertEquals(5, repo.currentSettings().limitFor("com.yt")?.dailyLimitMinutes)
        repo.removeLimit("com.yt")
        assertTrue(repo.currentSettings().limits.isEmpty())
        assertFalse(repo.currentSettings().active)
    }

    @Test
    fun `unlocks add up for the day and are gone the next`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        val today = LocalDate.of(2026, 11, 30)
        repo.grantUnlock("com.yt", 10, today)
        repo.grantUnlock("com.yt", 10, today)
        repo.grantUnlock("com.insta", 5, today)
        assertEquals(20, repo.bonusMinutes("com.yt", today))
        assertEquals(5, AppLimitRepositoryImpl(prefs).bonusMinutes("com.insta", today))
        assertEquals(0, repo.bonusMinutes("com.yt", today.plusDays(1)))
        repo.grantUnlock("com.yt", 15, today.plusDays(1))
        assertEquals(15, repo.bonusMinutes("com.yt", today.plusDays(1)))
    }

    @Test
    fun `unlocks are counted per app for the day`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        val today = LocalDate.of(2026, 11, 30)
        assertEquals(0, repo.unlockCount("com.yt", today))
        repo.grantUnlock("com.yt", 10, today)
        repo.grantUnlock("com.yt", 5, today)
        repo.grantUnlock("com.insta", 10, today)
        assertEquals(2, AppLimitRepositoryImpl(prefs).unlockCount("com.yt", today))
        assertEquals(1, repo.unlockCount("com.insta", today))
        assertEquals(0, repo.unlockCount("com.yt", today.plusDays(1)))
    }

    @Test
    fun `shrinking unlocks is on by default and can be turned off`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        assertTrue(repo.currentSettings().shrinkUnlocks)
        repo.setShrinkUnlocks(false)
        assertFalse(AppLimitRepositoryImpl(prefs).currentSettings().shrinkUnlocks)
    }

    @Test
    fun `weekend limits and quiet hours survive a restart`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        repo.saveLimit(AppLimit("com.yt", "YouTube", 30, weekendLimitMinutes = 90))
        repo.saveLimit(AppLimit("com.insta", "Instagram", 20))
        repo.setQuietHours(com.decisionexecution.app.domain.model.QuietHours(enabled = true, startMinute = 22 * 60, endMinute = 6 * 60))

        val reloaded = AppLimitRepositoryImpl(prefs).currentSettings()
        assertEquals(90, reloaded.limitFor("com.yt")?.weekendLimitMinutes)
        assertNull(reloaded.limitFor("com.insta")?.weekendLimitMinutes)
        assertEquals(com.decisionexecution.app.domain.model.QuietHours(true, 22 * 60, 6 * 60), reloaded.quietHours)
    }

    @Test
    fun `quiet hours are off by default`() = runTest {
        assertFalse(AppLimitRepositoryImpl(prefs).currentSettings().quietHours.enabled)
    }

    @Test
    fun `the countdown is on by default and can be turned off`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        assertTrue(repo.currentSettings().showCountdown)
        repo.setShowCountdown(false)
        assertFalse(AppLimitRepositoryImpl(prefs).currentSettings().showCountdown)
    }

    @Test
    fun `a focus challenge is remembered until it's paid out`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        val pending = PendingFocusUnlock("com.yt", 1_000L, 5)
        repo.setPendingFocusUnlock(pending)
        assertEquals(pending, AppLimitRepositoryImpl(prefs).pendingFocusUnlock().first())
        assertFalse(isEarned(pending, 4))
        assertTrue(isEarned(pending, 5))
        repo.setPendingFocusUnlock(null)
        assertNull(AppLimitRepositoryImpl(prefs).pendingFocusUnlock().first())
    }

    @Test
    fun `the breather defaults to 20 seconds and keeps a choice within range`() = runTest {
        val repo = AppLimitRepositoryImpl(prefs)
        assertEquals(20, repo.currentSettings().breatheSeconds)
        repo.setBreatheSeconds(15)
        assertEquals(15, AppLimitRepositoryImpl(prefs).currentSettings().breatheSeconds)
        repo.setBreatheSeconds(600)
        assertEquals(60, repo.currentSettings().breatheSeconds)
    }

    @Test
    fun `a damaged list reads as no limits instead of crashing`() {
        prefs.edit().putString("limits", "not json").commit()
        assertTrue(AppLimitRepositoryImpl(prefs).currentSettings().limits.isEmpty())
    }
}
