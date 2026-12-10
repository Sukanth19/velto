package com.decisionexecution.app.domain.repository

import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.PendingFocusUnlock
import com.decisionexecution.app.domain.model.QuietHours
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Which apps have daily limits, and today's unlocks. Unlocks count for one day only; asking about
 * another day finds none.
 */
interface AppLimitRepository {
    fun settings(): Flow<AppLimitSettings>
    fun currentSettings(): AppLimitSettings
    suspend fun setEnabled(enabled: Boolean)
    /** Adds the limit, or replaces the one for the same app */
    suspend fun saveLimit(limit: AppLimit)
    suspend fun removeLimit(packageName: String)
    suspend fun setUnlockMinutes(minutes: Int)
    suspend fun setFocusMinutes(minutes: Int)
    suspend fun setBreatheSeconds(seconds: Int)
    suspend fun setShrinkUnlocks(shrink: Boolean)
    suspend fun setShowCountdown(show: Boolean)
    suspend fun setQuietHours(quietHours: QuietHours)

    /** Extra minutes unlocks have added to [packageName] on [day] */
    fun bonusMinutes(packageName: String, day: LocalDate = LocalDate.now()): Int
    /** How many unlocks [packageName] has had on [day] */
    fun unlockCount(packageName: String, day: LocalDate = LocalDate.now()): Int
    /** Adds one unlock's worth of time to [packageName] for [day], and counts it */
    suspend fun grantUnlock(packageName: String, minutes: Int, day: LocalDate = LocalDate.now())

    fun pendingFocusUnlock(): Flow<PendingFocusUnlock?>
    suspend fun setPendingFocusUnlock(pending: PendingFocusUnlock?)
}
