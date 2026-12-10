package com.decisionexecution.app.presentation.addedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.decisionexecution.app.domain.model.EnergyTag
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.domain.model.TaskEffort
import com.decisionexecution.app.domain.model.Recurrence
import com.decisionexecution.app.domain.model.Subtask
import com.decisionexecution.app.domain.model.Place
import com.decisionexecution.app.domain.repository.PlaceRepository
import com.decisionexecution.app.domain.repository.TaskRepository
import java.time.LocalDate
import java.time.LocalDateTime
import com.decisionexecution.app.domain.service.alarmDateFor
import com.decisionexecution.app.domain.service.QuickTask
import com.decisionexecution.app.domain.service.parseQuickTask
import com.decisionexecution.app.domain.service.defaultAlarmMinute
import com.decisionexecution.app.domain.repository.InboxRepository
import com.decisionexecution.app.domain.repository.CalendarRepository
import com.decisionexecution.app.domain.usecase.CalendarSyncUseCase
import com.decisionexecution.app.domain.usecase.CreateTaskUseCase
import com.decisionexecution.app.domain.usecase.GetEstimateCalibrationUseCase
import com.decisionexecution.app.domain.service.EstimateCalibration
import com.decisionexecution.app.domain.usecase.GetTaskByIdUseCase
import com.decisionexecution.app.domain.usecase.UpdateTaskUseCase
import com.decisionexecution.app.presentation.common.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class AddEditTaskUiState(
    val isEditing: Boolean = false,
    val title: String = "",
    val description: String = "",
    val category: TaskCategory = TaskCategory.PERSONAL,
    val urgency: Int = 3,
    val importance: Int = 3,
    val effort: TaskEffort = TaskEffort.MEDIUM,
    val energyTag: EnergyTag? = null,
    val dueDate: LocalDate? = null,
    val recurrence: Recurrence? = null,
    val estimateMinutes: Int? = null,
    /** How the user's estimates usually turn out, for the "plan for" hint; null until known */
    val calibration: EstimateCalibration? = null,
    val steps: List<Subtask> = emptyList(),
    val stepDraft: String = "",
    /** A calendar is linked in settings, so tasks with a due date can go on it */
    val calendarLinked: Boolean = false,
    /** Put this task on the linked calendar when saved; on by default for new tasks once a calendar is linked */
    val addToCalendar: Boolean = false,
    /** The alarm rings at this minute of the day on the due date; null for no alarm */
    val alarmMinute: Int? = null,
    /** Details read out of the typed title, offered to apply; null when there are none or they were waved away */
    val quick: QuickTask? = null,
    /** The user's saved places, to remind at on arrival */
    val places: List<Place> = emptyList(),
    val placeId: String? = null,
    val titleError: String? = null,
    val error: String? = null,
    val isSaved: Boolean = false
)

/**
 * ViewModel for creating or editing a task. Editing keeps the original id and creation time.
 * A task made from an inbox item starts with its text and clears the item once saved.
 */
