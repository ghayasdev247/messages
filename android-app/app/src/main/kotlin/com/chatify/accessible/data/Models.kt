package com.chatify.accessible.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object AppConfig {
    const val APP_NAME = "Accessible Messenger"
    const val APP_VERSION = "4.8.1"
    const val APP_VERSION_CODE = 100
    const val GHOST_ADMIN_USER = "ghost_admin"
    // Salted SHA-256 hash of admin credential (avoids storing plaintext password in APK source)
    const val GHOST_ADMIN_SALT = "am_v4_sec_salt_"
    const val GHOST_ADMIN_PASS_HASH = "4e2d309c62fc487248952773f5cce56e4a57aa56b260f7157c2ea59bed456eed"

    fun verifyAdminPassword(input: String): Boolean {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest((GHOST_ADMIN_SALT + input).toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return hex == GHOST_ADMIN_PASS_HASH
    }
    const val FIREBASE_URL = "https://messages-server-f2a99-default-rtdb.asia-southeast1.firebasedatabase.app"
    const val BACKEND_URL = "https://messages.vistudio247.workers.dev"
}

object FirebaseKeys {
    fun cleanKey(raw: String): String {
        return raw.trim().lowercase().replace(Regex("[^a-z0-9]"), "_")
    }

    fun chatRoomId(user1: String, user2: String): String {
        val a = user1.trim().lowercase()
        val b = user2.trim().lowercase()
        return if (a < b) "${a}_${b}" else "${b}_${a}"
    }

    fun chatPath(user1: String, user2: String): String {
        return "data/chats/${chatRoomId(user1, user2)}"
    }

    fun groupMessagesPath(groupId: String): String {
        return "data/groups/${groupId}_messages"
    }
}

@Serializable
data class UserRecord(
    val name: String = "",
    val password: String = "",
    val status: String = "Offline",
    @SerialName("last_seen") val lastSeen: Long = 0L,
    val bio: String = "Accessible Messenger User",
    @SerialName("ban_until") val banUntil: Long = 0L,
    @SerialName("ban_reason") val banReason: String = ""
)

@Serializable
data class FeedbackItem(
    val id: String = "",
    val sender: String = "",
    val type: String = "Feedback",
    val text: String = "",
    val time: String = "",
    val timestamp: Long = 0L,
    val status: String = "New"
)

@Serializable
data class MaintenanceState(
    val active: Boolean = false,
    val message: String = "",
    @SerialName("updated_at") val updatedAt: Long = 0L
)

data class DiagnosticResult(
    val firebaseLatencyMs: Long = -1L,
    val firebaseReachable: Boolean = false,
    val backendLatencyMs: Long = -1L,
    val backendReachable: Boolean = false,
    val checkedAt: String = ""
)

data class AdminUserItem(
    val username: String,
    val password: String,
    val isOnline: Boolean,
    val banUntil: Long,
    val banReason: String
) {
    val isBanned: Boolean
        get() = banUntil > (System.currentTimeMillis() / 1000L)

    val banLabel: String
        get() {
            if (!isBanned) return "Active"
            return if (banUntil >= 2_000_000_000L) "Permanent Ban" else {
                val mins = ((banUntil - (System.currentTimeMillis() / 1000L)) / 60L).coerceAtLeast(1L)
                "Banned (${mins}m left)"
            }
        }
}

data class DirectoryUser(
    val username: String,
    val isOnline: Boolean,
    val lastSeen: Long = 0L,
    val bio: String = ""
)

@Serializable
data class ChatMessage(
    val id: String = "",
    val sender: String = "",
    val recipient: String = "",
    val groupId: String = "",
    val text: String = "",
    val isVoice: Boolean = false,
    val audio: String = "",
    @SerialName("audio_id") val audioId: String = "",
    val duration: Int = 0,
    @SerialName("size_kb") val sizeKb: Double = 0.0,
    val time: String = "",
    val timestamp: Long = 0L,
    val reaction: String = ""
)

@Serializable
data class GroupInfo(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val creator: String = "",
    val admin: String = "",
    val members: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

@Serializable
data class CallSignal(
    val type: String = "", // "incoming", "accepted", "declined", "ended"
    val caller: String = "",
    val recipient: String = "",
    @SerialName("room_id") val roomId: String = "",
    val mode: String = "webrtc",
    val timestamp: Long = 0L
)

@Serializable
data class WebRtcSdp(
    val type: String = "",
    val sdp: String = ""
)

@Serializable
data class WebRtcCandidate(
    val candidate: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0
)

@Serializable
data class WebRtcSignalEnvelope(
    val type: String = "", // "offer", "answer", "candidate"
    val sender: String = "",
    val room: String = "",
    val sdp: WebRtcSdp? = null,
    val candidate: WebRtcCandidate? = null
)

@Serializable
data class VersionManifest(
    val version: String = "",
    @SerialName("version_code") val versionCode: Int = 0,
    @SerialName("apk_url") val apkUrl: String = "",
    @SerialName("download_url") val downloadUrl: String = "",
    val changelog: String = ""
) {
    val resolvedApkUrl: String
        get() = apkUrl.ifBlank { downloadUrl }
}

data class RecentConversation(
    val peerName: String,
    val lastMessage: String,
    val time: String,
    val timestamp: Long,
    val isOnline: Boolean = false,
    val unreadCount: Int = 0
)

@Serializable
data class InboxEntry(
    val sender: String = "",
    val peer: String = "",
    val preview: String = "",
    val isVoice: Boolean = false,
    val duration: Int = 0,
    val time: String = "",
    val timestamp: Long = 0L,
    val reaction: String = ""
)

@Serializable
data class CallLogEntry(
    val id: String = "",
    val peerName: String = "",
    val direction: String = "outgoing", // "incoming", "outgoing", "missed", "group"
    @SerialName("room_id") val roomId: String = "",
    @SerialName("group_name") val groupName: String = "",
    @SerialName("duration_sec") val durationSec: Int = 0,
    val time: String = "",
    val timestamp: Long = 0L
)

data class ActiveGroupCallRoom(
    val roomId: String,
    val groupId: String,
    val groupName: String,
    val participants: List<String>,
    val startedAt: Long
)

enum class MainTab(val label: String, val contentDescription: String) {
    HOME("Home", "Home and recent chats tab"),
    CALLS("Calls", "Call logs and active group calls tab"),
    LOUNGE("Lounge", "Community lounge groups tab"),
    PUBLIC("Public", "Global public lobby tab"),
    YOU("You", "Profile, help, and settings tab")
}

enum class InfoPage(val title: String) {
    GUIDE("User Guide & Screen Reader Manual"),
    CHANGELOG("Version Changelog & Release Notes"),
    ABOUT("About Accessible Messenger")
}
