package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.JarvisAiService
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.JarvisRepository
import com.example.data.UiState
import com.example.device.DeviceSettingsController
import com.example.ui.screens.CommandHubScreen
import com.example.ui.screens.DeviceControlsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.ObsidianVoid
import com.example.voice.VoiceEngine
import com.example.voice.VoiceListenState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class JarvisTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    JARVIS(R.string.nav_jarvis, Icons.Rounded.Mic, Icons.Outlined.Mic, "tab_jarvis"),
    TASKS(R.string.nav_tasks, Icons.Rounded.Checklist, Icons.Outlined.Checklist, "tab_tasks"),
    CONTROLS(R.string.nav_controls, Icons.Rounded.Tune, Icons.Outlined.Tune, "tab_controls")
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        androidx.compose.runtime.key(user.uid) {
            JarvisWorkspace(
                currentUserId = user.uid,
                userLabel = user.displayName ?: user.email ?: "Operator"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisWorkspace(
    currentUserId: String,
    userLabel: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: JarvisViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                JarvisViewModel(
                    repository = JarvisRepository(db),
                    aiService = JarvisAiService(),
                    deviceController = DeviceSettingsController(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val taskActionError by viewModel.taskActionError.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(JarvisTab.JARVIS) }
    var showAccountMenu by remember { mutableStateOf(false) }

    lateinit var voiceEngineRef: VoiceEngine
    val voiceEngine = remember(context, viewModel) {
        VoiceEngine(context) { transcript ->
            viewModel.deviceController.pulseHaptic()
            viewModel.executeCommand(transcript) { spokenReply ->
                voiceEngineRef.speak(spokenReply)
            }
        }.also { voiceEngineRef = it }
    }

    DisposableEffect(voiceEngine) {
        onDispose {
            voiceEngine.destroy()
        }
    }

    val voiceListenState by voiceEngine.listenState.collectAsStateWithLifecycle()
    val ttsEnabled by voiceEngine.ttsEnabled.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshTelemetry()
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.deviceController.pulseHaptic()
            voiceEngine.startListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Microphone permission denied. You can still type commands below."
                )
            }
        }
    }

    val onMicTrigger: () -> Unit = {
        if (voiceListenState is VoiceListenState.Listening) {
            voiceEngine.stopListening()
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                viewModel.deviceController.pulseHaptic()
                voiceEngine.startListening()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val pendingTaskCount = (tasksState as? UiState.Success)?.data?.count { !it.completed } ?: 0

    BackHandler(enabled = currentTab != JarvisTab.JARVIS) {
        currentTab = JarvisTab.JARVIS
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(ObsidianVoid, DeepSlate, ObsidianVoid))
            )
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ObsidianVoid.copy(alpha = 0.88f),
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldPulse)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "J.A.R.V.I.S.",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = userLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ArcCyan
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { voiceEngine.toggleTts() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tts_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (ttsEnabled) {
                                    Icons.Rounded.VolumeUp
                                } else {
                                    Icons.Rounded.VolumeOff
                                },
                                contentDescription = stringResource(R.string.tts_toggle_desc),
                                tint = if (ttsEnabled) ArcCyan else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("account_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Account menu"
                                )
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sign_out)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        voiceEngine.stopSpeaking()
                                        signOut(credentialManager, scope)
                                    },
                                    modifier = Modifier.testTag("sign_out_menu_item")
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = DeepSlate,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingTaskCount = pendingTaskCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ArcCyan,
                                    selectedTextColor = ArcCyan,
                                    indicatorColor = ArcCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = DeepSlate,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        JarvisTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingTaskCount = pendingTaskCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ArcCyan,
                                    selectedTextColor = ArcCyan,
                                    indicatorColor = ArcCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        JarvisTab.JARVIS -> CommandHubScreen(
                            telemetry = telemetry,
                            assistantState = assistantState,
                            voiceListenState = voiceListenState,
                            logsState = logsState,
                            pendingTaskCount = pendingTaskCount,
                            onMicClick = onMicTrigger,
                            onSubmitCommand = { cmd ->
                                viewModel.executeCommand(cmd) { reply ->
                                    voiceEngine.speak(reply)
                                }
                            },
                            onGrantSpecialPermission = { perm ->
                                viewModel.deviceController.openSpecialPermissionSettings(perm)
                            },
                            onDeleteLog = { id -> viewModel.deleteCommandLog(id) }
                        )

                        JarvisTab.TASKS -> TasksScreen(
                            tasksState = tasksState,
                            taskActionError = taskActionError,
                            onToggleTask = { viewModel.toggleTask(it) },
                            onAddTask = { title, notes, cat, prio, due ->
                                viewModel.addTask(title, notes, cat, prio, due)
                            },
                            onUpdateTask = { id, title, notes, cat, prio, done, due ->
                                viewModel.updateTask(id, title, notes, cat, prio, done, due)
                            },
                            onDeleteTask = { viewModel.deleteTask(it) },
                            onClearCompleted = { viewModel.clearCompletedTasks() },
                            onDismissError = { viewModel.clearTaskActionError() }
                        )

                        JarvisTab.CONTROLS -> DeviceControlsScreen(
                            telemetry = telemetry,
                            deviceController = viewModel.deviceController,
                            onActionResult = { res ->
                                viewModel.handleDirectDeviceAction(res)
                                scope.launch {
                                    snackbarHostState.showSnackbar(res.label)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: JarvisTab,
    selected: Boolean,
    pendingTaskCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == JarvisTab.TASKS && pendingTaskCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = ArcCyan,
                    contentColor = ObsidianVoid
                ) {
                    Text(pendingTaskCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
    }
}
