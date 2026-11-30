package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.device.ActionExecutionResult
import com.example.device.DeviceRingerMode
import com.example.device.DeviceSettingsController
import com.example.device.DeviceTelemetry
import com.example.device.SpecialPermission
import com.example.device.SystemSettingsPage
import com.example.device.VolumeStream
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ElevatedHudSurface
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudCardHighlight
import com.example.ui.theme.ObsidianVoid
import kotlin.math.roundToInt

@Composable
fun DeviceControlsScreen(
    telemetry: DeviceTelemetry,
    deviceController: DeviceSettingsController,
    onActionResult: (ActionExecutionResult) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Permission readiness card if Write Settings or DND access not yet granted
            if (!telemetry.canWriteSettings || !telemetry.hasDndAccess) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = AmberAlert.copy(alpha = 0.10f)
                        ),
                        border = BorderStroke(1.dp, AmberAlert.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = AmberAlert
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "SYSTEM ACCESS READY CHECK",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberAlert
                                )
                            }
                            Text(
                                text = "Grant system permissions below so Jarvis can directly adjust brightness and Do Not Disturb without opening Settings each time.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!telemetry.canWriteSettings) {
                                    Button(
                                        onClick = {
                                            deviceController.openSpecialPermissionSettings(
                                                SpecialPermission.WRITE_SETTINGS
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AmberAlert,
                                            contentColor = ObsidianVoid
                                        ),
                                        modifier = Modifier.testTag("grant_write_settings_button")
                                    ) {
                                        Text("Allow Brightness")
                                    }
                                }
                                if (!telemetry.hasDndAccess) {
                                    Button(
                                        onClick = {
                                            deviceController.openSpecialPermissionSettings(
                                                SpecialPermission.DND_ACCESS
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AmberAlert,
                                            contentColor = ObsidianVoid
                                        ),
                                        modifier = Modifier.testTag("grant_dnd_access_button")
                                    ) {
                                        Text("Allow DND")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Hardware & System Toggles Grid
            item {
                Text(
                    text = "HARDWARE & QUICK PANELS",
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcCyan
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlTile(
                            icon = if (telemetry.flashlightOn) {
                                Icons.Rounded.FlashlightOn
                            } else {
                                Icons.Rounded.FlashlightOff
                            },
                            title = "Flashlight",
                            status = if (!telemetry.flashlightAvailable) {
                                "Unavailable"
                            } else if (telemetry.flashlightOn) {
                                "Active"
                            } else {
                                "Off"
                            },
                            active = telemetry.flashlightOn,
                            onClick = {
                                onActionResult(
                                    deviceController.setFlashlight(!telemetry.flashlightOn)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("control_flashlight")
                        )
                        ControlTile(
                            icon = Icons.Rounded.DoNotDisturbOn,
                            title = "Do Not Disturb",
                            status = if (telemetry.dndEnabled) "Enabled" else "Off",
                            active = telemetry.dndEnabled,
                            onClick = {
                                onActionResult(
                                    deviceController.setDoNotDisturb(!telemetry.dndEnabled)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("control_dnd")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlTile(
                            icon = Icons.Rounded.Wifi,
                            title = "Wi-Fi Panel",
                            status = if (telemetry.wifiEnabled) "Connected / On" else "Off",
                            active = telemetry.wifiEnabled,
                            onClick = { onActionResult(deviceController.openWifiPanel()) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("control_wifi")
                        )
                        ControlTile(
                            icon = Icons.Rounded.Bluetooth,
                            title = "Bluetooth",
                            status = if (telemetry.bluetoothEnabled) "On" else "Off",
                            active = telemetry.bluetoothEnabled,
                            onClick = { onActionResult(deviceController.openBluetoothSettings()) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("control_bluetooth")
                        )
                    }
                }
            }

            // Brightness Control Card
            item {
                var sliderBrightness by remember(telemetry.brightnessPercent) {
                    mutableFloatStateOf(telemetry.brightnessPercent.toFloat())
                }
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = ElevatedHudSurface),
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Brightness6,
                                    contentDescription = null,
                                    tint = ArcCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Display Brightness",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "${sliderBrightness.roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = ArcCyan
                            )
                        }
                        Slider(
                            value = sliderBrightness,
                            onValueChange = { sliderBrightness = it },
                            onValueChangeFinished = {
                                onActionResult(
                                    deviceController.setBrightness(sliderBrightness.roundToInt())
                                )
                            },
                            valueRange = 5f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = ArcCyan,
                                activeTrackColor = ArcCyan,
                                inactiveTrackColor = HudCardHighlight
                            ),
                            modifier = Modifier.testTag("brightness_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Adaptive / Auto Brightness",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = telemetry.autoBrightness,
                                onCheckedChange = {
                                    onActionResult(deviceController.setAutoBrightness(it))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = ArcCyan
                                ),
                                modifier = Modifier.testTag("auto_brightness_switch")
                            )
                        }
                    }
                }
            }

            // Audio & Ringer Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = ElevatedHudSurface),
                    border = BorderStroke(1.dp, HudBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = ArcCyan
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Audio & Ringer Matrix",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        VolumeSliderRow(
                            label = "Media",
                            percent = telemetry.mediaVolumePercent,
                            onCommit = {
                                onActionResult(deviceController.setVolume(VolumeStream.MEDIA, it))
                            }
                        )
                        VolumeSliderRow(
                            label = "Ring",
                            percent = telemetry.ringVolumePercent,
                            onCommit = {
                                onActionResult(deviceController.setVolume(VolumeStream.RING, it))
                            }
                        )
                        VolumeSliderRow(
                            label = "Alarm",
                            percent = telemetry.alarmVolumePercent,
                            onCommit = {
                                onActionResult(deviceController.setVolume(VolumeStream.ALARM, it))
                            }
                        )

                        Text(
                            text = "Ringer Mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DeviceRingerMode.entries.forEach { mode ->
                                val icon = when (mode) {
                                    DeviceRingerMode.NORMAL -> Icons.Rounded.NotificationsActive
                                    DeviceRingerMode.VIBRATE -> Icons.Rounded.Vibration
                                    DeviceRingerMode.SILENT -> Icons.Rounded.NotificationsOff
                                }
                                FilterChip(
                                    selected = telemetry.ringerMode == mode,
                                    onClick = { onActionResult(deviceController.setRingerMode(mode)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ArcCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = ArcCyan,
                                        selectedLeadingIconColor = ArcCyan
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // System Settings Shortcuts
            item {
                Text(
                    text = "SYSTEM SETTINGS & CLOCK",
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcCyan
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlTile(
                            icon = Icons.Rounded.BatterySaver,
                            title = "Battery Saver",
                            status = "${telemetry.batteryPercent}%",
                            active = telemetry.isCharging,
                            onClick = {
                                onActionResult(
                                    deviceController.openSettingsPage(SystemSettingsPage.BATTERY)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ControlTile(
                            icon = Icons.Rounded.LocationOn,
                            title = "Location",
                            status = "System Access",
                            active = false,
                            onClick = {
                                onActionResult(
                                    deviceController.openSettingsPage(SystemSettingsPage.LOCATION)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlTile(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Display Page",
                            status = "Full Options",
                            active = false,
                            onClick = {
                                onActionResult(
                                    deviceController.openSettingsPage(SystemSettingsPage.DISPLAY)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ControlTile(
                            icon = Icons.Rounded.Alarm,
                            title = "Quick 5m Timer",
                            status = "Clock Intent",
                            active = false,
                            onClick = {
                                onActionResult(deviceController.setTimer(300, "Jarvis Timer"))
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    ControlTile(
                        icon = Icons.Rounded.Settings,
                        title = "All Android System Settings",
                        status = "Open main device settings",
                        active = false,
                        onClick = {
                            onActionResult(
                                deviceController.openSettingsPage(SystemSettingsPage.MAIN)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    percent: Int,
    onCommit: (Int) -> Unit
) {
    var value by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${value.roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = ArcCyan
            )
        }
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onCommit(value.roundToInt()) },
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = ArcCyan,
                activeTrackColor = ArcCyan,
                inactiveTrackColor = HudCardHighlight
            )
        )
    }
}

@Composable
private fun ControlTile(
    icon: ImageVector,
    title: String,
    status: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (active) ArcCyan.copy(alpha = 0.14f) else ElevatedHudSurface,
        border = BorderStroke(
            1.dp,
            if (active) ArcCyan.copy(alpha = 0.6f) else HudBorder
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) ArcCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) EmeraldPulse else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
