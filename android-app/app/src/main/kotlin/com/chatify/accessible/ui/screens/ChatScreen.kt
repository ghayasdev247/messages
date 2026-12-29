package com.chatify.accessible.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chatify.accessible.data.ChatMessage
import com.chatify.accessible.media.PlaybackState
import com.chatify.accessible.ui.AccessibilityUtils

// WhatsApp palette tokens
private val WaTopBarLight = Color(0xFF075E54)
private val WaTopBarDark = Color(0xFF1F2C34)
private val WaWallpaperLight = Color(0xFFEFEAE2)
private val WaWallpaperDark = Color(0xFF0B141A)
private val WaSentLight = Color(0xFFD9FDD3)
private val WaSentDark = Color(0xFF005C4B)
private val WaReceivedLight = Color(0xFFFFFFFF)
private val WaReceivedDark = Color(0xFF202C33)
private val WaAccentGreen = Color(0xFF00A884)
private val WaTickBlue = Color(0xFF34B7F1)
private val WaMetaLight = Color(0xFF667781)
private val WaMetaDark = Color(0xFF8696A0)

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
    val isDark = isSystemInDarkTheme()
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isDark) WaTopBarDark else WaTopBarLight,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF128C7E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title.trim().take(1).uppercase().ifBlank { "?" },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(title, maxLines = 1, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    color = Color(0xFFD0E8E4),
                                    maxLines = 1
                                )
                            }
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
                            modifier = Modifier.semantics { contentDescription = "Start voice call with $title" }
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
    val isDark = isSystemInDarkTheme()
    val wallpaper = if (isDark) WaWallpaperDark else WaWallpaperLight
    var draft by remember { mutableStateOf("") }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(wallpaper)
    ) {
        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) WaReceivedDark else Color(0xFFFFF8DC)
                ) {
                    Text(
                        text = "No messages yet. Send a text or voice note to start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isDark) Color(0xFFE9EDEF) else Color(0xFF3B4A54),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    messages,
                    key = { it.id.ifBlank { "${it.sender}_${it.timestamp}_${it.text.hashCode()}" } }
                ) { msg ->
                    val isMe = msg.sender.equals(currentUsername, ignoreCase = true)
                    WhatsAppMessageBubble(
                        message = msg,
                        isMe = isMe,
                        isDark = isDark,
                        playbackState = playbackState,
                        onTogglePlay = { onTogglePlayVoice(msg) },
                        onSeek = onSeekVoice,
                        onJump = onJumpVoice,
                        onOpenOptions = { selectedMessage = msg }
                    )
                }
            }
        }

        // WhatsApp-style Composer Bar
        if (isRecording) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = if (isDark) WaReceivedDark else Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recording voice note...",
                            color = Color(0xFFE53935),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        IconButton(
                            onClick = onCancelRecording,
                            modifier = Modifier
                                .size(36.dp)
                                .semantics { contentDescription = "Cancel voice recording" }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFE53935))
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onStopAndSendRecording,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFFE53935),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .semantics { contentDescription = "Stop recording and send voice note" }
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                }
            }
        } else {
            val hasText = draft.isNotBlank()
            var isHoldingMic by remember { mutableStateOf(false) }
            var holdCancelTriggered by remember { mutableStateOf(false) }
            var dragOffsetX by remember { mutableStateOf(0f) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = if (isDark) WaReceivedDark else Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (isHoldingMic) {
                            Text(
                                text = if (holdCancelTriggered) "Release to cancel" else "Recording... Slide left to cancel",
                                color = if (holdCancelTriggered) Color(0xFFE53935) else WaAccentGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        } else {
                            if (draft.isEmpty()) {
                                Text(
                                    text = "Message",
                                    color = if (isDark) WaMetaDark else WaMetaLight,
                                    fontSize = 16.sp
                                )
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                textStyle = TextStyle(
                                    color = if (isDark) Color(0xFFE9EDEF) else Color(0xFF111B21),
                                    fontSize = 16.sp
                                ),
                                cursorBrush = SolidColor(WaAccentGreen),
                                singleLine = false,
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Message input field" }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledIconButton(
                    onClick = {
                        if (hasText) {
                            onSendText(draft)
                            draft = ""
                        } else {
                            // Accessible tap / TalkBack double-tap starts recording
                            onStartRecording()
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (holdCancelTriggered) Color(0xFFE53935) else WaAccentGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .pointerInput(hasText) {
                            if (!hasText) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        isHoldingMic = true
                                        holdCancelTriggered = false
                                        dragOffsetX = 0f
                                        onStartRecording()
                                    },
                                    onDrag = { _, dragAmount ->
                                        dragOffsetX += dragAmount.x
                                        if (dragOffsetX < -100f && !holdCancelTriggered) {
                                            holdCancelTriggered = true
                                            AccessibilityUtils.announce(context, "Release to cancel recording.")
                                        } else if (dragOffsetX >= -60f && holdCancelTriggered) {
                                            holdCancelTriggered = false
                                        }
                                    },
                                    onDragCancel = {
                                        if (isHoldingMic) {
                                            isHoldingMic = false
                                            holdCancelTriggered = false
                                            onCancelRecording()
                                        }
                                    },
                                    onDragEnd = {
                                        if (isHoldingMic) {
                                            val cancel = holdCancelTriggered
                                            isHoldingMic = false
                                            holdCancelTriggered = false
                                            if (cancel) onCancelRecording() else onStopAndSendRecording()
                                        }
                                    }
                                )
                            }
                        }
                        .semantics {
                            contentDescription = if (hasText) {
                                "Send message"
                            } else {
                                "Voice message button. Double tap to start recording, or hold to record and slide left to cancel."
                            }
                        }
                ) {
                    Icon(
                        imageVector = if (hasText) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                        contentDescription = null
                    )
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
private fun WhatsAppMessageBubble(
    message: ChatMessage,
    isMe: Boolean,
    isDark: Boolean,
    playbackState: PlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onJump: (Int) -> Unit,
    onOpenOptions: () -> Unit
) {
    val bubbleColor = when {
        isMe && isDark -> WaSentDark
        isMe -> WaSentLight
        isDark -> WaReceivedDark
        else -> WaReceivedLight
    }
    val textColor = if (isDark) Color(0xFFE9EDEF) else Color(0xFF111B21)
    val metaColor = if (isDark) WaMetaDark else WaMetaLight
    val bubbleShape = if (isMe) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }

    val isVoiceMsg = message.isVoice || message.audio.isNotBlank() || message.audioId.isNotBlank()
    val voiceKey = message.id.ifBlank { message.audioId }
    val isActiveVoice = voiceKey.isNotBlank() && playbackState.activeMessageId == voiceKey

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isMe) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp, top = 2.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF008069)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message.sender.trim().take(1).uppercase().ifBlank { "?" },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
            Surface(
                shape = bubbleShape,
                color = bubbleColor,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 300.dp)
                    // IMPORTANT: onClick is intentionally empty/no-op so tapping never accidentally opens options!
                    // Screen reader users can focus Play/Pause, More Options, or use Long-Press / Custom Actions.
                    .combinedClickable(
                        onClick = {},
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
                Column(modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
                    // Header row: sender name + small accessible More button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isMe) "You" else message.sender.ifBlank { "User" },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isMe) (if (isDark) Color(0xFF7BE0C3) else Color(0xFF075E54)) else WaAccentGreen
                        )
                        IconButton(
                            onClick = onOpenOptions,
                            modifier = Modifier
                                .size(28.dp)
                                .semantics {
                                    contentDescription = "Options for message from ${if (isMe) "You" else message.sender}"
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = null,
                                tint = metaColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Body: ALWAYS shows a dedicated focusable Play/Pause button for any voice message
                    if (isVoiceMsg) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            FilledIconButton(
                                onClick = onTogglePlay,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = WaAccentGreen,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics {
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
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isActiveVoice && playbackState.isPlaying) "Playing voice note..." else "Voice note",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = textColor
                                )
                                Text(
                                    text = if (isActiveVoice) {
                                        "${AccessibilityUtils.formatMs(playbackState.positionMs)} / ${AccessibilityUtils.formatMs(playbackState.durationMs)}"
                                    } else {
                                        AccessibilityUtils.formatDuration(message.duration)
                                    },
                                    fontSize = 12.sp,
                                    color = metaColor
                                )
                            }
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
                            text = message.text,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            color = textColor,
                            modifier = Modifier.padding(end = 6.dp, bottom = 2.dp)
                        )
                    }

                    // Footer: inline timestamp + blue double tick on sent messages
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = message.time,
                            fontSize = 11.sp,
                            color = metaColor
                        )
                        if (isMe) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "Sent",
                                tint = WaTickBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (message.reaction.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) WaReceivedDark else Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .padding(top = 2.dp, end = 6.dp, start = 6.dp)
                        .semantics { contentDescription = "Reaction ${message.reaction}" }
                ) {
                    Text(
                        text = message.reaction,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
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
