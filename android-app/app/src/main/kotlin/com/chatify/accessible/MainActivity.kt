package com.chatify.accessible

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chatify.accessible.data.FirebaseKeys
import com.chatify.accessible.data.MainTab
import com.chatify.accessible.notify.MessengerNotificationService
import com.chatify.accessible.notify.NotificationHelper
import com.chatify.accessible.ui.MessengerViewModel
import com.chatify.accessible.ui.screens.ActiveCallScreen
import com.chatify.accessible.ui.screens.AdminPanelScreen
import com.chatify.accessible.ui.screens.AuthScreen
import com.chatify.accessible.ui.screens.ChatScreen
import com.chatify.accessible.ui.screens.IncomingCallDialog
import com.chatify.accessible.ui.screens.InfoListScreen
import com.chatify.accessible.ui.screens.MainTabsScreen
import com.chatify.accessible.ui.screens.ServerDiagnosticsDialog
import com.chatify.accessible.ui.screens.SubmitFeedbackDialog
import com.chatify.accessible.ui.theme.AccessibleMessengerTheme
import com.chatify.accessible.webrtc.CallPhase

class MainActivity : ComponentActivity() {
    private val viewModel: MessengerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
        handleIncomingIntent(intent)
        setContent {
            AccessibleMessengerTheme {
                AccessibleMessengerRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        MessengerNotificationService.isAppInForeground = true
    }

    override fun onPause() {
        super.onPause()
        MessengerNotificationService.isAppInForeground = false
    }

    private fun handleIncomingIntent(intent: Intent?) {
        intent ?: return
        val callAction = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ACTION)
        val caller = intent.getStringExtra(NotificationHelper.EXTRA_CALL_CALLER) ?: ""
        val roomId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ROOM) ?: ""
        if (callAction == NotificationHelper.ACTION_ACCEPT && caller.isNotBlank() && roomId.isNotBlank()) {
            viewModel.acceptIncomingCallDirect(caller, roomId)
            return
        }
        val openPeer = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_PEER)
        if (!openPeer.isNullOrBlank()) {
            viewModel.openPrivateChat(openPeer)
            return
        }
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_UPDATE, false)) {
            viewModel.checkForUpdates()
            return
        }
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_PUBLIC, false)) {
            viewModel.selectTab(MainTab.PUBLIC)
        }
    }
}

