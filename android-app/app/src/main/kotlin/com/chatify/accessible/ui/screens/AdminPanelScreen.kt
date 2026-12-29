package com.chatify.accessible.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatify.accessible.data.AdminUserItem
import com.chatify.accessible.data.FeedbackItem
import com.chatify.accessible.data.MaintenanceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    users: List<AdminUserItem>,
    feedbacks: List<FeedbackItem>,
    maintenanceState: MaintenanceState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onBanUser: (username: String, durationMinutes: Long, reason: String) -> Unit,
    onResetPassword: (username: String, newPassword: String) -> Unit,
    onBroadcast: (String) -> Unit,
    onClearPublicLobby: () -> Unit,
    onToggleMaintenance: (active: Boolean, message: String) -> Unit,
    onReplyFeedback: (FeedbackItem) -> Unit,
    onDeleteFeedback: (String) -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) }
    val tabs = listOf("Users (${users.size})", "Inbox (${feedbacks.size})", "Controls")

    var banTarget by remember { mutableStateOf<AdminUserItem?>(null) }
    var resetTarget by remember { mutableStateOf<AdminUserItem?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ghost Admin Panel") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Close admin panel" }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.semantics { contentDescription = "Refresh admin dashboard" }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedSection) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedSection == idx,
                        onClick = { selectedSection = idx },
                        text = { Text(label, maxLines = 1) }
                    )
                }
            }

            when (selectedSection) {
                0 -> AdminUsersSection(
                    users = users,
                    onBanClick = { banTarget = it },
                    onUnbanClick = { onBanUser(it.username, 0L, "") },
                    onResetClick = { resetTarget = it }
                )
                1 -> AdminFeedbackSection(
                    feedbacks = feedbacks,
                    onReply = onReplyFeedback,
                    onDelete = onDeleteFeedback
                )
                2 -> AdminControlsSection(
                    maintenanceState = maintenanceState,
                    onBroadcast = onBroadcast,
                    onClearPublicLobby = onClearPublicLobby,
                    onToggleMaintenance = onToggleMaintenance
                )
            }
        }
    }

    banTarget?.let { target ->
        BanUserDialog(
            username = target.username,
            onBan = { mins, reason ->
                onBanUser(target.username, mins, reason)
                banTarget = null
            },
            onDismiss = { banTarget = null }
        )
    }

    resetTarget?.let { target ->
        ResetPasswordDialog(
            user = target,
            onReset = { newPass ->
                onResetPassword(target.username, newPass)
                resetTarget = null
            },
            onDismiss = { resetTarget = null }
        )
    }
}

@Composable
private fun AdminUsersSection(
    users: List<AdminUserItem>,
    onBanClick: (AdminUserItem) -> Unit,
    onUnbanClick: (AdminUserItem) -> Unit,
    onResetClick: (AdminUserItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(users, key = { it.username.lowercase() }) { user ->
            val presence = if (user.isOnline) "Online" else "Offline"
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(user.username, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (user.isBanned) user.banLabel else presence,
                            color = if (user.isBanned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Password: ${user.password.ifBlank { "(not set)" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (user.isBanned) {
                            OutlinedButton(
                                onClick = { onUnbanClick(user) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Unban")
                            }
                        } else {
                            Button(
                                onClick = { onBanClick(user) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Ban")
                            }
                        }
                        OutlinedButton(
                            onClick = { onResetClick(user) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset PW")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminFeedbackSection(
    feedbacks: List<FeedbackItem>,
    onReply: (FeedbackItem) -> Unit,
    onDelete: (String) -> Unit
) {
    if (feedbacks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("No feedback tickets in inbox.")
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(feedbacks, key = { it.id }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${item.sender} • ${item.type}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                item.time,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onDelete(item.id) },
                            modifier = Modifier.semantics { contentDescription = "Delete feedback from ${item.sender}" }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(item.text, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onReply(item) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reply Privately to ${item.sender}")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminControlsSection(
    maintenanceState: MaintenanceState,
    onBroadcast: (String) -> Unit,
    onClearPublicLobby: () -> Unit,
    onToggleMaintenance: (active: Boolean, message: String) -> Unit
) {
    var broadcastText by remember { mutableStateOf("") }
    var maintMsg by remember(maintenanceState.message) {
        mutableStateOf(maintenanceState.message.ifBlank { "Server is temporarily undergoing maintenance." })
    }
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Maintenance Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                if (maintenanceState.active) "Active (regular logins blocked)" else "Inactive (server live)",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (maintenanceState.active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = maintenanceState.active,
                            onCheckedChange = { onToggleMaintenance(it, maintMsg) },
                            modifier = Modifier.semantics { contentDescription = "Toggle server maintenance mode" }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = maintMsg,
                        onValueChange = { maintMsg = it },
                        label = { Text("Maintenance Notice Message") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Global System Broadcast", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = broadcastText,
                        onValueChange = { broadcastText = it },
                        label = { Text("Announcement to Public Lobby") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (broadcastText.isNotBlank()) {
                                onBroadcast(broadcastText)
                                broadcastText = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Send Broadcast")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Danger Zone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Clear Public Lobby Messages")
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Public Lobby?") },
            text = { Text("This will permanently delete all messages in the Global Public Lobby.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onClearPublicLobby()
                        confirmClear = false
                    }
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BanUserDialog(
    username: String,
    onBan: (Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("Violation of community guidelines") }
    val durations = listOf(
        "10 Minutes" to 10L,
        "30 Minutes" to 30L,
        "1 Hour" to 60L,
        "24 Hours" to 1440L,
        "Permanent" to -1L
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ban $username") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider()
                durations.forEach { (label, mins) ->
                    OutlinedButton(
                        onClick = { onBan(mins, reason) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ResetPasswordDialog(
    user: AdminUserItem,
    onReset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newPass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reset Password for ${user.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Current: ${user.password.ifBlank { "(not set)" }}")
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text("New Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onReset(newPass) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
