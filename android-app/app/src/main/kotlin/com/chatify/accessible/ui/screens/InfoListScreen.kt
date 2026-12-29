package com.chatify.accessible.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatify.accessible.data.AppConfig
import com.chatify.accessible.data.InfoPage
import com.chatify.accessible.ui.AccessibilityUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoListScreen(
    page: InfoPage,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lines = when (page) {
        InfoPage.GUIDE -> listOf(
            "Accessible Messenger User Manual",
            "1. Accessible Voice Notes: Tap any voice note card to play or pause audio immediately.",
            "2. Seek Controls: While a voice note is active, use the slider or the -5s and +5s buttons.",
            "3. Native WebRTC Voice Calls: Open any private chat and tap Call for crystal-clear low-latency audio.",
            "4. Mute & Speakerphone: During a call, double-tap Mute or Speaker to toggle audio routing.",
            "5. 1-on-1 Private Chats: Tap New Chat from Home or open the Users tab to see all registered members.",
            "6. Online Indicators: Online users appear first with an Online status label.",
            "7. Global Public Lobby: Worldwide real-time text and voice chat room synced via Firebase SSE.",
            "8. Community Lounge Groups: Browse public groups or create your own topic group.",
            "9. Screen Reader Support: Every screen, button, and list item is individually focusable for TalkBack, Jieshuo, and Commentary."
        )
        InfoPage.CHANGELOG -> listOf(
            "Version Changelog & Release Notes",
            "Version ${AppConfig.APP_VERSION} (Build ${AppConfig.APP_VERSION_CODE}) — Reliable APK Auto-Updater:",
            "• Added automatic retry (3x), Accept: application/octet-stream header, 180s timeout, and ZIP/APK header verification in ApkUpdater.",
            "Version 4.9.1 (Build 103) — Live Metered Global TURN Relay:",
            "• Enabled live global.relay.metered.ca (ports 80/443 UDP/TCP/TLS) for reliable Android-to-Android mobile data calls.",
            "Version 4.9.0 (Build 102) — Live Metered TURN & Deadlock Fix:",
            "• Removed defunct openrelay.metered.ca (192.0.2.1 dummy IP) and added IceServerProvider for live Metered.ca TURN credentials via local.properties.",
            "• Fixed WebRTC mesh deadlock risk by releasing lock before closing/disposing PeerConnections.",
            "• Web client now fetches live Metered TURN servers and announces ICE failed/disconnected states to screen readers.",
            "Version 4.8.2 (Build 101) — WebRTC Call Connection Fixes:",
            "• Updated OpenRelay TURN server credentials (openrelayproject) + Cloudflare STUN for reliable mobile-to-mobile calls.",
            "• Sanitized WebRTC call room IDs to remove spaces and special characters.",
            "• Added live SDP/ICE stage diagnostics and error reporting on the call screen.",
            "Version 4.8.1 (Build 100) — Double-Read Fix & Share App:",
            "• Fixed screen reader reading lines twice in User Guide, Changelog, and About screens.",
            "• Added Share App to Friends button in Profile tab to share the APK file and download link directly.",
            "Version 4.8.0 (Build 99) — WhatsApp Voice Button & Persistent Login:",
            "• Voice button now supports Hold-to-Record, Release-to-Send, and Slide-Left-to-Cancel (plus accessible double-tap toggle).",
            "• Login now persists permanently offline-first until you explicitly tap Log Out.",
            "• Background notifications service auto-restarts after app swipe-away (onTaskRemoved) and device reboot (BootReceiver).",
            "• Added Keep Alive in Background (Battery Optimization) button in the You tab.",
            "Version 4.7.0 (Build 98) — WhatsApp Chat UI & Voice Play Fix:",
            "• Redesigned chat screens with WhatsApp-style bubbles, avatars, double ticks, wallpaper, and rounded pill composer.",
            "• Dynamic circular Mic / Send button switches automatically as you type.",
            "• Dedicated 48dp Play/Pause button on every voice note (including legacy audio_id vault notes).",
            "• Tapping a message no longer accidentally opens Options; use Long-Press, 3-dot More button, or TalkBack Actions.",
            "Version 4.6.1 (Build 97) — Bug Scan & Fixes:",
            "• Fixed native WebRTC PeerConnection disposal leak when participants leave a group call.",
            "• Fixed deprecated AudioAttributes notification usage constant (zero compiler warnings).",
            "• Fixed Web Client playback for AAC/M4A voice notes sent from Kotlin Android v4.4.1+.",
            "Version 4.6.0 (Build 96) — Group Calls & Calls Tab:",
            "• Added Group Voice Call button inside every Community Lounge group (Native WebRTC Mesh, up to 5 participants).",
            "• Added new Calls tab with live Active Group Calls (1-tap Join) and Incoming/Outgoing/Missed/Group Call Logs.",
            "• Added 1-tap Call Back and Clear History controls synced via Firebase data/call_logs.",
            "Version 4.5.0 (Build 95) — Real-Time Update Notifications:",
            "• Added zero-data Firebase SSE listener on data/android_version for instant app update notifications.",
            "• Tapping an update notification opens the in-app downloader directly (shown once per new version).",
            "Version 4.4.2 (Build 94) — Message Options Menu:",
            "• Added long-press Message Options dialog (and TalkBack/Jieshuo Custom Action) on all messages.",
            "• Options include Reply, Copy Text, Read Aloud, Emoji Reactions (👍 ❤️ 😂 🙏), and Delete Message.",
            "Version 4.4.0 (Build 92) — Security Hardening & Web Parity:",
            "• Removed plaintext admin password from Kotlin source (salted SHA-256 verification).",
            "• Added Firebase RTDB Security Rules template (firebase/database.rules.json) and SECURITY.md guide.",
            "• Universal Web Client v4.4.0 now fully interoperates with Kotlin WebRTC calls and inbox notifications.",
            "Version 4.3.1 (Build 91) — 99% Data-Saver Inbox SSE:",
            "• Replaced background 12-second full-chat polling with a single lightweight Firebase SSE listener on data/inbox.",
            "• Home tab Recent Chats now loads from tiny inbox pointers instead of downloading full chat histories.",
            "• Optional Public Lobby background alerts now use limitToLast=1 to fetch only the single newest message.",
            "Version 4.3.0 (Build 90) — Notifications & Custom Ringtones:",
            "• Added background Foreground Service for real-time WhatsApp-style message & call notifications.",
            "• Added custom message chime (msg_notify.wav) and melodic looping call ringtone (call_ringtone.wav).",
            "• Added full-screen incoming call notification with Accept & Decline buttons and vibration.",
            "• Added Notification Sound, Vibration, and Public Lobby Alert switches in the You tab.",
            "Version 4.2.0 (Build 89) — In-App APK Auto-Updater:",
            "• Added one-tap APK download and Android FileProvider installer via Firebase /data/android_version.json.",
            "• Separate Android update manifest prevents conflicts with Jieshuo Lua updates.",
            "• Added live download progress bar and Install Unknown Apps permission guidance.",
            "Version 4.1.0 (Build 88) — Phase 2 Admin & Diagnostics:",
            "• Added Ghost Admin Panel (Users, Timed Ban Engine, Password Reset, Global Broadcast, Clear Public Lobby).",
            "• Added Feedback Inbox with 1-tap private reply and ticket deletion.",
            "• Added Server Maintenance Mode toggle and login enforcement.",
            "• Added User Feedback / Feature Request submission dialog.",
            "• Added Real-Time Server Latency & Diagnostics meter (Firebase RTDB & Worker).",
            "Version 4.0.0 (Build 87) — Native Kotlin Edition:",
            "• Full native Android Jetpack Compose + Material 3 rewrite for maximum speed and accessibility.",
            "• Replaced hidden WebView WebRTC with Native WebRTC (stream-webrtc-android) for reliable two-way audio.",
            "• Upgraded from polling loops to Firebase Realtime Database Server-Sent Events (SSE).",
            "• Added line-by-line focusable LazyColumn screens for User Guide, Changelog, and About.",
            "• Maintained 100% compatibility with existing Lua (Jieshuo) and Universal Web clients.",
            "• Added OpenRelay public STUN and TURN servers for strict mobile networks.",
            "• Added low-bitrate AMR_NB voice note recording with local disk cache and seek controls."
        )
        InfoPage.ABOUT -> listOf(
            "About Accessible Messenger",
            "App Name: ${AppConfig.APP_NAME} (Chatify for the Blind)",
            "Version: ${AppConfig.APP_VERSION} (Build ${AppConfig.APP_VERSION_CODE})",
            "Platform: Native Android (Kotlin + Jetpack Compose + Material 3)",
            "Calling Engine: Native WebRTC + Firebase Signaling + OpenRelay TURN",
            "Sync Engine: Firebase Realtime Database REST + SSE Streams",
            "Purpose: Empower visually impaired and blind users with fast, accessible voice and text messaging.",
            "Supported Screen Readers: TalkBack, Jieshuo, Commentary Screen Reader.",
            "Developer: Ghayas Dev & Open Accessibility Community"
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page.title) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = "Go back" }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(lines) { line ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { AccessibilityUtils.announce(context, line) }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.Center
                ) {
                    val isTitle = line == lines.first() || line.startsWith("Version ")
                    Text(
                        text = line,
                        style = if (isTitle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isTitle) FontWeight.Bold else FontWeight.Normal,
                        color = if (isTitle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                    )
                }
                HorizontalDivider()
            }
        }
    }
}
