package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CommandLog
import com.example.data.UiState
import com.example.device.DeviceTelemetry
import com.example.device.SpecialPermission
import com.example.ui.AssistantTurnState
import com.example.ui.components.ArcReactorOrb
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ElevatedHudSurface
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudCardHighlight
import com.example.ui.theme.ObsidianVoid
import com.example.voice.VoiceListenState

private val QUICK_PROMPTS = listOf(
    "Turn on flashlight",
    "Set media volume to 40%",
    "Add task: Prepare project review at 5 PM",
    "Set brightness to 70%",
    "Open Wi-Fi controls",
    "Set a 5 minute timer"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandHubScreen(
    telemetry: DeviceTelemetry,
    assistantState: AssistantTurnState,
    voiceListenState: VoiceListenState,
    logsState: UiState<List<CommandLog>>,
    pendingTaskCount: Int,
    onMicClick: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onGrantSpecialPermission: (SpecialPermission) -> Unit,
    onDeleteLog: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var commandText by remember { mutableStateOf("") }
    val isListening = voiceListenState is VoiceListenState.Listening
    val rmsDb = (voiceListenState as? VoiceListenState.Listening)?.rmsDb ?: 0f
    val partialTranscript = (voiceListenState as? VoiceListenState.Listening)?.partialText.orEmpty()
    val voiceError = (voiceListenState as? VoiceListenState.Error)?.message

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Telemetry strip
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryBadge(
                            icon = if (telemetry.isCharging) {
                                Icons.Rounded.BatteryChargingFull
                            } else {
                                Icons.Rounded.BatteryStd
                            },
                            label = "${telemetry.batteryPercent}%",
                            active = telemetry.isCharging
                        )
                        TelemetryBadge(
                            icon = Icons.Rounded.VolumeUp,
                            label = "Media ${telemetry.mediaVolumePercent}%",
                            active = telemetry.mediaVolumePercent > 0
                        )
                        TelemetryBadge(
                            icon = Icons.Rounded.FlashlightOn,
                            label = if (telemetry.flashlightOn) "Torch ON" else "Torch OFF",
                            active = telemetry.flashlightOn
                        )
                        TelemetryBadge(
                            icon = Icons.Rounded.CheckCircle,
                            label = "$pendingTaskCount Pending",
                            active = pendingTaskCount > 0
                        )
                    }
                }

                // Voice Orb Centerpiece
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ArcReactorOrb(
                            isListening = isListening,
                            isProcessing = assistantState.isProcessing,
                            rmsDb = rmsDb,
                            onClick = onMicClick
                        )

                        AnimatedVisibility(visible = isListening && partialTranscript.isNotBlank()) {
                            Text(
                                text = "“$partialTranscript”",
                                style = MaterialTheme.typography.titleMedium,
                                color = EmeraldPulse,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }

                        AnimatedVisibility(visible = voiceError != null) {
                            Text(
                                text = voiceError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberAlert,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }

                // Jarvis Response / Active Turn Card
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = ElevatedHudSurface),
                        border = BorderStroke(
                            1.dp,
                            if (assistantState.errorMessage != null) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                            } else {
                                ArcCyan.copy(alpha = 0.35f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("jarvis_response_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (assistantState.isProcessing) {
                                        "JARVIS // PROCESSING"
                                    } else {
                                        "JARVIS // RESPONSE"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ArcCyan
                                )
                                if (assistantState.lastTranscript.isNotBlank()) {
                                    Text(
                                        text = "“${assistantState.lastTranscript}”",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 200.dp)
                                    )
                                }
                            }

                            if (assistantState.isProcessing) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = ArcCyan,
                                    trackColor = HudCardHighlight
                                )
                            }

                            val displayText = assistantState.errorMessage ?: assistantState.lastReply
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (assistantState.errorMessage != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )

                            if (assistantState.executedBadges.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    assistantState.executedBadges.forEach { badge ->
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = if (badge.succeeded) {
                                                EmeraldPulse.copy(alpha = 0.14f)
                                            } else {
                                                AmberAlert.copy(alpha = 0.14f)
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (badge.succeeded) {
                                                    EmeraldPulse.copy(alpha = 0.45f)
                                                } else {
                                                    AmberAlert.copy(alpha = 0.45f)
                                                }
                                            )
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(
                                                    horizontal = 10.dp,
                                                    vertical = 5.dp
                                                )
                                            ) {
                                                Icon(
                                                    imageVector = if (badge.succeeded) {
                                                        Icons.Rounded.CheckCircle
                                                    } else {
                                                        Icons.Rounded.ErrorOutline
                                                    },
                                                    contentDescription = null,
                                                    tint = if (badge.succeeded) EmeraldPulse else AmberAlert,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = badge.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            assistantState.pendingPermission?.let { permission ->
                                Button(
                                    onClick = { onGrantSpecialPermission(permission) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberAlert,
                                        contentColor = ObsidianVoid
                                    ),
                                    modifier = Modifier.testTag("grant_special_permission_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Grant ${permission.label}")
                                }
                            }
                        }
                    }
                }

                // Quick Voice/Text Command Chips
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "QUICK COMMANDS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QUICK_PROMPTS.forEach { prompt ->
                                AssistChip(
                                    onClick = { onSubmitCommand(prompt) },
                                    enabled = !assistantState.isProcessing,
                                    label = { Text(prompt, style = MaterialTheme.typography.bodySmall) },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = HudCardHighlight,
                                        labelColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    border = BorderStroke(1.dp, HudBorder)
                                )
                            }
                        }
                    }
                }

                // Recent Command History
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "RECENT COMMAND LOG",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                when (logsState) {
                    is UiState.Loading -> {
                        item {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = ArcCyan,
                                trackColor = HudCardHighlight
                            )
                        }
                    }
                    is UiState.Error -> {
                        item {
                            Text(
                                text = logsState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    is UiState.Success -> {
                        if (logsState.data.isEmpty()) {
                            item {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = ElevatedHudSurface.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, HudBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No voice commands logged yet. Try tapping a quick command or speaking to Jarvis.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(logsState.data, key = { it.id }) { log ->
                                CommandLogRow(
                                    log = log,
                                    onDelete = { onDeleteLog(log.id) }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Command Input Bar
            Surface(
                color = ElevatedHudSurface,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, HudBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    OutlinedTextField(
                        value = commandText,
                        onValueChange = { commandText = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.voice_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (commandText.isNotBlank() && !assistantState.isProcessing) {
                                    onSubmitCommand(commandText)
                                    commandText = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ArcCyan,
                            unfocusedBorderColor = HudBorder,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (commandText.isNotBlank() && !assistantState.isProcessing) {
                                onSubmitCommand(commandText)
                                commandText = ""
                            }
                        },
                        enabled = commandText.isNotBlank() && !assistantState.isProcessing,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send command",
                            tint = if (commandText.isNotBlank()) ArcCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (active) ArcCyan.copy(alpha = 0.12f) else ElevatedHudSurface,
        border = BorderStroke(
            1.dp,
            if (active) ArcCyan.copy(alpha = 0.45f) else HudBorder
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) ArcCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CommandLogRow(
    log: CommandLog,
    onDelete: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = ElevatedHudSurface,
        border = BorderStroke(1.dp, HudBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "“${log.transcript}”",
                    style = MaterialTheme.typography.titleSmall,
                    color = ArcCyan
                )
                Text(
                    text = log.reply,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (log.actionSummary.isNotBlank()) {
                    Text(
                        text = log.actionSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldPulse
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete log entry",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