@Composable
private fun AccessibleMessengerRoot(viewModel: MessengerViewModel) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val micGranted = result[Manifest.permission.RECORD_AUDIO] == true
        if (!micGranted) {
            viewModel.announceOnMain("Microphone permission is required for voice notes and calls.")
        }
    }

    fun ensureAudioPermission(onGranted: () -> Unit) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            onGranted()
        } else {
            val perms = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }.toTypedArray()
            audioPermissionLauncher.launch(perms)
        }
    }

    // Active WebRTC Call takes full screen
    if (callState.phase != CallPhase.IDLE && callState.phase != CallPhase.ENDED) {
        BackHandler {
            (context as? Activity)?.moveTaskToBack(true)
        }
        ActiveCallScreen(
            state = callState,
            onToggleMute = viewModel.webRtcManager::toggleMute,
            onToggleSpeaker = viewModel.webRtcManager::toggleSpeaker,
            onEndCall = viewModel::endActiveCall
        )
        return
    }

    if (!state.isLoggedIn) {
        AuthScreen(
            initialUsername = viewModel.savedUsername,
            initialPassword = viewModel.savedPassword,
            initialRemember = viewModel.savedRememberMe,
            isLoading = state.isAuthLoading,
            errorMessage = state.authError,
            onLogin = { u, p, remember, isReg -> viewModel.login(u, p, remember, isReg) }
        )
        return
    }

    BackHandler {
        when {
            state.showFeedbackDialog -> viewModel.setShowFeedbackDialog(false)
            state.showDiagnosticsDialog -> viewModel.dismissDiagnostics()
            state.showNewChatPicker -> viewModel.setShowNewChatPicker(false)
            state.showCreateGroupDialog -> viewModel.setShowCreateGroupDialog(false)
            state.updateManifest != null && !state.isDownloadingUpdate -> viewModel.dismissUpdateDialog()
            state.showAdminPanel -> viewModel.closeAdminPanel()
            state.activeInfoPage != null -> viewModel.closeInfoPage()
            state.activePrivatePeer != null -> viewModel.closePrivateChat()
            state.activeGroup != null -> viewModel.closeGroupChat()
            state.selectedTab != MainTab.HOME -> viewModel.selectTab(MainTab.HOME)
            else -> (context as? Activity)?.moveTaskToBack(true)
        }
    }

    when {
        state.showAdminPanel -> {
            AdminPanelScreen(
                users = state.adminUsers,
                feedbacks = state.feedbacks,
                maintenanceState = state.maintenanceState,
                onBack = viewModel::closeAdminPanel,
                onRefresh = viewModel::refreshAdminDashboard,
                onBanUser = viewModel::adminBanUser,
                onResetPassword = viewModel::adminResetPassword,
                onBroadcast = viewModel::adminBroadcast,
                onClearPublicLobby = viewModel::adminClearPublicLobby,
                onToggleMaintenance = viewModel::adminToggleMaintenance,
                onReplyFeedback = viewModel::adminReplyToFeedback,
                onDeleteFeedback = viewModel::adminDeleteFeedback
            )
        }
        state.activeInfoPage != null -> {
            InfoListScreen(
                page = state.activeInfoPage!!,
                onBack = viewModel::closeInfoPage
            )
        }
        state.activePrivatePeer != null -> {
            val peer = state.activePrivatePeer!!
            ChatScreen(
                title = peer,
                subtitle = "Private Chat",
                currentUsername = state.currentUsername,
                isAdminMode = state.isAdminMode,
                messages = state.privateMessages,
                isRecording = isRecording,
                playbackState = playbackState,
                onBack = viewModel::closePrivateChat,
                onStartCall = { ensureAudioPermission { viewModel.startOutgoingCall(peer) } },
                onSendText = { viewModel.sendPrivateText(peer, it) },
                onStartRecording = { ensureAudioPermission { viewModel.startVoiceRecording() } },
                onStopAndSendRecording = {
                    viewModel.stopAndSendVoiceNote(
                        targetPath = FirebaseKeys.chatPath(state.currentUsername, peer),
                        recipient = peer
                    )
                },
                onCancelRecording = viewModel::cancelVoiceRecording,
                onTogglePlayVoice = { msg -> viewModel.togglePlayVoiceMessage(msg) },
                onSeekVoice = viewModel.voiceManager::seekTo,
                onJumpVoice = viewModel.voiceManager::jumpBy,
                onReactMessage = { msg, emoji -> viewModel.reactToMessage(FirebaseKeys.chatPath(state.currentUsername, peer), msg, emoji) },
                onDeleteMessage = { msg -> viewModel.deleteMessage(FirebaseKeys.chatPath(state.currentUsername, peer), msg) }
            )
        }
        state.activeGroup != null -> {
            val group = state.activeGroup!!
            ChatScreen(
                title = group.name,
                subtitle = group.description.ifBlank { "Community Group" },
                currentUsername = state.currentUsername,
                isAdminMode = state.isAdminMode,
                messages = state.groupMessages,
                isRecording = isRecording,
                playbackState = playbackState,
                onBack = viewModel::closeGroupChat,
                onStartCall = { ensureAudioPermission { viewModel.startGroupCall(group) } },
                onSendText = { viewModel.sendGroupText(group, it) },
                onStartRecording = { ensureAudioPermission { viewModel.startVoiceRecording() } },
                onStopAndSendRecording = {
                    viewModel.stopAndSendVoiceNote(
                        targetPath = FirebaseKeys.groupMessagesPath(group.id),
                        groupId = group.id
                    )
                },
                onCancelRecording = viewModel::cancelVoiceRecording,
                onTogglePlayVoice = { msg -> viewModel.togglePlayVoiceMessage(msg) },
                onSeekVoice = viewModel.voiceManager::seekTo,
                onJumpVoice = viewModel.voiceManager::jumpBy,
                onReactMessage = { msg, emoji -> viewModel.reactToMessage(FirebaseKeys.groupMessagesPath(group.id), msg, emoji) },
                onDeleteMessage = { msg -> viewModel.deleteMessage(FirebaseKeys.groupMessagesPath(group.id), msg) }
            )
        }
        else -> {
            MainTabsScreen(
                state = state,
                isRecording = isRecording,
                playbackState = playbackState,
                onSelectTab = viewModel::selectTab,
                onRefresh = {
                    viewModel.refreshDirectoryAndGroups()
                    viewModel.refreshPublicFeed()
                    viewModel.refreshRecentConversations()
                    viewModel.refreshCallsData()
                },
                onOpenPrivateChat = viewModel::openPrivateChat,
                onOpenGroup = viewModel::openGroupChat,
                onOpenNewChatPicker = { viewModel.setShowNewChatPicker(true) },
                onDismissNewChatPicker = { viewModel.setShowNewChatPicker(false) },
                onOpenCreateGroup = { viewModel.setShowCreateGroupDialog(true) },
                onDismissCreateGroup = { viewModel.setShowCreateGroupDialog(false) },
                onCreateGroup = viewModel::createGroup,
                onSendPublicText = viewModel::sendPublicText,
                onStartRecording = { ensureAudioPermission { viewModel.startVoiceRecording() } },
                onStopAndSendPublicVoice = { viewModel.stopAndSendVoiceNote(targetPath = "data/public_feed") },
                onCancelRecording = viewModel::cancelVoiceRecording,
                onTogglePlayVoice = { msg -> viewModel.togglePlayVoiceMessage(msg) },
                onSeekVoice = viewModel.voiceManager::seekTo,
                onJumpVoice = viewModel.voiceManager::jumpBy,
                onReactPublicMessage = { msg, emoji -> viewModel.reactToMessage("data/public_feed", msg, emoji) },
                onDeletePublicMessage = { msg -> viewModel.deleteMessage("data/public_feed", msg) },
                onJoinGroupCall = { room -> ensureAudioPermission { viewModel.joinActiveGroupCall(room) } },
                onCallBackPeer = { peer -> ensureAudioPermission { viewModel.startOutgoingCall(peer) } },
                onClearCallLogs = viewModel::clearAllCallLogs,
                onOpenInfoPage = viewModel::openInfoPage,
                onOpenFeedback = { viewModel.setShowFeedbackDialog(true) },
                onOpenDiagnostics = viewModel::openDiagnostics,
                onOpenAdminPanel = viewModel::openAdminPanel,
                onToggleNotifySound = viewModel::setNotifySoundEnabled,
                onToggleNotifyVibrate = viewModel::setNotifyVibrateEnabled,
                onToggleNotifyPublic = viewModel::setNotifyPublicLobbyEnabled,
                onCheckUpdates = viewModel::checkForUpdates,
                onLogout = viewModel::logout
            )
        }
    }

    // Incoming Call Dialog overlay
    state.incomingCall?.let { sig ->
        IncomingCallDialog(
            signal = sig,
            onAccept = { ensureAudioPermission { viewModel.acceptIncomingCall() } },
            onDecline = viewModel::declineIncomingCall
        )
    }

    // Feedback Dialog overlay
    if (state.showFeedbackDialog) {
        SubmitFeedbackDialog(
            onSubmit = viewModel::submitFeedback,
            onDismiss = { viewModel.setShowFeedbackDialog(false) }
        )
    }

    // Server Diagnostics Dialog overlay
    if (state.showDiagnosticsDialog) {
        ServerDiagnosticsDialog(
            result = state.diagnosticResult,
            isRunning = state.isDiagnosticsRunning,
            onRetest = viewModel::openDiagnostics,
            onDismiss = viewModel::dismissDiagnostics
        )
    }

    // Update Available Dialog overlay (with APK download & FileProvider installer)
    state.updateManifest?.let { manifest ->
        AlertDialog(
            onDismissRequest = { if (!state.isDownloadingUpdate) viewModel.dismissUpdateDialog() },
            title = { Text("Update Available: v${manifest.version}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(manifest.changelog.ifBlank { "A newer version is available." })
                    if (state.isDownloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { (state.updateDownloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Downloading update: ${state.updateDownloadProgress} percent"
                                }
                        )
                        Text("Downloading APK: ${state.updateDownloadProgress}%")
                    }
                    if (state.downloadedApkPath != null && !state.isDownloadingUpdate) {
                        Text(
                            "Download complete! Tap Install to update Accessible Messenger.",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    state.updateDownloadError?.let { err ->
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(err, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                when {
                    state.isDownloadingUpdate -> TextButton(onClick = viewModel::cancelApkUpdateDownload) {
                        Text("Cancel")
                    }
                    state.downloadedApkPath != null -> Button(onClick = viewModel::installDownloadedApk) {
                        Text("Install Update")
                    }
                    else -> Button(onClick = viewModel::startApkUpdateDownload) {
                        Text("Update Now")
                    }
                }
            },
            dismissButton = {
                if (!state.isDownloadingUpdate) {
                    TextButton(onClick = viewModel::dismissUpdateDialog) { Text("Later") }
                }
            }
        )
    }
}