@HiltViewModel
class AddEditTaskViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getTaskByIdUseCase: GetTaskByIdUseCase,
    private val createTaskUseCase: CreateTaskUseCase,
    private val updateTaskUseCase: UpdateTaskUseCase,
    private val inboxRepository: InboxRepository,
    private val taskRepository: TaskRepository,
    getEstimateCalibrationUseCase: GetEstimateCalibrationUseCase,
    private val calendarRepository: CalendarRepository,
    private val calendarSync: CalendarSyncUseCase,
    private val placeRepository: PlaceRepository
) : ViewModel() {

    private val taskId: String? = savedStateHandle[TASK_ID_ARG]
    private val inboxItemId: String? = savedStateHandle[INBOX_ID_ARG]
    private var original: Task? = null
    private var wasOnCalendar = false

    private val _uiState = MutableStateFlow(
        savedStateHandle.get<String>(TITLE_ARG).orEmpty().let { title ->
            AddEditTaskUiState(isEditing = taskId != null, title = title, quick = if (taskId == null) suggestion(title) else null)
        }
    )
    /** The suggestion was waved away, so it stays hidden while the title is edited further */
    private var quickDismissed = false
    val uiState: StateFlow<AddEditTaskUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            placeRepository.places().collect { places ->
                _uiState.update { state ->
                    // A place deleted meanwhile can't be picked any more
                    state.copy(places = places, placeId = state.placeId?.takeIf { id -> places.any { it.id == id } })
                }
            }
        }
        viewModelScope.launch {
            getEstimateCalibrationUseCase().collect { calibration -> _uiState.update { it.copy(calibration = calibration) } }
        }
        viewModelScope.launch {
            val linked = calendarRepository.settings().first().isLinked
            wasOnCalendar = taskId != null && calendarSync.isOnCalendar(taskId)
            // New tasks go on the calendar by default; an edited one keeps whatever it had
            _uiState.update { it.copy(calendarLinked = linked, addToCalendar = if (taskId == null) linked else wasOnCalendar) }
        }
        if (taskId != null) {
            viewModelScope.launch {
                val task = getTaskByIdUseCase(taskId).first()
                if (task == null) {
                    _uiState.update { it.copy(error = "Task not found") }
                    return@launch
                }
                original = task
                _uiState.update {
                    it.copy(
                        title = task.title,
                        description = task.description.orEmpty(),
                        category = task.category,
                        urgency = task.urgency,
                        importance = task.importance,
                        effort = task.effort,
                        energyTag = task.energyTag,
                        dueDate = task.dueDate,
                        recurrence = task.recurrence,
                        estimateMinutes = task.estimateMinutes,
                        alarmMinute = task.alarmMinute,
                        placeId = task.placeId?.takeIf { id -> it.places.isEmpty() || it.places.any { p -> p.id == id } },
                        steps = taskRepository.getSubtasks(task.id).first()
                    )
                }
            }
        }
    }

    fun onTitleChange(value: String) = _uiState.update {
        if (value.isBlank()) quickDismissed = false
        it.copy(title = value, titleError = null, quick = if (it.isEditing || quickDismissed) null else suggestion(value))
    }

    fun onPlaceChange(placeId: String?) = _uiState.update { it.copy(placeId = placeId) }

    /** Saves where the phone is as a place with [name], and picks it for this task */
    fun onSavePlace(name: String, latitude: Double, longitude: Double) {
        val place = Place(UUID.randomUUID().toString(), name.trim(), latitude, longitude)
        viewModelScope.launch {
            placeRepository.save(place)
            _uiState.update { it.copy(placeId = place.id) }
        }
    }

    fun onRemovePlace(placeId: String) {
        viewModelScope.launch { placeRepository.remove(placeId) }
    }

    /** Fills the form from what the title said, and takes those words out of it */
    fun onApplyQuick() = _uiState.update { state ->
        val quick = state.quick ?: return@update state
        state.copy(
            title = quick.title,
            dueDate = quick.dueDate ?: state.dueDate,
            alarmMinute = quick.alarmMinute ?: state.alarmMinute,
            recurrence = quick.recurrence ?: state.recurrence,
            category = quick.category ?: state.category,
            urgency = quick.urgency ?: state.urgency,
            importance = quick.importance ?: state.importance,
            estimateMinutes = quick.estimateMinutes ?: state.estimateMinutes,
            placeId = quick.placeName?.let { name -> state.places.find { it.name.equals(name, ignoreCase = true) }?.id } ?: state.placeId,
            quick = null
        )
    }

    fun onDismissQuick() {
        quickDismissed = true
        _uiState.update { it.copy(quick = null) }
    }
    fun onDescriptionChange(value: String) = _uiState.update { it.copy(description = value) }
    fun onCategoryChange(value: TaskCategory) = _uiState.update { it.copy(category = value) }
    fun onUrgencyChange(value: Int) = _uiState.update { it.copy(urgency = value.coerceIn(1, 5)) }
    fun onImportanceChange(value: Int) = _uiState.update { it.copy(importance = value.coerceIn(1, 5)) }
    fun onEffortChange(value: TaskEffort) = _uiState.update { it.copy(effort = value) }
    fun onEnergyTagChange(value: EnergyTag?) = _uiState.update { it.copy(energyTag = value) }
    fun onDueDateChange(value: LocalDate?) = _uiState.update { state ->
        // An alarm needs a day to ring on, so clearing the date (with nothing repeating) turns it off
        val keepAlarm = value != null || state.recurrence != null
        state.copy(dueDate = value, alarmMinute = if (keepAlarm) state.alarmMinute else null)
    }
    fun onRecurrenceChange(value: Recurrence?) = _uiState.update { it.copy(recurrence = value) }
    fun onEstimateChange(value: Int?) = _uiState.update { it.copy(estimateMinutes = value) }
    fun onStepDraftChange(value: String) = _uiState.update { it.copy(stepDraft = value) }
    fun onAddToCalendarChange(value: Boolean) = _uiState.update { it.copy(addToCalendar = value) }

    /**
     * Turning the alarm on picks a sensible time, and for a task with no date, the next day that
     * time comes round, so there's always a day for it to ring on.
     */
    fun onAlarmChange(on: Boolean, now: LocalDateTime = LocalDateTime.now()) = _uiState.update { state ->
        if (!on) return@update state.copy(alarmMinute = null)
        val minute = state.alarmMinute ?: defaultAlarmMinute(now, state.dueDate)
        state.copy(alarmMinute = minute, dueDate = state.dueDate ?: alarmDateFor(now, minute))
    }

    fun onAlarmTimeChange(minuteOfDay: Int, now: LocalDateTime = LocalDateTime.now()) = _uiState.update { state ->
        state.copy(alarmMinute = minuteOfDay, dueDate = state.dueDate ?: alarmDateFor(now, minuteOfDay))
    }

    fun onAddStep() {
        val title = _uiState.value.stepDraft.trim()
        if (title.isEmpty()) return
        _uiState.update {
            it.copy(steps = it.steps + Subtask(UUID.randomUUID().toString(), taskId.orEmpty(), title, false, it.steps.size), stepDraft = "")
        }
    }

    fun onRemoveStep(stepId: String) = _uiState.update { state -> state.copy(steps = state.steps.filterNot { it.id == stepId }) }

    fun onSave() {
        val state = _uiState.value
        if (state.title.isBlank()) {
            _uiState.update { it.copy(titleError = "Title is required") }
            return
        }
        viewModelScope.launch {
            try {
                val existing = original
                val task = Task(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    title = state.title.trim(),
                    description = state.description.trim().ifEmpty { null },
                    category = state.category,
                    urgency = state.urgency,
                    importance = state.importance,
                    effort = state.effort,
                    energyTag = state.energyTag,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    // A repeating task needs a date to repeat from; start today. So does an alarm, to ring on
                    dueDate = state.dueDate
                        ?: state.alarmMinute?.let { alarmDateFor(LocalDateTime.now(), it) }
                        ?: LocalDate.now().takeIf { state.recurrence != null },
                    recurrence = state.recurrence,
                    estimateMinutes = state.estimateMinutes,
                    // Editing doesn't wipe the dodge history or a snooze
                    dodges = existing?.dodges ?: 0,
                    snoozedUntil = existing?.snoozedUntil,
                    alarmMinute = state.alarmMinute,
                    placeId = state.placeId
                )
                if (existing != null) updateTaskUseCase(task) else createTaskUseCase(task)
                // Also catches a step typed but never added with the + button
                val pending = state.stepDraft.trim().takeIf { it.isNotEmpty() }
                    ?.let { Subtask(UUID.randomUUID().toString(), task.id, it, false, state.steps.size) }
                val steps = state.steps + listOfNotNull(pending)
                if (steps.isNotEmpty() || existing != null) taskRepository.replaceSubtasks(task.id, steps)
                inboxItemId?.let { inboxRepository.delete(it) }
                syncCalendar(task, state)
                _uiState.update { it.copy(isSaved = true) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.toUserMessage("save the task")) }
            }
        }
    }

    /** The task is saved either way; the calendar only gets a copy */
    private suspend fun syncCalendar(task: Task, state: AddEditTaskUiState) {
        if (!state.calendarLinked) return
        when {
            state.addToCalendar && task.dueDate != null -> calendarSync.add(task)
            wasOnCalendar -> calendarSync.remove(task.id)
        }
    }

    fun onErrorShown() = _uiState.update { it.copy(error = null) }

    private fun suggestion(title: String): QuickTask? =
        parseQuickTask(title, placeNames = placeRepository.currentPlaces().map { it.name }).takeIf { it.hasDetails && it.title.isNotBlank() }

    companion object {
        const val TASK_ID_ARG = "taskId"
        const val TITLE_ARG = "title"
        const val INBOX_ID_ARG = "inboxId"
    }
}
