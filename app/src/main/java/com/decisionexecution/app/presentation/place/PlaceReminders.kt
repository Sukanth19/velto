package com.decisionexecution.app.presentation.place

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.decisionexecution.app.MainActivity
import com.decisionexecution.app.R
import com.decisionexecution.app.domain.model.Place
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.repository.PlaceRepository
import com.decisionexecution.app.domain.repository.TaskRepository
import com.decisionexecution.app.presentation.navigation.DeepLinks
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Which saved places should be watched: the ones with at least one active task waiting there */
fun placesToWatch(tasks: List<Task>, places: List<Place>): List<Place> {
    val wanted = tasks.mapNotNull { it.placeId }.toSet()
    return places.filter { it.id in wanted }
}

/**
 * Keeps a proximity alert set for each place that has tasks waiting, through the phone's own
 * location service (no Google services), following the task list like alarms do. Android checks
 * these every few minutes in the background, so a reminder can come a little after arriving.
 */
@Singleton
class PlaceReminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val taskRepository: TaskRepository,
    private val placeRepository: PlaceRepository
) {
    private val location = context.getSystemService(LocationManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Mutex()

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(taskRepository.getAllTasks(), placeRepository.places()) { tasks, places -> placesToWatch(tasks, places) }
                .collect { runCatching { sync(it, force = false) } }
        }
    }

    /** Sets every alert again: after a reboot, or once location access is granted */
    suspend fun resync() = sync(placesToWatch(taskRepository.getAllTasks().first(), placeRepository.currentPlaces()), force = true)

    private suspend fun sync(places: List<Place>, force: Boolean) = lock.withLock {
        if (!hasLocation(context)) return@withLock
        // Each entry is the place's id with where it was, so a place saved again somewhere else is set up afresh
        val watched = prefs.getStringSet(KEY_WATCHED, emptySet()).orEmpty()
        val wantedIds = places.map { it.id }.toSet()
        watched.map { it.substringBefore('@') }.filter { it !in wantedIds }.forEach(::stopWatching)
        places.forEach { place ->
            if (force || key(place) !in watched) {
                stopWatching(place.id)
                watch(place)
            }
        }
        prefs.edit { putStringSet(KEY_WATCHED, places.map(::key).toSet()) }
    }

    @SuppressLint("MissingPermission")
    private fun watch(place: Place) {
        runCatching {
            location.addProximityAlert(place.latitude, place.longitude, place.radiusMeters, NEVER_EXPIRES, alertIntent(place.id, PendingIntent.FLAG_UPDATE_CURRENT)!!)
        }
    }

    private fun stopWatching(id: String) {
        alertIntent(id, PendingIntent.FLAG_NO_CREATE)?.let { runCatching { location.removeProximityAlert(it) }; it.cancel() }
    }

    private fun key(place: Place) = "${place.id}@${place.latitude},${place.longitude},${place.radiusMeters}"

    // Mutable: Android fills in whether it's an arrival or a departure
    private fun alertIntent(placeId: String, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, PlaceReminderReceiver::class.java)
            .setAction(PlaceReminderReceiver.ACTION_PROXIMITY)
            .setData(Uri.parse("velto-place://${Uri.encode(placeId)}"))
            .putExtra(PlaceReminderReceiver.EXTRA_PLACE_ID, placeId),
        flag or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
    )

    companion object {
        private const val PREFS_NAME = "place_reminders"
        private const val KEY_WATCHED = "watched"
        private const val NEVER_EXPIRES = -1L

        fun hasLocation(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Location while Velto isn't open, which arrival reminders need; always there before Android 10 */
        fun hasBackgroundLocation(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}

/** What arriving at a place says: the place, and what's waiting there */
fun placeReminderText(place: String, tasks: List<String>): Pair<String, String>? = when (tasks.size) {
    0 -> null
    1 -> "You're at $place" to tasks.single()
    else -> "You're at $place: ${tasks.size} tasks" to tasks.take(3).joinToString(", ") + if (tasks.size > 3) " and more" else ""
}

/** Arriving at a place, and setting the alerts up again after a reboot */
@AndroidEntryPoint
class PlaceReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var reminders: PlaceReminders
    @Inject lateinit var taskRepository: TaskRepository
    @Inject lateinit var placeRepository: PlaceRepository

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_PROXIMITY -> if (intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)) {
                        arrived(context, intent.getStringExtra(EXTRA_PLACE_ID) ?: return@launch)
                    }
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> runCatching { reminders.resync() }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun arrived(context: Context, placeId: String) {
        val place = placeRepository.currentPlaces().find { it.id == placeId } ?: return
        // A weak signal can bounce in and out of the circle; once in a while is enough
        val prefs = context.getSharedPreferences("place_reminders", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("last_$placeId", 0L) < QUIET_MILLIS) return
        val tasks = taskRepository.getAllTasks().first().filter { it.placeId == placeId }
        val (title, text) = placeReminderText(place.name, tasks.map { it.title }) ?: return
        prefs.edit { putLong("last_$placeId", now) }
        // One task opens it; several open Home, where they're listed
        post(context, placeId, title, text, tasks.singleOrNull()?.let { DeepLinks.openTask(it.id) } ?: DeepLinks.HOME)
    }

    private fun post(context: Context, placeId: String, title: String, text: String, deepLink: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Place reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When you arrive somewhere with tasks waiting"
            }
        )
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context,
            placeId.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { manager.notify("place:$placeId".hashCode(), notification) }
    }

    companion object {
        const val ACTION_PROXIMITY = "com.decisionexecution.app.place.PROXIMITY"
        const val EXTRA_PLACE_ID = "placeId"
        private const val CHANNEL_ID = "place_reminders"
        private const val QUIET_MILLIS = 30 * 60_000L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
