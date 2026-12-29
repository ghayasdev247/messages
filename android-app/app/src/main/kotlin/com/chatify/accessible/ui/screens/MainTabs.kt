package com.chatify.accessible.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatify.accessible.data.ActiveGroupCallRoom
import com.chatify.accessible.data.AppConfig
import com.chatify.accessible.data.CallLogEntry
import com.chatify.accessible.data.ChatMessage
import com.chatify.accessible.data.DirectoryUser
import com.chatify.accessible.data.GroupInfo
import com.chatify.accessible.data.InfoPage
import com.chatify.accessible.data.MainTab
import com.chatify.accessible.media.PlaybackState
import com.chatify.accessible.ui.MessengerUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTabsScreen(
    state: MessengerUiState,
    isRecording: Boolean,
    playbackState: PlaybackState,
    onSelectTab: (MainTab) -> Unit,
    onRefresh: () -> Unit,
    onOpenPrivateChat: (String) -> Unit,
    onOpenGroup: (GroupInfo) -> Unit,
    onOpenNewChatPicker: () -> Unit,
    onDismissNewChatPicker: () -> Unit,
    onOpenCreateGroup: () -> Unit,
    onDismissCreateGroup: () -> Unit,
    onCreateGroup: (String, String) -> Unit,
    onSendPublicText: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopAndSendPublicVoice: () -> Unit,
    onCancelRecording: () -> Unit,
    onTogglePlayVoice: (ChatMessage) -> Unit,
    onSeekVoice: (Int) -> Unit,
    onJumpVoice: (Int) -> Unit,
    onReactPublicMessage: (ChatMessage, String) -> Unit,
    onDeletePublicMessage: (ChatMessage) -> Unit,
    onJoinGroupCall: (ActiveGroupCallRoom) -> Unit,
    onCallBackPeer: (String) -> Unit,
    onClearCallLogs: () -> Unit,
    onOpenInfoPage: (InfoPage) -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onToggleNotifySound: (Boolean) -> Unit,
    onToggleNotifyVibrate: (Boolean) -> Unit,
    onToggleNotifyPublic: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit,
    onLogout: (Boolean) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val heading = when (state.selectedTab) {
                        MainTab.HOME -> "Recent Chats"
                        MainTab.CALLS -> "Calls & Live Rooms"
                        MainTab.LOUNGE -> "Community Lounge"
                        MainTab.PUBLIC -> "Global Public Lobby"
                        MainTab.YOU -> "Profile & Settings"
                    }
                    Text(heading)
                },
                actions = {
                    if (state.selectedTab != MainTab.YOU) {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.semantics { contentDescription = "Refresh current tab" }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            when (state.selectedTab) {
                MainTab.HOME -> FloatingActionButton(
                    onClick = onOpenNewChatPicker,
                    modifier = Modifier.semantics { contentDescription = "Start new private chat" }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                }
                MainTab.LOUNGE -> FloatingActionButton(
                    onClick = onOpenCreateGroup,
                    modifier = Modifier.semantics { contentDescription = "Create new community group" }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                }
                else -> Unit
            }
        },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        MainTab.HOME -> Icons.Default.Home
                        MainTab.CALLS -> Icons.Default.Call
                        MainTab.LOUNGE -> Icons.Default.Groups
                        MainTab.PUBLIC -> Icons.Default.Public
                        MainTab.YOU -> Icons.Default.Person
                    }
                    NavigationBarItem(
                        selected = state.selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(tab.label, maxLines = 1) },
                        modifier = Modifier.semantics { contentDescription = tab.contentDescription }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.selectedTab) {
                MainTab.HOME -> HomeTabContent(state, onOpenPrivateChat, onOpenNewChatPicker)
                MainTab.LOUNGE -> LoungeTabContent(state.groups, onOpenGroup, onOpenCreateGroup)
                MainTab.PUBLIC -> MessageListAndComposer(
                    currentUsername = state.currentUsername,
                    isAdminMode = state.isAdminMode,
                    messages = state.publicMessages,
                    isRecording = isRecording,
                    playbackState = playbackState,
                    onSendText = onSendPublicText,
                    onStartRecording = onStartRecording,
                    onStopAndSendRecording = onStopAndSendPublicVoice,
                    onCancelRecording = onCancelRecording,
                    onTogglePlayVoice = onTogglePlayVoice,
                    onSeekVoice = onSeekVoice,
                    onJumpVoice = onJumpVoice,
                    onReactMessage = onReactPublicMessage,
                    onDeleteMessage = onDeletePublicMessage
                )
                MainTab.CALLS -> CallsTabContent(
                    activeRooms = state.activeGroupCalls,
                    callLogs = state.callLogs,
                    onJoinRoom = onJoinGroupCall,
                    onCallBack = onCallBackPeer,
                    onClearLogs = onClearCallLogs
                )
                MainTab.YOU -> YouTabContent(
                    username = state.currentUsername,
                    isAdminMode = state.isAdminMode,
                    notifySoundEnabled = state.notifySoundEnabled,
                    notifyVibrateEnabled = state.notifyVibrateEnabled,
                    notifyPublicLobbyEnabled = state.notifyPublicLobbyEnabled,
                    onToggleNotifySound = onToggleNotifySound,
                    onToggleNotifyVibrate = onToggleNotifyVibrate,
                    onToggleNotifyPublic = onToggleNotifyPublic,
                    onOpenInfoPage = onOpenInfoPage,
                    onOpenFeedback = onOpenFeedback,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onOpenAdminPanel = onOpenAdminPanel,
                    isCheckingUpdate = state.isCheckingUpdate,
                    onCheckUpdates = onCheckUpdates,
                    onLogout = onLogout
                )
            }
        }
    }

    if (state.showNewChatPicker) {
        NewChatPickerDialog(
            users = state.directoryUsers,
            onSelectUser = onOpenPrivateChat,
            onDismiss = onDismissNewChatPicker
        )
    }

    if (state.showCreateGroupDialog) {
        CreateGroupDialog(
            onCreate = onCreateGroup,
            onDismiss = onDismissCreateGroup
        )
    }
}

