package com.chatify.accessible.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatify.accessible.data.ChatMessage
import com.chatify.accessible.media.PlaybackState
import com.chatify.accessible.ui.AccessibilityUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    title: String,
    subtitle: String? = null,
    currentUsername: String,
    isAdminMode: Boolean = false,
    messages: List<ChatMessage>,
    isRecording: Boolean,
    playbackState: PlaybackState,
    showBackButton: Boolean = true,
    onBack: () -> Unit = {},
    onStartCall: (() -> Unit)? = null,
    onSendText: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopAndSendRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onTogglePlayVoice: (ChatMessage) -> Unit,
    onSeekVoice: (Int) -> Unit,
    onJumpVoice: (Int) -> Unit,
    onReactMessage: (ChatMessage, String) -> Unit = { _, _ -> },
    onDeleteMessage: (ChatMessage) -> Unit = {}
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1)
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.semantics { contentDescription = "Go back" }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    }
                },
                actions = {
                    if (onStartCall != null) {
                        IconButton(
                            onClick = onStartCall,
                            modifier = Modifier.semantics { contentDescription = "Start WebRTC voice call with $title" }
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null)
                        }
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
            MessageListAndComposer(
                currentUsername = currentUsername,
                isAdminMode = isAdminMode,
                messages = messages,
                isRecording = isRecording,
                playbackState = playbackState,
                listState = listState,
                onSendText = onSendText,
                onStartRecording = onStartRecording,
                onStopAndSendRecording = onStopAndSendRecording,
                onCancelRecording = onCancelRecording,
                onTogglePlayVoice = onTogglePlayVoice,
                onSeekVoice = onSeekVoice,
                onJumpVoice = onJumpVoice,
                onReactMessage = onReactMessage,
                onDeleteMessage = onDeleteMessage,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun MessageListAndComposer(
    currentUsername: String,
    isAdminMode: Boolean = false,
    messages: List<ChatMessage>,
    isRecording: Boolean,
    playbackState: PlaybackState,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onSendText: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopAndSendRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onTogglePlayVoice: (ChatMessage) -> Unit,
    onSeekVoice: (Int) -> Unit,
    onJumpVoice: (Int) -> Unit,
    onReactMessage: (ChatMessage, String) -> Unit = { _, _ -> },
    onDeleteMessage: (ChatMessage) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "No messages yet. Send a text or voice note to start.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id.ifBlank { "${it.sender}_${it.timestamp}_${it.text.hashCode()}" } }) { msg ->
                    val isMe = msg.sender.equals(currentUsername, ignoreCase = true)
                    MessageBubble(
                        message = msg,
                        isMe = isMe,
                        playbackState = playbackState,
                        onTogglePlay = { onTogglePlayVoice(msg) },
                        onSeek = onSeekVoice,
                        onJump = onJumpVoice,
                        onOpenOptions = { selectedMessage = msg }
                    )
                }
            }
        }

        // Composer
        if (isRecording) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Recording voice note...",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    IconButton(
                        onClick = onCancelRecording,
                        modifier = Modifier.semantics { contentDescription = "Cancel voice recording" }
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalIconButton(
                        onClick = onStopAndSendRecording,
                        modifier = Modifier.semantics { contentDescription = "Stop recording and send voice note" }
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Type a message") },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Message input field" },
                    maxLines = 4
                )
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = onStartRecording,
                    modifier = Modifier.semantics { contentDescription = "Record voice note" }
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendText(draft)
                            draft = ""
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = "Send message" }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                }
            }
        }
    }

    selectedMessage?.let { msg ->
        val isOwner = msg.sender.equals(currentUsername, ignoreCase = true)
        MessageOptionsDialog(
            message = msg,
            canDelete = isOwner || isAdminMode,
            onCopy = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val textToCopy = if (msg.isVoice) "Voice Note (${msg.duration}s) from ${msg.sender}" else msg.text
                cm.setPrimaryClip(ClipData.newPlainText("Message", textToCopy))
                AccessibilityUtils.announce(context, "Message copied.")
                selectedMessage = null
            },
            onSpeak = {
                val spoken = if (msg.isVoice) {
                    "${msg.sender} sent a voice note, ${msg.duration} seconds, at ${msg.time}"
                } else {
                    "${msg.sender} said: ${msg.text}, at ${msg.time}"
                }
                AccessibilityUtils.announce(context, spoken, showToast = false)
                selectedMessage = null
            },
            onReply = {
                val preview = if (msg.isVoice) "[Voice Note]" else msg.text.take(40)
                draft = "@${msg.sender} (\"$preview\"): "
                AccessibilityUtils.announce(context, "Replying to ${msg.sender}. Type your message.")
                selectedMessage = null
            },
            onReact = { emoji ->
                onReactMessage(msg, emoji)
                selectedMessage = null
            },
            onDelete = {
                onDeleteMessage(msg)
                selectedMessage = null
            },
            onDismiss = { selectedMessage = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMe: Boolean,
    playbackState: PlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onJump: (Int) -> Unit,
    onOpenOptions: () -> Unit
) {
    val alignment = if (isMe) Alignment.End else Alignment.Start
    val containerColor = if (isMe) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isMe) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val isActiveVoice = playbackState.activeMessageId == message.id && message.id.isNotBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = containerColor),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .combinedClickable(
                    onClick = {
                        if (message.isVoice && message.audio.isNotBlank()) onTogglePlay() else onOpenOptions()
                    },
                    onLongClick = onOpenOptions,
                    onLongClickLabel = "Message options"
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Message options") {
                            onOpenOptions()
                            true
                        }
                    )
                }
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isMe) "You" else message.sender.ifBlank { "User" },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = message.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))

                if (message.isVoice && message.audio.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = onTogglePlay,
                            modifier = Modifier.semantics {
                                contentDescription = if (isActiveVoice && playbackState.isPlaying) {
                                    "Pause voice note from ${message.sender}"
                                } else {
                                    "Play voice note from ${message.sender}, ${message.duration} seconds"
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isActiveVoice && playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null
                            )
                        }
                        Text(
                            text = if (isActiveVoice) {
                                "${AccessibilityUtils.formatMs(playbackState.positionMs)} / ${AccessibilityUtils.formatMs(playbackState.durationMs)}"
                            } else {
                                "Voice Note (${message.duration}s)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (isActiveVoice) {
                        Slider(
                            value = playbackState.positionMs.toFloat(),
                            onValueChange = { onSeek(it.toInt()) },
                            valueRange = 0f..playbackState.durationMs.coerceAtLeast(1).toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Voice note seek slider" }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TextButton(
                                onClick = { onJump(-5000) },
                                modifier = Modifier.semantics { contentDescription = "Rewind 5 seconds" }
                            ) {
                                Text("-5s")
                            }
                            TextButton(
                                onClick = { onJump(5000) },
                                modifier = Modifier.semantics { contentDescription = "Forward 5 seconds" }
                            ) {
                                Text("+5s")
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (message.isVoice) "Voice Note (${message.duration}s)" else message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor
                    )
                }

                if (message.reaction.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Reaction: ${message.reaction}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageOptionsDialog(
    message: ChatMessage,
    canDelete: Boolean,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val reactions = listOf("👍", "❤️", "😂", "🙏")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Message Options") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (message.isVoice) "Voice Note (${message.duration}s)" else message.text.take(80),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    reactions.forEach { emoji ->
                        TextButton(
                            onClick = { onReact(emoji) },
                            modifier = Modifier.semantics { contentDescription = "React with $emoji" }
                        ) {
                            Text(emoji, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                HorizontalDivider()
                OutlinedButton(onClick = onReply, modifier = Modifier.fillMaxWidth()) {
                    Text("Reply")
                }
                OutlinedButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
                    Text("Copy Text")
                }
                OutlinedButton(onClick = onSpeak, modifier = Modifier.fillMaxWidth()) {
                    Text("Read Aloud")
                }
                if (canDelete) {
                    OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                        Text("Delete Message", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
