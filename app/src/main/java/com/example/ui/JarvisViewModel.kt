package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.JarvisAiService
import com.example.ai.PlannedDeviceAction
import com.example.ai.PlannedTaskAction
import com.example.data.CommandLog
import com.example.data.DailyTask
import com.example.data.JarvisRepository
import com.example.data.TaskCategory
import com.example.data.TaskPriority
import com.example.data.UiState
import com.example.device.ActionExecutionResult
import com.example.device.DeviceRingerMode
import com.example.device.DeviceSettingsController
import com.example.device.DeviceTelemetry
import com.example.device.SpecialPermission
import com.example.device.SystemSettingsPage
import com.example.device.VolumeStream
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "JarvisVM"

data class AssistantTurnState(
    val isProcessing: Boolean = false,
    val lastTranscript: String = "",
    val lastReply: String = "Systems online. Tap the core or type a command to control settings or manage your daily tasks.",
    val executedBadges: List<ActionExecutionResult> = emptyList(),
    val errorMessage: String? = null,
    val pendingPermission: SpecialPermission? = null
)

class JarvisViewModel(
    private val repository: JarvisRepository,
    private val aiService: JarvisAiService,
    val deviceController: DeviceSettingsController,
    private val currentUserId: String
) : ViewModel() {

    val telemetry: StateFlow<DeviceTelemetry> = deviceController.telemetry

    val tasksState: StateFlow<UiState<List<DailyTask>>> = repository.observeTasks(currentUserId)
        .map<List<DailyTask>, UiState<List<DailyTask>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tasks", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load tasks."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val logsState: StateFlow<UiState<List<CommandLog>>> = repository.observeCommandLogs(currentUserId)
        .map<List<CommandLog>, UiState<List<CommandLog>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing command logs", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load command logs."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _assistantState = MutableStateFlow(AssistantTurnState())
    val assistantState: StateFlow<AssistantTurnState> = _assistantState.asStateFlow()

    private val _taskActionError = MutableStateFlow<String?>(null)
    val taskActionError: StateFlow<String?> = _taskActionError.asStateFlow()

    fun refreshTelemetry() {
        deviceController.refreshTelemetry()
    }

    fun clearAssistantError() {
        _assistantState.update { it.copy(errorMessage = null) }
    }

    fun clearTaskActionError() {
        _taskActionError.value = null
    }

    fun executeCommand(
        rawInput: String,
        onSpeakReply: (String) -> Unit
    ) {
        val transcript = rawInput.trim()
        if (transcript.isEmpty() || _assistantState.value.isProcessing) return

        viewModelScope.launch {
            _assistantState.update {
                it.copy(
                    isProcessing = true,
                    lastTranscript = transcript,
                    errorMessage = null,
                    pendingPermission = null,
                    executedBadges = emptyList()
                )
            }
            deviceController.refreshTelemetry()

            val currentTasks = (tasksState.value as? UiState.Success)?.data ?: emptyList()

            try {
                val plan = aiService.interpretCommand(
                    transcript = transcript,
                    telemetry = telemetry.value,
                    currentTasks = currentTasks
                )

                val badges = mutableListOf<ActionExecutionResult>()
                var neededPerm: SpecialPermission? = null

                for (action in plan.deviceActions) {
                    val result = executeDeviceAction(action)
                    badges += result
                    if (result.needsPermission != null && neededPerm == null) {
                        neededPerm = result.needsPermission
                    }
                }

                for (taskAction in plan.taskActions) {
                    val result = executeTaskAction(taskAction, currentTasks)
                    badges += result
                }

                val finalReply = if (neededPerm != null) {
                    "${plan.reply} Tap 'Grant ${neededPerm.label}' below to finish applying that setting."
                } else {
                    plan.reply
                }

                val summary = badges.joinToString(" • ") { it.label }.take(300)
                repository.addCommandLog(
                    userId = currentUserId,
                    transcript = transcript,
                    reply = finalReply,
                    actionSummary = summary.ifBlank { null }
                )

                _assistantState.update {
                    it.copy(
                        isProcessing = false,
                        lastReply = finalReply,
                        executedBadges = badges,
                        pendingPermission = neededPerm
                    )
                }
                deviceController.refreshTelemetry()
                onSpeakReply(finalReply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command execution failed", e)
                val message = e.localizedMessage ?: "Jarvis could not process that command."
                _assistantState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = message
                    )
                }
            }
        }
    }

    private fun executeDeviceAction(action: PlannedDeviceAction): ActionExecutionResult {
        return when (action.actionType.uppercase()) {
            "SET_FLASHLIGHT" -> deviceController.setFlashlight(action.boolValue ?: true)
            "SET_BRIGHTNESS" -> deviceController.setBrightness(action.intValue ?: 50)
            "SET_AUTO_BRIGHTNESS" -> deviceController.setAutoBrightness(action.boolValue ?: true)
            "SET_VOLUME" -> {
                val stream = parseStream(action.target)
                deviceController.setVolume(stream, action.intValue ?: 50)
            }
            "ADJUST_VOLUME" -> {
                val stream = parseStream(action.target)
                deviceController.adjustVolume(stream, action.intValue ?: 15)
            }
            "SET_RINGER_MODE" -> {
                val mode = when (action.target.trim().uppercase()) {
                    "VIBRATE" -> DeviceRingerMode.VIBRATE
                    "SILENT", "MUTE" -> DeviceRingerMode.SILENT
                    else -> DeviceRingerMode.NORMAL
                }
                deviceController.setRingerMode(mode)
            }
            "SET_DND" -> deviceController.setDoNotDisturb(action.boolValue ?: true)
            "OPEN_WIFI_PANEL" -> deviceController.openWifiPanel()
            "OPEN_BLUETOOTH_SETTINGS" -> deviceController.openBluetoothSettings()
            "OPEN_SETTINGS_PAGE" -> {
                val page = when (action.target.trim().uppercase()) {
                    "WIFI" -> SystemSettingsPage.WIFI
                    "BLUETOOTH" -> SystemSettingsPage.BLUETOOTH
                    "DISPLAY" -> SystemSettingsPage.DISPLAY
                    "SOUND" -> SystemSettingsPage.SOUND
                    "BATTERY" -> SystemSettingsPage.BATTERY
                    "LOCATION" -> SystemSettingsPage.LOCATION
                    "AIRPLANE" -> SystemSettingsPage.AIRPLANE
                    "APPS" -> SystemSettingsPage.APPS
                    else -> SystemSettingsPage.MAIN
                }
                deviceController.openSettingsPage(page)
            }
            "SET_ALARM" -> deviceController.setAlarm(
                hour = action.hour ?: 8,
                minute = action.minute ?: 0,
                label = action.stringValue.ifBlank { null }
            )
            "SET_TIMER" -> deviceController.setTimer(
                seconds = action.intValue ?: 300,
                label = action.stringValue.ifBlank { null }
            )
            else -> ActionExecutionResult("Unknown action: ${action.actionType}", succeeded = false)
        }
    }

    private suspend fun executeTaskAction(
        action: PlannedTaskAction,
        currentTasks: List<DailyTask>
    ): ActionExecutionResult {
        return when (action.actionType.uppercase()) {
            "ADD_TASK" -> {
                val title = action.title.trim()
                if (title.isEmpty()) {
                    return ActionExecutionResult("Skipped empty task", succeeded = false)
                }
                val category = TaskCategory.fromRaw(action.category)
                val priority = TaskPriority.fromRaw(action.priority)
                val res = repository.addTask(
                    userId = currentUserId,
                    title = title,
                    notes = action.notes,
                    category = category,
                    priority = priority,
                    dueTimeText = action.dueTimeText
                )
                if (res.isSuccess) {
                    ActionExecutionResult("Added: ${title.take(28)}", succeeded = true)
                } else {
                    ActionExecutionResult("Failed to add task", succeeded = false)
                }
            }

            "COMPLETE_TASK", "UNCOMPLETE_TASK" -> {
                val markDone = action.actionType.uppercase() == "COMPLETE_TASK"
                val matched = findMatchingTask(action.taskId, action.title, currentTasks)
                    ?: return ActionExecutionResult("Task not found", succeeded = false)
                val res = repository.toggleTaskCompletion(currentUserId, matched.id, markDone)
                if (res.isSuccess) {
                    ActionExecutionResult(
                        if (markDone) "Done: ${matched.title.take(24)}" else "Reopened: ${matched.title.take(22)}",
                        succeeded = true
                    )
                } else {
                    ActionExecutionResult("Failed to update task", succeeded = false)
                }
            }

            "DELETE_TASK" -> {
                val matched = findMatchingTask(action.taskId, action.title, currentTasks)
                    ?: return ActionExecutionResult("Task not found", succeeded = false)
                val res = repository.deleteTask(currentUserId, matched.id)
                if (res.isSuccess) {
                    ActionExecutionResult("Deleted: ${matched.title.take(24)}", succeeded = true)
                } else {
                    ActionExecutionResult("Failed to delete task", succeeded = false)
                }
            }

            "CLEAR_COMPLETED" -> {
                val completedIds = currentTasks.filter { it.completed }.map { it.id }
                if (completedIds.isEmpty()) {
                    return ActionExecutionResult("No completed tasks", succeeded = true)
                }
                val res = repository.clearCompletedTasks(currentUserId, completedIds)
                if (res.isSuccess) {
                    ActionExecutionResult("Cleared ${completedIds.size} completed", succeeded = true)
                } else {
                    ActionExecutionResult("Failed to clear tasks", succeeded = false)
                }
            }

            else -> ActionExecutionResult("Unsupported task action", succeeded = false)
        }
    }

    private fun findMatchingTask(
        taskId: String,
        title: String,
        tasks: List<DailyTask>
    ): DailyTask? {
        if (taskId.isNotBlank()) {
            tasks.firstOrNull { it.id == taskId }?.let { return it }
        }
        val query = title.trim().lowercase()
        if (query.isNotEmpty()) {
            tasks.firstOrNull { it.title.lowercase() == query }?.let { return it }
            tasks.firstOrNull { it.title.lowercase().contains(query) }?.let { return it }
        }
        return null
    }

    private fun parseStream(raw: String): VolumeStream {
        return when (raw.trim().uppercase()) {
            "RING", "RINGER" -> VolumeStream.RING
            "ALARM" -> VolumeStream.ALARM
            "NOTIFICATION" -> VolumeStream.NOTIFICATION
            else -> VolumeStream.MEDIA
        }
    }

    fun addTask(
        title: String,
        notes: String,
        category: TaskCategory,
        priority: TaskPriority,
        dueTimeText: String
    ) {
        viewModelScope.launch {
            val res = repository.addTask(
                userId = currentUserId,
                title = title,
                notes = notes,
                category = category,
                priority = priority,
                dueTimeText = dueTimeText
            )
            if (res.isFailure) {
                _taskActionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to add task."
            }
        }
    }

    fun updateTask(
        taskId: String,
        title: String,
        notes: String,
        category: TaskCategory,
        priority: TaskPriority,
        completed: Boolean,
        dueTimeText: String
    ) {
        viewModelScope.launch {
            val res = repository.updateTask(
                userId = currentUserId,
                taskId = taskId,
                title = title,
                notes = notes,
                category = category,
                priority = priority,
                completed = completed,
                dueTimeText = dueTimeText
            )
            if (res.isFailure) {
                _taskActionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update task."
            }
        }
    }

    fun toggleTask(task: DailyTask) {
        viewModelScope.launch {
            val res = repository.toggleTaskCompletion(currentUserId, task.id, !task.completed)
            if (res.isFailure) {
                _taskActionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to update task."
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val res = repository.deleteTask(currentUserId, taskId)
            if (res.isFailure) {
                _taskActionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete task."
            }
        }
    }

    fun clearCompletedTasks() {
        val completedIds = (tasksState.value as? UiState.Success)?.data
            ?.filter { it.completed }
            ?.map { it.id }
            .orEmpty()
        if (completedIds.isEmpty()) return
        viewModelScope.launch {
            val res = repository.clearCompletedTasks(currentUserId, completedIds)
            if (res.isFailure) {
                _taskActionError.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to clear completed tasks."
            }
        }
    }

    fun deleteCommandLog(logId: String) {
        viewModelScope.launch {
            repository.deleteCommandLog(currentUserId, logId)
        }
    }

    fun handleDirectDeviceAction(result: ActionExecutionResult) {
        if (result.needsPermission != null) {
            _assistantState.update {
                it.copy(
                    pendingPermission = result.needsPermission,
                    lastReply = "Please grant ${result.needsPermission.label} so Jarvis can apply that setting directly."
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        deviceController.release()
    }
}
