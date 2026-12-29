package com.chatify.accessible.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chatify.accessible.data.ActiveGroupCallRoom
import com.chatify.accessible.data.AdminUserItem
import com.chatify.accessible.data.AppConfig
import com.chatify.accessible.data.CallLogEntry
import com.chatify.accessible.data.CallSignal
import com.chatify.accessible.data.ChatMessage
import com.chatify.accessible.data.DiagnosticResult
import com.chatify.accessible.data.DirectoryUser
import com.chatify.accessible.data.FeedbackItem
import com.chatify.accessible.data.FirebaseKeys
import com.chatify.accessible.data.FirebaseRtdbClient
import com.chatify.accessible.data.GroupInfo
import com.chatify.accessible.data.InboxEntry
import com.chatify.accessible.data.InfoPage
import com.chatify.accessible.data.MainTab
import com.chatify.accessible.data.MaintenanceState
import com.chatify.accessible.data.PreferencesStore
import com.chatify.accessible.data.RecentConversation
import com.chatify.accessible.data.VersionManifest
import com.chatify.accessible.media.PlaybackState
import com.chatify.accessible.media.VoiceNoteManager
import com.chatify.accessible.notify.CallRingtonePlayer
import com.chatify.accessible.notify.MessengerNotificationService
import com.chatify.accessible.notify.NotificationHelper
import com.chatify.accessible.update.ApkUpdater
import com.chatify.accessible.webrtc.ActiveCallUiState
import java.io.File
import com.chatify.accessible.webrtc.CallPhase
import com.chatify.accessible.webrtc.WebRtcCallManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MessengerUiState(
    val isLoggedIn: Boolean = false,
    val isAuthLoading: Boolean = false,
    val authError: String? = null,
    val currentUsername: String = "",
    val selectedTab: MainTab = MainTab.HOME,
    val directoryUsers: List<DirectoryUser> = emptyList(),
    val recentConversations: List<RecentConversation> = emptyList(),
    val publicMessages: List<ChatMessage> = emptyList(),
    val groups: List<GroupInfo> = emptyList(),
    val activePrivatePeer: String? = null,
    val privateMessages: List<ChatMessage> = emptyList(),
    val activeGroup: GroupInfo? = null,
    val groupMessages: List<ChatMessage> = emptyList(),
    val activeInfoPage: InfoPage? = null,
    val incomingCall: CallSignal? = null,
    val updateManifest: VersionManifest? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Int = 0,
    val updateDownloadError: String? = null,
    val downloadedApkPath: String? = null,
    val showNewChatPicker: Boolean = false,
    val showCreateGroupDialog: Boolean = false,
    // Phase 2: Admin, Feedback, Maintenance & Diagnostics
    val isAdminMode: Boolean = false,
    val showAdminPanel: Boolean = false,
    val showFeedbackDialog: Boolean = false,
    val showDiagnosticsDialog: Boolean = false,
    val adminUsers: List<AdminUserItem> = emptyList(),
    val feedbacks: List<FeedbackItem> = emptyList(),
    val maintenanceState: MaintenanceState = MaintenanceState(),
    val diagnosticResult: DiagnosticResult? = null,
    val isDiagnosticsRunning: Boolean = false,
    // Phase 3: Notifications & Ringtones
    val notifySoundEnabled: Boolean = true,
    val notifyVibrateEnabled: Boolean = true,
    val notifyPublicLobbyEnabled: Boolean = false,
    // Phase 4: Call Logs & Active Group Calls
    val callLogs: List<CallLogEntry> = emptyList(),
    val activeGroupCalls: List<ActiveGroupCallRoom> = emptyList()
)

class MessengerViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = PreferencesStore(appContext)
    private val firebase = FirebaseRtdbClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    val voiceManager = VoiceNoteManager(appContext)
    private val apkUpdater = ApkUpdater(appContext)
    private var updateDownloadJob: Job? = null
    val webRtcManager = WebRtcCallManager(
        context = appContext,
        firebase = firebase,
        onAnnounce = { msg -> announceOnMain(msg) }
    )

    private val _uiState = MutableStateFlow(MessengerUiState())
    val uiState: StateFlow<MessengerUiState> = _uiState.asStateFlow()

    val isRecording: StateFlow<Boolean> = voiceManager.isRecording
    val playbackState: StateFlow<PlaybackState> = voiceManager.playbackState
    val callState: StateFlow<ActiveCallUiState> = webRtcManager.callState

    private var presenceJob: Job? = null
    private var publicStreamJob: Job? = null
    private var privateStreamJob: Job? = null
    private var groupStreamJob: Job? = null
    private var callSignalJob: Job? = null
    private var directoryRefreshJob: Job? = null

    val savedUsername: String get() = prefs.savedUsername
    val savedPassword: String get() = prefs.savedPassword
    val savedRememberMe: Boolean get() = prefs.rememberMe

    init {
        _uiState.update {
            it.copy(
                notifySoundEnabled = prefs.notifySoundEnabled,
                notifyVibrateEnabled = prefs.notifyVibrateEnabled,
                notifyPublicLobbyEnabled = prefs.notifyPublicLobbyEnabled
            )
        }
        NotificationHelper.ensureChannels(appContext)
        // Instant offline-first session restore: stay logged in until user explicitly logs out
        val savedUser = prefs.savedUsername
        if (savedUser.isNotBlank() && (prefs.isSessionActive || prefs.rememberMe)) {
            val isAdmin = savedUser.equals(AppConfig.GHOST_ADMIN_USER, ignoreCase = true)
            _uiState.update {
                it.copy(
                    isLoggedIn = true,
                    currentUsername = savedUser,
                    isAdminMode = isAdmin,
                    selectedTab = MainTab.HOME
                )
            }
            startBackgroundSync(savedUser)
            if (isAdmin) refreshAdminDashboard()
        }
    }

    fun announceOnMain(message: String) {
        mainHandler.post {
            AccessibilityUtils.announce(appContext, message)
        }
    }

    fun login(
        username: String,
        password: String,
        rememberMe: Boolean,
        isRegister: Boolean,
        autoLogin: Boolean = false
    ) {
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        if (cleanUser.length < 2) {
            _uiState.update { it.copy(authError = "Username must be at least 2 characters.") }
            return
        }
        if (cleanPass.length < 3) {
            _uiState.update { it.copy(authError = "Password must be at least 3 characters.") }
            return
        }

        _uiState.update { it.copy(isAuthLoading = true, authError = null) }
        viewModelScope.launch {
            val isGhostAdmin = cleanUser.equals(AppConfig.GHOST_ADMIN_USER, ignoreCase = true) &&
                AppConfig.verifyAdminPassword(cleanPass)

            // Enforce Maintenance Mode for regular users
            if (!isGhostAdmin) {
                val maint = firebase.fetchMaintenanceState()
                if (maint.active) {
                    val msg = maint.message.ifBlank { "Server is temporarily undergoing maintenance." }
                    _uiState.update { it.copy(isAuthLoading = false, authError = "Maintenance Mode: $msg") }
                    announceOnMain("Server is in maintenance mode.")
                    return@launch
                }
            }

            val allUsers = firebase.fetchAllUsers()
            val existing = allUsers.find { it.name.equals(cleanUser, ignoreCase = true) }

            // Enforce Ban Check for regular users
            val nowSec = System.currentTimeMillis() / 1000L
            if (!isGhostAdmin && existing != null && existing.banUntil > nowSec) {
                val reason = existing.banReason.ifBlank { "Violation of community guidelines." }
                val label = if (existing.banUntil >= 2_000_000_000L) "permanently banned" else {
                    val mins = ((existing.banUntil - nowSec) / 60L).coerceAtLeast(1L)
                    "banned for $mins more minute(s)"
                }
                _uiState.update { it.copy(isAuthLoading = false, authError = "Your account is $label. Reason: $reason") }
                announceOnMain("Account is $label.")
                return@launch
            }

            if (isRegister && !isGhostAdmin) {
                if (existing != null) {
                    _uiState.update { it.copy(isAuthLoading = false, authError = "Username already exists. Try logging in.") }
                    announceOnMain("Username already exists.")
                    return@launch
                }
                val ok = firebase.registerOrUpdateUser(cleanUser, cleanPass)
                if (!ok) {
                    _uiState.update { it.copy(isAuthLoading = false, authError = "Network error while creating account.") }
                    return@launch
                }
            } else if (!isGhostAdmin) {
                if (existing != null && existing.password.isNotBlank() && existing.password != cleanPass && !autoLogin) {
                    _uiState.update { it.copy(isAuthLoading = false, authError = "Incorrect password for $cleanUser.") }
                    announceOnMain("Incorrect password.")
                    return@launch
                }
                if (existing == null) {
                    firebase.registerOrUpdateUser(cleanUser, cleanPass)
                } else {
                    firebase.updatePresence(existing.name.ifBlank { cleanUser }, true)
                }
            }

            val resolvedName = if (isGhostAdmin) AppConfig.GHOST_ADMIN_USER else {
                existing?.name?.ifBlank { cleanUser } ?: cleanUser
            }
            prefs.saveCredentials(resolvedName, cleanPass, remember = true)
            prefs.isSessionActive = true
            _uiState.update {
                it.copy(
                    isLoggedIn = true,
                    isAuthLoading = false,
                    authError = null,
                    currentUsername = resolvedName,
                    isAdminMode = isGhostAdmin,
                    selectedTab = MainTab.HOME
                )
            }
            announceOnMain(
                if (isGhostAdmin) "Logged in with Ghost Admin access."
                else "Welcome, $resolvedName. Connected to Accessible Messenger."
            )
            startBackgroundSync(resolvedName)
            if (isGhostAdmin) refreshAdminDashboard()
        }
    }

    private fun startBackgroundSync(username: String) {
        stopBackgroundSync()
        MessengerNotificationService.start(appContext, username)

        // Presence heartbeat every 30s
        presenceJob = viewModelScope.launch {
            while (isActive) {
                firebase.updatePresence(username, true)
                delay(30_000L)
            }
        }

        // Refresh user directory + groups + recent chats every 25s
        directoryRefreshJob = viewModelScope.launch {
            refreshDirectoryAndGroups()
            refreshRecentConversations()
            while (isActive) {
                delay(25_000L)
                refreshDirectoryAndGroups()
                refreshRecentConversations()
            }
        }

        // Public lobby SSE real-time stream
        publicStreamJob = viewModelScope.launch {
            refreshPublicFeed()
            firebase.observeChanges("data/public_feed").collect {
                refreshPublicFeed()
            }
        }

        // Incoming call signal SSE real-time stream
        val myKey = FirebaseKeys.cleanKey(username)
        callSignalJob = viewModelScope.launch {
            firebase.observeChanges("data/call_signals/$myKey").collect {
                val signal = firebase.getCallSignal(username)
                if (signal != null) {
                    handleCallSignal(signal)
                }
            }
        }
    }

    private suspend fun handleCallSignal(signal: CallSignal) {
        val me = _uiState.value.currentUsername
        val nowSec = System.currentTimeMillis() / 1000L
        if (signal.timestamp > 0 && nowSec - signal.timestamp > 60L) {
            firebase.clearCallSignal(me)
            return
        }
        when (signal.type.lowercase()) {
            "incoming" -> {
                if (webRtcManager.callState.value.phase == CallPhase.IDLE) {
                    _uiState.update { it.copy(incomingCall = signal) }
                    CallRingtonePlayer.startRinging(
                        context = appContext,
                        playSound = prefs.notifySoundEnabled,
                        vibrate = prefs.notifyVibrateEnabled
                    )
                    NotificationHelper.showIncomingCallNotification(
                        context = appContext,
                        caller = signal.caller,
                        roomId = signal.roomId
                    )
                    announceOnMain("Incoming voice call from ${signal.caller}.")
                }
            }
            "accepted" -> {
                CallRingtonePlayer.stop()
                NotificationHelper.cancelIncomingCallNotification(appContext)
                announceOnMain("${signal.caller} accepted your call. Connecting.")
            }
            "declined" -> {
                CallRingtonePlayer.stop()
                NotificationHelper.cancelIncomingCallNotification(appContext)
                firebase.clearCallSignal(me)
                webRtcManager.endCall(clearRemote = true, notifyUser = false)
                announceOnMain("${signal.caller} declined your call.")
            }
            "ended" -> {
                CallRingtonePlayer.stop()
                NotificationHelper.cancelIncomingCallNotification(appContext)
                firebase.clearCallSignal(me)
                _uiState.update { it.copy(incomingCall = null) }
                webRtcManager.endCall(clearRemote = false, notifyUser = true)
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                activePrivatePeer = null,
                activeGroup = null,
                activeInfoPage = null
            )
        }
        when (tab) {
            MainTab.PUBLIC -> viewModelScope.launch { refreshPublicFeed() }
            MainTab.CALLS -> refreshCallsData()
            MainTab.LOUNGE -> viewModelScope.launch { refreshDirectoryAndGroups() }
            MainTab.HOME -> viewModelScope.launch { refreshRecentConversations() }
            MainTab.YOU -> Unit
        }
    }

    fun refreshDirectoryAndGroups() {
        viewModelScope.launch {
            val me = _uiState.value.currentUsername.lowercase()
            val allUsers = firebase.fetchAllUsers()
            val onlineMap = firebase.fetchOnlineUsersMap()
            val groups = firebase.fetchGroups()

            val merged = allUsers
                .filter { !it.name.equals(me, ignoreCase = true) }
                .distinctBy { it.name.lowercase() }
                .map { u ->
                    DirectoryUser(
                        username = u.name,
                        isOnline = onlineMap.containsKey(u.name.trim().lowercase()),
                        lastSeen = u.lastSeen,
                        bio = u.bio
                    )
                }
                .sortedWith(compareByDescending<DirectoryUser> { it.isOnline }.thenBy { it.username.lowercase() })

            _uiState.update { it.copy(directoryUsers = merged, groups = groups) }
        }
    }

    fun refreshPublicFeed() {
        viewModelScope.launch {
            val msgs = firebase.fetchMessages("data/public_feed")
            _uiState.update { it.copy(publicMessages = msgs) }
        }
    }

    fun refreshRecentConversations() {
        viewModelScope.launch {
            val me = _uiState.value.currentUsername
            if (me.isBlank()) return@launch
            val onlineMap = firebase.fetchOnlineUsersMap()
            val inboxEntries = firebase.fetchInbox(me)
            val recents = inboxEntries.map { entry ->
                RecentConversation(
                    peerName = entry.peer,
                    lastMessage = if (entry.isVoice) "Voice note (${entry.duration}s)" else entry.preview,
                    time = entry.time,
                    timestamp = entry.timestamp,
                    isOnline = onlineMap.containsKey(entry.peer.trim().lowercase())
                )
            }.toMutableList()

            // Include local saved contacts that don't have an inbox entry yet
            val existingPeers = recents.map { it.peerName.lowercase() }.toSet()
            prefs.getContacts().forEach { peer ->
                if (peer.lowercase() !in existingPeers) {
                    recents.add(
                        RecentConversation(
                            peerName = peer,
                            lastMessage = "Tap to start chatting",
                            time = "",
                            timestamp = 0L,
                            isOnline = onlineMap.containsKey(peer.trim().lowercase())
                        )
                    )
                }
            }
            recents.sortByDescending { it.timestamp }
            _uiState.update { it.copy(recentConversations = recents) }
        }
    }

    fun openPrivateChat(peerName: String) {
        val cleanPeer = peerName.trim()
        if (cleanPeer.isBlank()) return
        prefs.addContact(cleanPeer)
        _uiState.update {
            it.copy(
                activePrivatePeer = cleanPeer,
                activeGroup = null,
                activeInfoPage = null,
                showNewChatPicker = false,
                privateMessages = emptyList()
            )
        }
        val me = _uiState.value.currentUsername
        val path = FirebaseKeys.chatPath(me, cleanPeer)
        privateStreamJob?.cancel()
        privateStreamJob = viewModelScope.launch {
            val initial = firebase.fetchMessages(path)
            _uiState.update { it.copy(privateMessages = initial) }
            firebase.observeChanges(path).collect {
                val updated = firebase.fetchMessages(path)
                val prevCount = _uiState.value.privateMessages.size
                _uiState.update { it.copy(privateMessages = updated) }
                if (updated.size > prevCount) {
                    val last = updated.last()
                    if (!last.sender.equals(me, ignoreCase = true)) {
                        announceOnMain("New message from ${last.sender}: ${if (last.isVoice) "Voice note" else last.text}")
                    }
                }
            }
        }
    }

    fun closePrivateChat() {
        privateStreamJob?.cancel()
        privateStreamJob = null
        voiceManager.stopPlayback()
        _uiState.update { it.copy(activePrivatePeer = null) }
        refreshRecentConversations()
    }

    fun openGroupChat(group: GroupInfo) {
        _uiState.update {
            it.copy(
                activeGroup = group,
                activePrivatePeer = null,
                activeInfoPage = null,
                groupMessages = emptyList()
            )
        }
        val path = FirebaseKeys.groupMessagesPath(group.id)
        groupStreamJob?.cancel()
        groupStreamJob = viewModelScope.launch {
            val initial = firebase.fetchMessages(path)
            _uiState.update { it.copy(groupMessages = initial) }
            firebase.observeChanges(path).collect {
                val updated = firebase.fetchMessages(path)
                _uiState.update { it.copy(groupMessages = updated) }
            }
        }
    }

    fun closeGroupChat() {
        groupStreamJob?.cancel()
        groupStreamJob = null
        voiceManager.stopPlayback()
        _uiState.update { it.copy(activeGroup = null) }
    }

    fun sendPublicText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val msg = buildTextMessage(clean)
        _uiState.update { it.copy(publicMessages = it.publicMessages + msg) }
        viewModelScope.launch {
            firebase.sendMessage("data/public_feed", msg)
            announceOnMain("Message sent to Public Lobby.")
        }
    }

    fun sendPrivateText(peerName: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val me = _uiState.value.currentUsername
        val msg = buildTextMessage(clean, recipient = peerName)
        _uiState.update { it.copy(privateMessages = it.privateMessages + msg) }
        viewModelScope.launch {
            firebase.sendMessage(FirebaseKeys.chatPath(me, peerName), msg)
            // Update lightweight ~100-byte inbox pointers for 0-data SSE notifications
            firebase.putInboxEntry(
                ownerUsername = peerName,
                peerUsername = me,
                entry = InboxEntry(
                    sender = me,
                    peer = me,
                    preview = clean,
                    isVoice = false,
                    duration = 0,
                    time = msg.time,
                    timestamp = msg.timestamp
                )
            )
            firebase.putInboxEntry(
                ownerUsername = me,
                peerUsername = peerName,
                entry = InboxEntry(
                    sender = me,
                    peer = peerName,
                    preview = clean,
                    isVoice = false,
                    duration = 0,
                    time = msg.time,
                    timestamp = msg.timestamp
                )
            )
        }
    }

    fun sendGroupText(group: GroupInfo, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val msg = buildTextMessage(clean, groupId = group.id)
        _uiState.update { it.copy(groupMessages = it.groupMessages + msg) }
        viewModelScope.launch {
            firebase.sendMessage(FirebaseKeys.groupMessagesPath(group.id), msg)
        }
    }

    fun deleteMessage(targetPath: String, message: ChatMessage) {
        if (message.id.isBlank()) {
            announceOnMain("Cannot delete this message yet. Refresh and try again.")
            return
        }
        when {
            targetPath == "data/public_feed" -> _uiState.update { it.copy(publicMessages = it.publicMessages.filterNot { m -> m.id == message.id }) }
            targetPath.startsWith("data/chats/") -> _uiState.update { it.copy(privateMessages = it.privateMessages.filterNot { m -> m.id == message.id }) }
            else -> _uiState.update { it.copy(groupMessages = it.groupMessages.filterNot { m -> m.id == message.id }) }
        }
        viewModelScope.launch {
            val ok = firebase.deleteMessage(targetPath, message.id)
            announceOnMain(if (ok) "Message deleted." else "Failed to delete message.")
        }
    }

    fun reactToMessage(targetPath: String, message: ChatMessage, reaction: String) {
        if (message.id.isBlank()) return
        val updater: (List<ChatMessage>) -> List<ChatMessage> = { list ->
            list.map { if (it.id == message.id) it.copy(reaction = reaction) else it }
        }
        when {
            targetPath == "data/public_feed" -> _uiState.update { it.copy(publicMessages = updater(it.publicMessages)) }
            targetPath.startsWith("data/chats/") -> _uiState.update { it.copy(privateMessages = updater(it.privateMessages)) }
            else -> _uiState.update { it.copy(groupMessages = updater(it.groupMessages)) }
        }
        viewModelScope.launch {
            firebase.reactToMessage(targetPath, message.id, reaction)
            announceOnMain("Reacted with $reaction.")
        }
    }

    fun startVoiceRecording() {
        val error = voiceManager.startRecording()
        if (error == null) {
            announceOnMain("Recording voice note. Tap stop to send.")
        } else {
            announceOnMain("Microphone error: $error")
        }
    }

    fun stopAndSendVoiceNote(targetPath: String, recipient: String = "", groupId: String = "") {
        val encoded = voiceManager.stopRecordingAndEncode() ?: run {
            announceOnMain("Recording failed or too short.")
            return
        }
        val (b64, durationSec, sizeKb) = encoded
        val msg = ChatMessage(
            id = "v_${System.currentTimeMillis()}",
            sender = _uiState.value.currentUsername,
            recipient = recipient,
            groupId = groupId,
            text = "Voice Note (${durationSec}s, ${sizeKb}KB)",
            isVoice = true,
            audio = b64,
            duration = durationSec,
            sizeKb = sizeKb,
            time = currentTimeLabel(),
            timestamp = System.currentTimeMillis() / 1000L
        )
        when {
            recipient.isNotBlank() -> _uiState.update { it.copy(privateMessages = it.privateMessages + msg) }
            groupId.isNotBlank() -> _uiState.update { it.copy(groupMessages = it.groupMessages + msg) }
            else -> _uiState.update { it.copy(publicMessages = it.publicMessages + msg) }
        }
        viewModelScope.launch {
            firebase.sendMessage(targetPath, msg)
            if (recipient.isNotBlank()) {
                val me = _uiState.value.currentUsername
                firebase.putInboxEntry(
                    ownerUsername = recipient,
                    peerUsername = me,
                    entry = InboxEntry(
                        sender = me,
                        peer = me,
                        preview = "Voice note (${durationSec}s)",
                        isVoice = true,
                        duration = durationSec,
                        time = msg.time,
                        timestamp = msg.timestamp
                    )
                )
                firebase.putInboxEntry(
                    ownerUsername = me,
                    peerUsername = recipient,
                    entry = InboxEntry(
                        sender = me,
                        peer = recipient,
                        preview = "Voice note (${durationSec}s)",
                        isVoice = true,
                        duration = durationSec,
                        time = msg.time,
                        timestamp = msg.timestamp
                    )
                )
            }
            announceOnMain("Voice note sent (${durationSec} seconds).")
        }
    }

    fun cancelVoiceRecording() {
        voiceManager.cancelRecording()
        announceOnMain("Voice recording cancelled.")
    }

    fun togglePlayVoiceMessage(message: ChatMessage) {
        if (message.audio.isNotBlank()) {
            voiceManager.togglePlayBase64(message.id, message.audio)
            return
        }
        if (message.audioId.isNotBlank()) {
            announceOnMain("Loading voice note...")
            viewModelScope.launch {
                val b64 = firebase.fetchVaultAudio(message.audioId)
                if (!b64.isNullOrBlank()) {
                    voiceManager.togglePlayBase64(message.id.ifBlank { message.audioId }, b64)
                } else {
                    announceOnMain("Voice note audio could not be loaded.")
                }
            }
        } else {
            announceOnMain("Voice note audio data is unavailable.")
        }
    }

    fun createGroup(name: String, description: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            announceOnMain("Group name cannot be empty.")
            return
        }
        val me = _uiState.value.currentUsername
        val id = "grp_${System.currentTimeMillis()}"
        val group = GroupInfo(
            id = id,
            name = cleanName,
            description = description.trim().ifBlank { "Community Lounge Group" },
            creator = me,
            admin = me,
            members = listOf(me)
        )
        viewModelScope.launch {
            val ok = firebase.createGroup(group)
            if (ok) {
                announceOnMain("Group $cleanName created.")
                _uiState.update { it.copy(showCreateGroupDialog = false) }
                refreshDirectoryAndGroups()
            } else {
                announceOnMain("Failed to create group.")
            }
        }
    }

    // --- Native WebRTC Calling ---

    fun refreshCallsData() {
        viewModelScope.launch {
            val me = _uiState.value.currentUsername
            val activeRooms = firebase.fetchActiveGroupCalls()
            val logs = if (me.isNotBlank()) firebase.fetchCallLogs(me) else emptyList()
            _uiState.update { it.copy(activeGroupCalls = activeRooms, callLogs = logs) }
        }
    }

    fun clearAllCallLogs() {
        val me = _uiState.value.currentUsername
        if (me.isBlank()) return
        viewModelScope.launch {
            firebase.clearCallLogs(me)
            _uiState.update { it.copy(callLogs = emptyList()) }
            announceOnMain("Call logs cleared.")
        }
    }

    private fun recordCallLog(peerName: String, direction: String, roomId: String, groupName: String = "", durationSec: Int = 0) {
        val me = _uiState.value.currentUsername
        if (me.isBlank()) return
        val entry = CallLogEntry(
            id = "cl_${System.currentTimeMillis()}_${(100..999).random()}",
            peerName = peerName,
            direction = direction,
            roomId = roomId,
            groupName = groupName,
            durationSec = durationSec,
            time = currentTimeLabel(),
            timestamp = System.currentTimeMillis() / 1000L
        )
        viewModelScope.launch {
            firebase.logCall(me, entry)
        }
    }

    fun startOutgoingCall(peerName: String) {
        val me = _uiState.value.currentUsername
        val roomId = "call_${FirebaseKeys.chatRoomId(me, peerName)}"
        recordCallLog(peerName = peerName, direction = "outgoing", roomId = roomId)
        viewModelScope.launch {
            firebase.clearWebRtcRoom(roomId)
            val signal = CallSignal(
                type = "incoming",
                caller = me,
                recipient = peerName,
                roomId = roomId,
                mode = "webrtc",
                timestamp = System.currentTimeMillis() / 1000L
            )
            firebase.putCallSignal(peerName, signal)
            announceOnMain("Calling $peerName with real-time WebRTC audio...")
            webRtcManager.startSession(roomId = roomId, myUsername = me, peerName = peerName, isCaller = true)
        }
    }

    fun startGroupCall(group: GroupInfo) {
        val me = _uiState.value.currentUsername
        val roomId = "group_call_${FirebaseKeys.cleanKey(group.id)}"
        recordCallLog(peerName = group.name, direction = "group", roomId = roomId, groupName = group.name)
        webRtcManager.startGroupMeshSession(
            roomId = roomId,
            groupId = group.id,
            groupName = group.name,
            myUsername = me
        )
    }

    fun joinActiveGroupCall(room: ActiveGroupCallRoom) {
        val me = _uiState.value.currentUsername
        recordCallLog(peerName = room.groupName, direction = "group", roomId = room.roomId, groupName = room.groupName)
        webRtcManager.startGroupMeshSession(
            roomId = room.roomId,
            groupId = room.groupId,
            groupName = room.groupName,
            myUsername = me
        )
    }

    fun acceptIncomingCall() {
        val sig = _uiState.value.incomingCall ?: return
        acceptIncomingCallDirect(sig.caller, sig.roomId)
    }

    fun acceptIncomingCallDirect(caller: String, roomId: String) {
        val me = _uiState.value.currentUsername
        if (me.isBlank() || caller.isBlank() || roomId.isBlank()) return
        CallRingtonePlayer.stop()
        NotificationHelper.cancelIncomingCallNotification(appContext)
        recordCallLog(peerName = caller, direction = "incoming", roomId = roomId)
        _uiState.update { it.copy(incomingCall = null) }
        viewModelScope.launch {
            firebase.clearCallSignal(me)
            firebase.putCallSignal(
                caller,
                CallSignal(
                    type = "accepted",
                    caller = me,
                    recipient = caller,
                    roomId = roomId,
                    mode = "webrtc",
                    timestamp = System.currentTimeMillis() / 1000L
                )
            )
            webRtcManager.startSession(roomId = roomId, myUsername = me, peerName = caller, isCaller = false)
        }
    }

    fun declineIncomingCall() {
        val sig = _uiState.value.incomingCall ?: return
        val me = _uiState.value.currentUsername
        CallRingtonePlayer.stop()
        NotificationHelper.cancelIncomingCallNotification(appContext)
        recordCallLog(peerName = sig.caller, direction = "missed", roomId = sig.roomId)
        _uiState.update { it.copy(incomingCall = null) }
        viewModelScope.launch {
            firebase.clearCallSignal(me)
            firebase.putCallSignal(
                sig.caller,
                CallSignal(
                    type = "declined",
                    caller = me,
                    recipient = sig.caller,
                    roomId = sig.roomId,
                    timestamp = System.currentTimeMillis() / 1000L
                )
            )
            announceOnMain("Call declined.")
        }
    }

    fun endActiveCall() {
        val currentCall = webRtcManager.callState.value
        val peer = currentCall.peerName
        val roomId = currentCall.roomId
        val wasGroup = currentCall.isGroupCall
        val duration = currentCall.durationSec
        val me = _uiState.value.currentUsername
        webRtcManager.endCall(clearRemote = !wasGroup, notifyUser = true)
        if (!wasGroup && peer.isNotBlank()) {
            viewModelScope.launch {
                firebase.putCallSignal(
                    peer,
                    CallSignal(
                        type = "ended",
                        caller = me,
                        recipient = peer,
                        roomId = roomId,
                        timestamp = System.currentTimeMillis() / 1000L
                    )
                )
            }
        }
        if (duration > 0) {
            recordCallLog(
                peerName = peer,
                direction = if (wasGroup) "group" else if (currentCall.isCaller) "outgoing" else "incoming",
                roomId = roomId,
                groupName = if (wasGroup) peer else "",
                durationSec = duration
            )
        }
        if (_uiState.value.selectedTab == MainTab.CALLS) {
            refreshCallsData()
        }
    }

    // --- Info Pages & Updates ---

    fun openInfoPage(page: InfoPage) {
        _uiState.update { it.copy(activeInfoPage = page) }
        announceOnMain("${page.title}. Swipe through items to read line by line.")
    }

    fun closeInfoPage() {
        _uiState.update { it.copy(activeInfoPage = null) }
    }

    fun setShowNewChatPicker(show: Boolean) {
        _uiState.update { it.copy(showNewChatPicker = show) }
        if (show) refreshDirectoryAndGroups()
    }

    fun setShowCreateGroupDialog(show: Boolean) {
        _uiState.update { it.copy(showCreateGroupDialog = show) }
    }

    fun checkForUpdates() {
        if (_uiState.value.isCheckingUpdate) return
        _uiState.update { it.copy(isCheckingUpdate = true) }
        announceOnMain("Checking for updates...")
        viewModelScope.launch {
            try {
                val manifest = firebase.fetchAndroidVersionManifest()
                if (manifest != null && manifest.versionCode > AppConfig.APP_VERSION_CODE) {
                    _uiState.update {
                        it.copy(
                            updateManifest = manifest,
                            isDownloadingUpdate = false,
                            updateDownloadProgress = 0,
                            updateDownloadError = null,
                            downloadedApkPath = null
                        )
                    }
                    announceOnMain("Update available: Version ${manifest.version}.")
                } else {
                    announceOnMain("You are using the latest version (${AppConfig.APP_VERSION}).")
                }
            } catch (e: Exception) {
                announceOnMain("Could not check for updates: ${e.message ?: "network error"}")
            } finally {
                _uiState.update { it.copy(isCheckingUpdate = false) }
            }
        }
    }

    fun startApkUpdateDownload() {
        val manifest = _uiState.value.updateManifest ?: return
        val url = manifest.resolvedApkUrl
        if (url.isBlank() || !url.startsWith("http")) {
            _uiState.update { it.copy(updateDownloadError = "Invalid APK download URL in version manifest.") }
            announceOnMain("Invalid update download link.")
            return
        }
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadProgress = 0,
                updateDownloadError = null,
                downloadedApkPath = null
            )
        }
        announceOnMain("Downloading update version ${manifest.version}...")
        updateDownloadJob = viewModelScope.launch {
            try {
                val apkFile = apkUpdater.downloadApk(url) { pct ->
                    _uiState.update { it.copy(updateDownloadProgress = pct) }
                }
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateDownloadProgress = 100,
                        downloadedApkPath = apkFile.absolutePath
                    )
                }
                announceOnMain("Download complete. Ready to install version ${manifest.version}.")
                installDownloadedApk()
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isDownloadingUpdate = false, updateDownloadProgress = 0) }
                announceOnMain("Update download cancelled.")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateDownloadError = e.message ?: "Download failed."
                    )
                }
                announceOnMain("Update download failed: ${e.message}")
            }
        }
    }

    fun cancelApkUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    fun installDownloadedApk() {
        val path = _uiState.value.downloadedApkPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update { it.copy(updateDownloadError = "APK file not found. Please download again.") }
            return
        }
        if (!apkUpdater.canRequestPackageInstalls()) {
            announceOnMain("Please allow Install Unknown Apps permission, then return and tap Install.")
            apkUpdater.openInstallUnknownAppsSettings()
            return
        }
        val launched = apkUpdater.launchInstaller(file)
        if (!launched) {
            _uiState.update { it.copy(updateDownloadError = "Could not launch Android installer.") }
            announceOnMain("Could not open package installer.")
        }
    }

    fun dismissUpdateDialog() {
        cancelApkUpdateDownload()
        _uiState.update {
            it.copy(
                updateManifest = null,
                isDownloadingUpdate = false,
                updateDownloadProgress = 0,
                updateDownloadError = null
            )
        }
    }

    // --- Phase 2: Feedback, Diagnostics & Ghost Admin Actions ---

    fun setShowFeedbackDialog(show: Boolean) {
        _uiState.update { it.copy(showFeedbackDialog = show) }
    }

    fun submitFeedback(type: String, text: String) {
        val clean = text.trim()
        if (clean.isBlank()) {
            announceOnMain("Please enter your feedback before submitting.")
            return
        }
        val item = FeedbackItem(
            id = "fb_${System.currentTimeMillis()}_${(100..999).random()}",
            sender = _uiState.value.currentUsername.ifBlank { "Anonymous" },
            type = type,
            text = clean,
            time = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.getDefault()).format(Date()),
            timestamp = System.currentTimeMillis() / 1000L,
            status = "New"
        )
        viewModelScope.launch {
            val ok = firebase.submitFeedback(item)
            if (ok) {
                _uiState.update { it.copy(showFeedbackDialog = false) }
                announceOnMain("Thank you! Your feedback was sent to the Admin team.")
            } else {
                announceOnMain("Failed to send feedback. Please try again.")
            }
        }
    }

    fun openDiagnostics() {
        _uiState.update { it.copy(showDiagnosticsDialog = true, isDiagnosticsRunning = true) }
        viewModelScope.launch {
            val (fbOk, fbMs) = firebase.pingUrl("${AppConfig.FIREBASE_URL}/data/version.json?t=${System.currentTimeMillis()}")
            val (beOk, beMs) = firebase.pingUrl("${AppConfig.BACKEND_URL}/api/version")
            val result = DiagnosticResult(
                firebaseLatencyMs = fbMs,
                firebaseReachable = fbOk,
                backendLatencyMs = beMs,
                backendReachable = beOk,
                checkedAt = currentTimeLabel()
            )
            _uiState.update { it.copy(diagnosticResult = result, isDiagnosticsRunning = false) }
            val statusMsg = "Firebase ${if (fbOk) "${fbMs}ms" else "unreachable"}. Worker ${if (beOk) "${beMs}ms" else "unreachable"}."
            announceOnMain(statusMsg)
        }
    }

    fun dismissDiagnostics() {
        _uiState.update { it.copy(showDiagnosticsDialog = false) }
    }

    fun openAdminPanel() {
        _uiState.update { it.copy(showAdminPanel = true) }
        refreshAdminDashboard()
    }

    fun closeAdminPanel() {
        _uiState.update { it.copy(showAdminPanel = false) }
    }

    fun refreshAdminDashboard() {
        viewModelScope.launch {
            val allUsers = firebase.fetchAllUsers()
            val onlineMap = firebase.fetchOnlineUsersMap()
            val feedbacks = firebase.fetchFeedbacks()
            val maint = firebase.fetchMaintenanceState()
            val adminUsers = allUsers
                .filter { it.name.isNotBlank() }
                .distinctBy { it.name.lowercase() }
                .map { u ->
                    AdminUserItem(
                        username = u.name,
                        password = u.password,
                        isOnline = onlineMap.containsKey(u.name.trim().lowercase()),
                        banUntil = u.banUntil,
                        banReason = u.banReason
                    )
                }
                .sortedWith(compareByDescending<AdminUserItem> { it.isBanned }.thenByDescending { it.isOnline }.thenBy { it.username.lowercase() })
            _uiState.update {
                it.copy(
                    adminUsers = adminUsers,
                    feedbacks = feedbacks,
                    maintenanceState = maint
                )
            }
        }
    }

    fun adminBanUser(username: String, durationMinutes: Long, reason: String) {
        val nowSec = System.currentTimeMillis() / 1000L
        val banUntil = when {
            durationMinutes < 0L -> 2_100_000_000L // Permanent
            durationMinutes == 0L -> 0L // Unban
            else -> nowSec + (durationMinutes * 60L)
        }
        viewModelScope.launch {
            val ok = firebase.setUserBan(username, banUntil, reason.ifBlank { "Admin action" })
            if (ok) {
                val label = when {
                    durationMinutes < 0L -> "permanently banned"
                    durationMinutes == 0L -> "unbanned"
                    else -> "banned for $durationMinutes minutes"
                }
                announceOnMain("$username $label.")
                refreshAdminDashboard()
            } else {
                announceOnMain("Failed to update ban status for $username.")
            }
        }
    }

    fun adminResetPassword(username: String, newPassword: String) {
        val clean = newPassword.trim()
        if (clean.length < 3) {
            announceOnMain("New password must be at least 3 characters.")
            return
        }
        viewModelScope.launch {
            val ok = firebase.resetUserPassword(username, clean)
            announceOnMain(if (ok) "Password reset for $username." else "Failed to reset password.")
            if (ok) refreshAdminDashboard()
        }
    }

    fun adminBroadcast(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val msg = ChatMessage(
            id = "admin_${System.currentTimeMillis()}",
            sender = "[SYSTEM ADMIN]",
            text = clean,
            isVoice = false,
            time = currentTimeLabel(),
            timestamp = System.currentTimeMillis() / 1000L
        )
        viewModelScope.launch {
            firebase.sendMessage("data/public_feed", msg)
            announceOnMain("Global admin broadcast sent.")
            refreshPublicFeed()
        }
    }

    fun adminClearPublicLobby() {
        viewModelScope.launch {
            val ok = firebase.clearPublicFeed()
            if (ok) {
                _uiState.update { it.copy(publicMessages = emptyList()) }
                announceOnMain("Public Lobby cleared.")
            }
        }
    }

    fun adminToggleMaintenance(active: Boolean, message: String) {
        val cleanMsg = if (active) message.trim().ifBlank { "Server is temporarily undergoing maintenance." } else ""
        viewModelScope.launch {
            val ok = firebase.setMaintenanceState(active, cleanMsg)
            if (ok) {
                _uiState.update { it.copy(maintenanceState = MaintenanceState(active, cleanMsg, System.currentTimeMillis() / 1000L)) }
                announceOnMain(if (active) "Maintenance mode activated." else "Maintenance mode deactivated.")
            }
        }
    }

    fun adminDeleteFeedback(id: String) {
        viewModelScope.launch {
            firebase.deleteFeedback(id)
            announceOnMain("Feedback ticket deleted.")
            refreshAdminDashboard()
        }
    }

    fun adminReplyToFeedback(item: FeedbackItem) {
        closeAdminPanel()
        openPrivateChat(item.sender)
    }

    fun setNotifySoundEnabled(enabled: Boolean) {
        prefs.notifySoundEnabled = enabled
        _uiState.update { it.copy(notifySoundEnabled = enabled) }
        announceOnMain(if (enabled) "Notification sounds enabled." else "Notification sounds muted.")
    }

    fun setNotifyVibrateEnabled(enabled: Boolean) {
        prefs.notifyVibrateEnabled = enabled
        _uiState.update { it.copy(notifyVibrateEnabled = enabled) }
        announceOnMain(if (enabled) "Vibration enabled." else "Vibration disabled.")
    }

    fun setNotifyPublicLobbyEnabled(enabled: Boolean) {
        prefs.notifyPublicLobbyEnabled = enabled
        _uiState.update { it.copy(notifyPublicLobbyEnabled = enabled) }
        announceOnMain(if (enabled) "Public Lobby notifications enabled." else "Public Lobby notifications muted.")
    }

    fun logout(forgetCredentials: Boolean) {
        val me = _uiState.value.currentUsername
        viewModelScope.launch {
            if (me.isNotBlank()) firebase.updatePresence(me, false)
        }
        CallRingtonePlayer.stop()
        NotificationHelper.cancelIncomingCallNotification(appContext)
        MessengerNotificationService.stop(appContext)
        stopBackgroundSync()
        webRtcManager.endCall(clearRemote = false, notifyUser = false)
        voiceManager.stopPlayback()
        prefs.isSessionActive = false
        if (forgetCredentials) {
            prefs.clearCredentials()
        }
        _uiState.value = MessengerUiState()
        announceOnMain(if (forgetCredentials) "Logged out and saved login cleared." else "Logged out.")
    }

    private fun stopBackgroundSync() {
        presenceJob?.cancel()
        directoryRefreshJob?.cancel()
        publicStreamJob?.cancel()
        privateStreamJob?.cancel()
        groupStreamJob?.cancel()
        callSignalJob?.cancel()
    }

    private fun buildTextMessage(text: String, recipient: String = "", groupId: String = ""): ChatMessage {
        return ChatMessage(
            id = "m_${System.currentTimeMillis()}",
            sender = _uiState.value.currentUsername,
            recipient = recipient,
            groupId = groupId,
            text = text,
            isVoice = false,
            time = currentTimeLabel(),
            timestamp = System.currentTimeMillis() / 1000L
        )
    }

    private fun currentTimeLabel(): String {
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
    }

    override fun onCleared() {
        super.onCleared()
        stopBackgroundSync()
        voiceManager.release()
        webRtcManager.release()
    }
}