@Composable
private fun HomeTabContent(
    state: MessengerUiState,
    onOpenPrivateChat: (String) -> Unit,
    onOpenNewChatPicker: () -> Unit
) {
    if (state.recentConversations.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.ChatBubble,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No recent chats yet.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Tap New Chat to message any registered user.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onOpenNewChatPicker,
                modifier = Modifier.height(50.dp)
            ) {
                Text("New Chat")
            }
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(state.recentConversations, key = { it.peerName.lowercase() }) { chat ->
            val status = if (chat.isOnline) "Online" else "Offline"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenPrivateChat(chat.peerName) }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${chat.peerName}, $status. Last message: ${chat.lastMessage}"
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${chat.peerName} ($status)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = chat.lastMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (chat.time.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = chat.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun LoungeTabContent(
    groups: List<GroupInfo>,
    onOpenGroup: (GroupInfo) -> Unit,
    onOpenCreateGroup: () -> Unit
) {
    if (groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("No community groups yet.", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onOpenCreateGroup, modifier = Modifier.height(50.dp)) {
                Text("Create First Group")
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups, key = { it.id }) { group ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenGroup(group) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Group ${group.name}. ${group.description}. Double tap to open."
                    }
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (group.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            group.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallsTabContent(
    activeRooms: List<ActiveGroupCallRoom>,
    callLogs: List<CallLogEntry>,
    onJoinRoom: (ActiveGroupCallRoom) -> Unit,
    onCallBack: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (activeRooms.isNotEmpty()) {
            item {
                Text(
                    text = "Active Group Calls (${activeRooms.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(activeRooms, key = { it.roomId }) { room ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = room.groupName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${room.participants.size} in call: ${room.participants.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onJoinRoom(room) },
                            modifier = Modifier.semantics {
                                contentDescription = "Join active group call in ${room.groupName}"
                            }
                        ) {
                            Text("Join")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Call History (${callLogs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (callLogs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier.semantics { contentDescription = "Clear all call logs" }
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
        }

        if (callLogs.isEmpty()) {
            item {
                Text(
                    text = "No call history yet. Start a voice call from any private chat or group.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            items(callLogs, key = { it.id }) { log ->
                val dirLabel = when (log.direction.lowercase()) {
                    "incoming" -> "Incoming"
                    "outgoing" -> "Outgoing"
                    "missed" -> "Missed / Declined"
                    "group" -> "Group Call"
                    else -> log.direction
                }
                val durText = if (log.durationSec > 0) " • ${log.durationSec}s" else ""
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (log.direction != "group" && log.peerName.isNotBlank()) {
                                onCallBack(log.peerName)
                            }
                        }
                        .padding(vertical = 10.dp, horizontal = 6.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$dirLabel call with ${log.peerName} at ${log.time}$durText"
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.peerName.ifBlank { log.groupName.ifBlank { "Call" } },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$dirLabel • ${log.time}$durText",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (log.direction == "missed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (log.direction != "group" && log.peerName.isNotBlank()) {
                        IconButton(
                            onClick = { onCallBack(log.peerName) },
                            modifier = Modifier.semantics { contentDescription = "Call back ${log.peerName}" }
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null)
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun UsersDirectoryTabContent(
    users: List<DirectoryUser>,
    onSelectUser: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(users, query) {
        if (query.isBlank()) users else users.filter { it.username.contains(query.trim(), ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search users...") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .semantics { contentDescription = "Search registered users" }
        )
        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No users found.", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.username.lowercase() }) { user ->
                    val statusLabel = if (user.isOnline) "Online" else "Offline"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectUser(user.username) }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "${user.username}, $statusLabel. Double tap to chat."
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = user.username,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (user.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun YouTabContent(
    username: String,
    isAdminMode: Boolean,
    notifySoundEnabled: Boolean,
    notifyVibrateEnabled: Boolean,
    notifyPublicLobbyEnabled: Boolean,
    onToggleNotifySound: (Boolean) -> Unit,
    onToggleNotifyVibrate: (Boolean) -> Unit,
    onToggleNotifyPublic: (Boolean) -> Unit,
    onOpenInfoPage: (InfoPage) -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    isCheckingUpdate: Boolean,
    onCheckUpdates: () -> Unit,
    onLogout: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = username.ifBlank { "User" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Version ${AppConfig.APP_VERSION} (Build ${AppConfig.APP_VERSION_CODE})" + if (isAdminMode) " • Ghost Admin" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Notifications & Ringtones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Message & Call Sounds")
                        Switch(
                            checked = notifySoundEnabled,
                            onCheckedChange = onToggleNotifySound,
                            modifier = Modifier.semantics { contentDescription = "Toggle message and call notification sounds" }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vibration")
                        Switch(
                            checked = notifyVibrateEnabled,
                            onCheckedChange = onToggleNotifyVibrate,
                            modifier = Modifier.semantics { contentDescription = "Toggle notification vibration" }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Public Lobby Alerts")
                        Switch(
                            checked = notifyPublicLobbyEnabled,
                            onCheckedChange = onToggleNotifyPublic,
                            modifier = Modifier.semantics { contentDescription = "Toggle Public Lobby message notifications" }
                        )
                    }
                }
            }
        }
        if (isAdminMode) {
            item {
                Button(
                    onClick = onOpenAdminPanel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Text("Open Ghost Admin Panel")
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onOpenFeedback,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Submit Feature Request / Feedback")
            }
        }
        item {
            OutlinedButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Server Speed & Diagnostics")
            }
        }
        item {
            val ctx = LocalContext.current
            Button(
                onClick = { shareAppApk(ctx) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .semantics { contentDescription = "Share Accessible Messenger APK to friends" }
            ) {
                Text("Share App to Friends (APK)")
            }
        }
        item {
            val ctx = LocalContext.current
            OutlinedButton(
                onClick = {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${ctx.packageName}")
                            )
                            ctx.startActivity(intent)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Keep Alive in Background (Battery)")
            }
        }
        item {
            OutlinedButton(
                onClick = onCheckUpdates,
                enabled = !isCheckingUpdate,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .semantics {
                        contentDescription = if (isCheckingUpdate) {
                            "Checking, button unavailable"
                        } else {
                            "Check for Updates"
                        }
                    }
            ) {
                Text(
                    if (isCheckingUpdate) "Checking... (Button unavailable)" else "Check for Updates"
                )
            }
        }
        item {
            OutlinedButton(
                onClick = { onOpenInfoPage(InfoPage.GUIDE) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("User Guide & Screen Reader Manual")
            }
        }
        item {
            OutlinedButton(
                onClick = { onOpenInfoPage(InfoPage.CHANGELOG) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Version Changelog")
            }
        }
        item {
            OutlinedButton(
                onClick = { onOpenInfoPage(InfoPage.ABOUT) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("About Accessible Messenger")
            }
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onLogout(false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Log Out")
            }
        }
        item {
            Button(
                onClick = { onLogout(true) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text("Log Out & Forget Saved Login")
            }
        }
    }
}

private fun shareAppApk(context: Context) {
    val shareMessage = "Download Accessible Messenger (Chatify for the Blind) v${AppConfig.APP_VERSION}:\n" +
        "https://github.com/ghayasdev247/messages/releases/latest/download/accessible-messenger.apk"
    runCatching {
        val updatesDir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
        val apkDest = File(updatesDir, "AccessibleMessenger-v${AppConfig.APP_VERSION}.apk")
        val sourceApk = File(context.applicationInfo.sourceDir)
        sourceApk.copyTo(apkDest, overwrite = true)

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkDest
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, apkUri)
            putExtra(Intent.EXTRA_SUBJECT, "Accessible Messenger APK")
            putExtra(Intent.EXTRA_TEXT, shareMessage)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share Accessible Messenger APK"))
    }.onFailure {
        // Fallback: share download link as plain text
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareMessage)
        }
        context.startActivity(Intent.createChooser(textIntent, "Share Accessible Messenger Link"))
    }
}

@Composable
private fun NewChatPickerDialog(
    users: List<DirectoryUser>,
    onSelectUser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start New Chat") },
        text = {
            if (users.isEmpty()) {
                Text("No registered users found yet.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(users, key = { it.username.lowercase() }) { user ->
                        val status = if (user.isOnline) "Online" else "Offline"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectUser(user.username) }
                                .padding(vertical = 12.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "${user.username}, $status"
                                },
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(user.username, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                status,
                                color = if (user.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun CreateGroupDialog(
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Community Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name, description) }) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
