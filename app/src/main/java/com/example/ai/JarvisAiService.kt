package com.example.ai

import android.util.Log
import com.example.data.DailyTask
import com.example.device.DeviceTelemetry
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "JarvisAiService"

data class PlannedDeviceAction(
    val actionType: String,
    val target: String = "",
    val boolValue: Boolean? = null,
    val intValue: Int? = null,
    val hour: Int? = null,
    val minute: Int? = null,
    val stringValue: String = ""
)

data class PlannedTaskAction(
    val actionType: String,
    val taskId: String = "",
    val title: String = "",
    val notes: String = "",
    val category: String = "GENERAL",
    val priority: String = "MEDIUM",
    val dueTimeText: String = ""
)

data class JarvisActionPlan(
    val reply: String,
    val deviceActions: List<PlannedDeviceAction>,
    val taskActions: List<PlannedTaskAction>
)

class JarvisAiService {
    private val responseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Concise, helpful Jarvis spoken reply confirming actions or answering the user."
            ),
            "deviceActions" to Schema.array(
                description = "Device settings actions requested by the user.",
                items = Schema.obj(
                    properties = mapOf(
                        "actionType" to Schema.enumeration(
                            values = listOf(
                                "SET_FLASHLIGHT",
                                "SET_BRIGHTNESS",
                                "SET_AUTO_BRIGHTNESS",
                                "SET_VOLUME",
                                "ADJUST_VOLUME",
                                "SET_RINGER_MODE",
                                "SET_DND",
                                "OPEN_WIFI_PANEL",
                                "OPEN_BLUETOOTH_SETTINGS",
                                "OPEN_SETTINGS_PAGE",
                                "SET_ALARM",
                                "SET_TIMER"
                            ),
                            description = "Type of mobile device control action."
                        ),
                        "target" to Schema.string(
                            description = "Target stream (MEDIA, RING, ALARM, NOTIFICATION), ringer mode (NORMAL, VIBRATE, SILENT), or settings page (WIFI, BLUETOOTH, DISPLAY, SOUND, BATTERY, LOCATION, AIRPLANE, APPS, MAIN)."
                        ),
                        "boolValue" to Schema.boolean(
                            description = "Boolean value for toggles like flashlight, auto-brightness, or DND."
                        ),
                        "intValue" to Schema.integer(
                            description = "Integer percentage (0-100) for brightness/volume, delta (-100..100) for ADJUST_VOLUME, or duration in seconds for SET_TIMER."
                        ),
                        "hour" to Schema.integer(
                            description = "24-hour value (0-23) for SET_ALARM."
                        ),
                        "minute" to Schema.integer(
                            description = "Minute value (0-59) for SET_ALARM."
                        ),
                        "stringValue" to Schema.string(
                            description = "Optional label for alarm or timer."
                        )
                    ),
                    optionalProperties = listOf(
                        "target",
                        "boolValue",
                        "intValue",
                        "hour",
                        "minute",
                        "stringValue"
                    )
                )
            ),
            "taskActions" to Schema.array(
                description = "Daily task management actions requested by the user.",
                items = Schema.obj(
                    properties = mapOf(
                        "actionType" to Schema.enumeration(
                            values = listOf(
                                "ADD_TASK",
                                "COMPLETE_TASK",
                                "UNCOMPLETE_TASK",
                                "DELETE_TASK",
                                "CLEAR_COMPLETED"
                            ),
                            description = "Type of daily task operation."
                        ),
                        "taskId" to Schema.string(
                            description = "Existing task ID from the provided task list when completing, uncompleting, or deleting a task."
                        ),
                        "title" to Schema.string(
                            description = "Task title for ADD_TASK, or fallback title match."
                        ),
                        "notes" to Schema.string(
                            description = "Optional notes for ADD_TASK."
                        ),
                        "category" to Schema.enumeration(
                            values = listOf("WORK", "PERSONAL", "HEALTH", "ERRANDS", "GENERAL"),
                            description = "Task category for ADD_TASK."
                        ),
                        "priority" to Schema.enumeration(
                            values = listOf("HIGH", "MEDIUM", "LOW"),
                            description = "Task priority for ADD_TASK."
                        ),
                        "dueTimeText" to Schema.string(
                            description = "Optional due time label such as '5:00 PM' or 'Tomorrow morning'."
                        )
                    ),
                    optionalProperties = listOf(
                        "taskId",
                        "title",
                        "notes",
                        "category",
                        "priority",
                        "dueTimeText"
                    )
                )
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = this@JarvisAiService.responseSchema
                temperature = 0.2f
            },
            systemInstruction = content {
                text(
                    """
                    You are Jarvis, an intelligent, crisp, reliable Android voice assistant that controls mobile device settings and manages the user's daily tasks.
                    Rules:
                    - Parse the user's command into exact deviceActions and taskActions.
                    - A single utterance may contain multiple device actions and/or task actions (e.g., "turn on flashlight, lower media volume to 20%, and add task Buy coffee").
                    - For ADJUST_VOLUME, use negative intValue to lower/decrease (e.g. -20) and positive intValue to raise/increase (e.g. +20).
                    - For SET_VOLUME, target must be one of MEDIA, RING, ALARM, NOTIFICATION. Default to MEDIA if unspecified.
                    - For SET_RINGER_MODE, target must be NORMAL, VIBRATE, or SILENT.
                    - For OPEN_SETTINGS_PAGE, target must be one of WIFI, BLUETOOTH, DISPLAY, SOUND, BATTERY, LOCATION, AIRPLANE, APPS, MAIN.
                    - For Wi-Fi toggle/open requests, use OPEN_WIFI_PANEL. For Bluetooth requests, use OPEN_BLUETOOTH_SETTINGS.
                    - For COMPLETE_TASK, UNCOMPLETE_TASK, or DELETE_TASK, match the closest task from the provided current tasks list and supply its exact taskId (and title).
                    - If the user asks about their tasks, status, or general questions without modifying anything, return empty arrays for deviceActions and taskActions and answer clearly in reply.
                    - Keep `reply` concise (1-2 natural spoken sentences), polite, and accurate.
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun interpretCommand(
        transcript: String,
        telemetry: DeviceTelemetry,
        currentTasks: List<DailyTask>
    ): JarvisActionPlan {
        val taskContext = if (currentTasks.isEmpty()) {
            "None"
        } else {
            currentTasks.take(30).joinToString("\n") { task ->
                "- id=${task.id} | title=\"${task.title}\" | completed=${task.completed} | priority=${task.priority} | category=${task.category} | due=\"${task.dueTimeText}\""
            }
        }

        val prompt = """
            Current device telemetry:
            - Media volume: ${telemetry.mediaVolumePercent}%, Ring volume: ${telemetry.ringVolumePercent}%, Alarm volume: ${telemetry.alarmVolumePercent}%
            - Ringer mode: ${telemetry.ringerMode.name}, Do Not Disturb: ${telemetry.dndEnabled}
            - Brightness: ${telemetry.brightnessPercent}% (auto=${telemetry.autoBrightness})
            - Flashlight: ${if (telemetry.flashlightOn) "ON" else "OFF"} (available=${telemetry.flashlightAvailable})
            - Wi-Fi enabled: ${telemetry.wifiEnabled}, Bluetooth enabled: ${telemetry.bluetoothEnabled}
            - Battery: ${telemetry.batteryPercent}% (charging=${telemetry.isCharging})

            Current daily tasks:
            $taskContext

            User command: "$transcript"
        """.trimIndent()

        return try {
            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            val rawJson = response.text
                ?: throw IllegalStateException("Jarvis returned an empty response.")
            parsePlan(rawJson)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini request timed out", e)
            throw IllegalStateException("Jarvis timed out after 60 seconds. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini command interpretation failed", e)
            throw e
        }
    }

    private fun parsePlan(jsonString: String): JarvisActionPlan {
        val root = JSONObject(jsonString)
        val reply = root.optString("reply", "Done.")
        val deviceArray = root.optJSONArray("deviceActions") ?: JSONArray()
        val taskArray = root.optJSONArray("taskActions") ?: JSONArray()

        val deviceActions = buildList {
            for (i in 0 until deviceArray.length()) {
                val obj = deviceArray.optJSONObject(i) ?: continue
                add(
                    PlannedDeviceAction(
                        actionType = obj.optString("actionType"),
                        target = obj.optString("target"),
                        boolValue = if (obj.has("boolValue") && !obj.isNull("boolValue")) {
                            obj.optBoolean("boolValue")
                        } else {
                            null
                        },
                        intValue = if (obj.has("intValue") && !obj.isNull("intValue")) {
                            obj.optInt("intValue")
                        } else {
                            null
                        },
                        hour = if (obj.has("hour") && !obj.isNull("hour")) {
                            obj.optInt("hour")
                        } else {
                            null
                        },
                        minute = if (obj.has("minute") && !obj.isNull("minute")) {
                            obj.optInt("minute")
                        } else {
                            null
                        },
                        stringValue = obj.optString("stringValue")
                    )
                )
            }
        }

        val taskActions = buildList {
            for (i in 0 until taskArray.length()) {
                val obj = taskArray.optJSONObject(i) ?: continue
                add(
                    PlannedTaskAction(
                        actionType = obj.optString("actionType"),
                        taskId = obj.optString("taskId"),
                        title = obj.optString("title"),
                        notes = obj.optString("notes"),
                        category = obj.optString("category", "GENERAL"),
                        priority = obj.optString("priority", "MEDIUM"),
                        dueTimeText = obj.optString("dueTimeText")
                    )
                )
            }
        }

        return JarvisActionPlan(
            reply = reply,
            deviceActions = deviceActions,
            taskActions = taskActions
        )
    }
}
