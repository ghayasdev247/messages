package com.chatify.accessible.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class FirebaseRtdbClient(
    private val baseUrl: String = AppConfig.FIREBASE_URL
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val restClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Keep SSE stream open
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun buildUrl(path: String, cacheBust: Boolean = false): String {
        val cleanPath = path.trimStart('/').removeSuffix(".json")
        return if (cacheBust) {
            "$baseUrl/$cleanPath.json?t=${System.currentTimeMillis()}"
        } else {
            "$baseUrl/$cleanPath.json"
        }
    }

    suspend fun getRaw(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(buildUrl(path, cacheBust = true))
                .get()
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()
                if (body.isNullOrBlank() || body == "null") null else body
            }
        }.getOrNull()
    }

    suspend fun putRaw(path: String, jsonBody: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(buildUrl(path))
                .put(jsonBody.toRequestBody(jsonMediaType))
                .build()
            restClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun postRaw(path: String, jsonBody: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(buildUrl(path))
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(buildUrl(path))
                .delete()
                .build()
            restClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Real-time Server-Sent Events (SSE) listener for any Firebase RTDB node.
     * Emits Unit whenever the node receives a `put` or `patch` event, plus initial trigger.
     * Falls back cleanly with exponential backoff on network errors.
     */
    fun observeChanges(path: String): Flow<Unit> = flow {
        var backoffMs = 2000L
        while (currentCoroutineContext().isActive) {
            try {
                val request = Request.Builder()
                    .url(buildUrl(path))
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-cache")
                    .build()

                sseClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(20000L)
                        return@use
                    }
                    backoffMs = 2000L
                    val body = response.body ?: return@use
                    val reader = BufferedReader(InputStreamReader(body.byteStream()))
                    var eventType = ""
                    while (currentCoroutineContext().isActive) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> {
                                eventType = line.removePrefix("event:").trim()
                            }
                            line.startsWith("data:") -> {
                                if (eventType == "put" || eventType == "patch") {
                                    emit(Unit)
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(20000L)
            }
        }
    }.flowOn(Dispatchers.IO)

    // --- High-level Helpers compatible with main.lua schema ---

    suspend fun fetchAllUsers(): List<UserRecord> {
        val raw = getRaw("data/all_users") ?: return emptyList()
        return parseObjectMap(raw) { _, obj ->
            UserRecord(
                name = obj.str("name"),
                password = obj.str("password"),
                status = obj.str("status").ifBlank { "Offline" },
                lastSeen = obj.long("last_seen"),
                bio = obj.str("bio").ifBlank { "Accessible Messenger User" },
                banUntil = obj.long("ban_until"),
                banReason = obj.str("ban_reason")
            )
        }.filter { it.name.isNotBlank() }
    }

    suspend fun fetchOnlineUsersMap(): Map<String, Long> {
        val raw = getRaw("data/online_users") ?: return emptyMap()
        val nowSec = System.currentTimeMillis() / 1000L
        val map = mutableMapOf<String, Long>()
        runCatching {
            val root = json.parseToJsonElement(raw)
            if (root is JsonObject) {
                root.values.forEach { elem ->
                    if (elem is JsonObject) {
                        val name = elem.str("name").trim().lowercase()
                        val lastSeen = elem.long("last_seen")
                        val status = elem.str("status")
                        if (name.isNotBlank() && (nowSec - lastSeen <= 90L) &&
                            (status.equals("Online", ignoreCase = true) || elem["online"]?.jsonPrimitive?.booleanOrNull == true)
                        ) {
                            map[name] = lastSeen
                        }
                    }
                }
            }
        }
        return map
    }

    suspend fun updatePresence(username: String, online: Boolean) {
        val clean = username.trim()
        if (clean.isEmpty()) return
        val key = FirebaseKeys.cleanKey(clean)
        val nowSec = System.currentTimeMillis() / 1000L
        val payload = """{"name":${jsonString(clean)},"last_seen":$nowSec,"status":"${if (online) "Online" else "Offline"}"}"""
        putRaw("data/online_users/$key", payload)
    }

    suspend fun registerOrUpdateUser(username: String, password: String, bio: String = "Accessible Messenger User"): Boolean {
        val clean = username.trim()
        val key = FirebaseKeys.cleanKey(clean)
        val nowSec = System.currentTimeMillis() / 1000L
        val payload = """{"name":${jsonString(clean)},"password":${jsonString(password)},"last_seen":$nowSec,"status":"Online","bio":${jsonString(bio)}}"""
        val okAll = putRaw("data/all_users/$key", payload)
        putRaw("data/online_users/$key", """{"name":${jsonString(clean)},"last_seen":$nowSec,"status":"Online"}""")
        return okAll
    }

    suspend fun fetchMessages(path: String): List<ChatMessage> {
        val raw = getRaw(path) ?: return emptyList()
        return parseMessages(raw)
    }

    suspend fun sendMessage(path: String, msg: ChatMessage): Boolean {
        val body = json.encodeToString(ChatMessage.serializer(), msg)
        return postRaw(path, body) != null
    }

    suspend fun deleteMessage(path: String, messageId: String): Boolean {
        if (messageId.isBlank()) return false
        return delete("$path/$messageId")
    }

    suspend fun reactToMessage(path: String, messageId: String, reaction: String): Boolean {
        if (messageId.isBlank()) return false
        return putRaw("$path/$messageId/reaction", jsonString(reaction))
    }

    suspend fun putInboxEntry(ownerUsername: String, peerUsername: String, entry: InboxEntry): Boolean {
        val ownerKey = FirebaseKeys.cleanKey(ownerUsername)
        val peerKey = FirebaseKeys.cleanKey(peerUsername)
        val body = json.encodeToString(InboxEntry.serializer(), entry)
        return putRaw("data/inbox/$ownerKey/$peerKey", body)
    }

    suspend fun fetchInbox(username: String): List<InboxEntry> {
        val key = FirebaseKeys.cleanKey(username)
        val raw = getRaw("data/inbox/$key") ?: return emptyList()
        return parseObjectMap(raw) { _, obj ->
            InboxEntry(
                sender = obj.str("sender"),
                peer = obj.str("peer"),
                preview = obj.str("preview"),
                isVoice = obj["isVoice"]?.jsonPrimitive?.booleanOrNull ?: false,
                duration = obj.int("duration"),
                time = obj.str("time"),
                timestamp = obj.long("timestamp")
            )
        }.filter { it.peer.isNotBlank() }.sortedByDescending { it.timestamp }
    }

    suspend fun fetchLatestPublicMessage(): ChatMessage? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$baseUrl/data/public_feed.json?orderBy=%22%24key%22&limitToLast=1&t=${System.currentTimeMillis()}"
            val req = Request.Builder().url(url).get().build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()
                if (body.isNullOrBlank() || body == "null") null else parseMessages(body).lastOrNull()
            }
        }.getOrNull()
    }

    suspend fun fetchGroups(): List<GroupInfo> {
        val raw = getRaw("data/groups") ?: return emptyList()
        val list = mutableListOf<GroupInfo>()
        val seen = mutableSetOf<String>()
        runCatching {
            val root = json.parseToJsonElement(raw)
            val entries = when (root) {
                is JsonObject -> root.entries.map { it.key to it.value }
                is JsonArray -> root.mapIndexed { idx, el -> idx.toString() to el }
                else -> emptyList()
            }
            for ((k, v) in entries) {
                if (v is JsonObject && v.str("name").isNotBlank()) {
                    val id = v.str("id").ifBlank { k }
                    val dedup = id.lowercase()
                    if (seen.add(dedup)) {
                        val membersElem = v["members"]
                        val members = if (membersElem is JsonArray) {
                            membersElem.mapNotNull { it.jsonPrimitive.contentOrNullCompat() }
                        } else emptyList()
                        list.add(
                            GroupInfo(
                                id = id,
                                name = v.str("name"),
                                description = v.str("description"),
                                creator = v.str("creator"),
                                admin = v.str("admin"),
                                members = members,
                                isPrivate = v["isPrivate"]?.jsonPrimitive?.booleanOrNull ?: false
                            )
                        )
                    }
                }
            }
        }
        return list.sortedBy { it.name.lowercase() }
    }

    suspend fun createGroup(group: GroupInfo): Boolean {
        val body = json.encodeToString(GroupInfo.serializer(), group)
        return putRaw("data/groups/${group.id}", body)
    }

    suspend fun fetchAndroidVersionManifest(): VersionManifest? {
        val raw = getRaw("data/android_version") ?: return null
        return runCatching { json.decodeFromString(VersionManifest.serializer(), raw) }.getOrNull()
    }

    // --- Phase 2: Feedback, Maintenance, Admin & Diagnostics ---

    suspend fun submitFeedback(item: FeedbackItem): Boolean {
        val body = json.encodeToString(FeedbackItem.serializer(), item)
        return putRaw("data/feedbacks/${item.id}", body)
    }

    suspend fun fetchFeedbacks(): List<FeedbackItem> {
        val raw = getRaw("data/feedbacks") ?: return emptyList()
        return parseObjectMap(raw) { key, obj ->
            FeedbackItem(
                id = obj.str("id").ifBlank { key },
                sender = obj.str("sender").ifBlank { "Anonymous" },
                type = obj.str("type").ifBlank { "Feedback" },
                text = obj.str("text"),
                time = obj.str("time"),
                timestamp = obj.long("timestamp"),
                status = obj.str("status").ifBlank { "New" }
            )
        }.sortedByDescending { it.timestamp }
    }

    suspend fun deleteFeedback(id: String): Boolean {
        return delete("data/feedbacks/$id")
    }

    suspend fun fetchMaintenanceState(): MaintenanceState {
        val raw = getRaw("data/maintenance") ?: return MaintenanceState()
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            MaintenanceState(
                active = obj["active"]?.jsonPrimitive?.booleanOrNull ?: false,
                message = obj.str("message"),
                updatedAt = obj.long("updated_at")
            )
        }.getOrDefault(MaintenanceState())
    }

    suspend fun setMaintenanceState(active: Boolean, message: String): Boolean {
        val nowSec = System.currentTimeMillis() / 1000L
        val payload = """{"active":$active,"message":${jsonString(message)},"updated_at":$nowSec}"""
        return putRaw("data/maintenance", payload)
    }

    suspend fun setUserBan(username: String, banUntilEpoch: Long, reason: String): Boolean {
        val key = FirebaseKeys.cleanKey(username)
        val okUntil = putRaw("data/all_users/$key/ban_until", banUntilEpoch.toString())
        putRaw("data/all_users/$key/ban_reason", jsonString(reason))
        if (banUntilEpoch > System.currentTimeMillis() / 1000L) {
            delete("data/online_users/$key")
        }
        return okUntil
    }

    suspend fun resetUserPassword(username: String, newPassword: String): Boolean {
        val key = FirebaseKeys.cleanKey(username)
        return putRaw("data/all_users/$key/password", jsonString(newPassword))
    }

    suspend fun clearPublicFeed(): Boolean {
        return putRaw("data/public_feed", "{}")
    }

    suspend fun pingUrl(url: String): Pair<Boolean, Long> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        runCatching {
            val req = Request.Builder().url(url).get().build()
            restClient.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                resp.isSuccessful to elapsed
            }
        }.getOrElse { false to (System.currentTimeMillis() - start) }
    }

    suspend fun fetchVaultAudio(audioId: String): String? = withContext(Dispatchers.IO) {
        val cleanId = audioId.replace(Regex("[^a-zA-Z0-9_-]"), "")
        if (cleanId.isBlank()) return@withContext null
        // Try Firebase audio_vault directly first (no Worker 429 limits), then Worker fallback
        getRaw("data/audio_vault/$cleanId")?.let { raw ->
            runCatching { json.parseToJsonElement(raw).jsonObject.str("audio") }.getOrNull()?.takeIf { it.isNotBlank() }
        }?.let { return@withContext it }

        runCatching {
            val req = Request.Builder().url("${AppConfig.BACKEND_URL}/api/audio?id=$cleanId").get().build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                json.parseToJsonElement(body).jsonObject.str("audio").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    // --- Call Signaling Helpers ---

    suspend fun putCallSignal(targetUsername: String, signal: CallSignal): Boolean {
        val key = FirebaseKeys.cleanKey(targetUsername)
        val body = json.encodeToString(CallSignal.serializer(), signal)
        return putRaw("data/call_signals/$key", body)
    }

    suspend fun getCallSignal(username: String): CallSignal? {
        val key = FirebaseKeys.cleanKey(username)
        val raw = getRaw("data/call_signals/$key") ?: return null
        return runCatching { json.decodeFromString(CallSignal.serializer(), raw) }.getOrNull()
    }

    suspend fun clearCallSignal(username: String) {
        val key = FirebaseKeys.cleanKey(username)
        delete("data/call_signals/$key")
    }

    suspend fun joinActiveCallRoom(roomId: String, username: String) {
        val key = FirebaseKeys.cleanKey(username)
        val nowSec = System.currentTimeMillis() / 1000L
        putRaw("data/active_calls/$roomId/participants/$key", """{"name":${jsonString(username)},"joined_at":$nowSec}""")
    }

    suspend fun leaveActiveCallRoom(roomId: String, username: String) {
        val key = FirebaseKeys.cleanKey(username)
        delete("data/active_calls/$roomId/participants/$key")
    }

    suspend fun sendWebRtcOffer(roomId: String, envelope: WebRtcSignalEnvelope) {
        putRaw("data/webrtc_signals/$roomId/offer", json.encodeToString(WebRtcSignalEnvelope.serializer(), envelope))
    }

    suspend fun sendWebRtcAnswer(roomId: String, envelope: WebRtcSignalEnvelope) {
        putRaw("data/webrtc_signals/$roomId/answer", json.encodeToString(WebRtcSignalEnvelope.serializer(), envelope))
    }

    suspend fun sendWebRtcCandidate(roomId: String, sender: String, envelope: WebRtcSignalEnvelope) {
        val candKey = "${FirebaseKeys.cleanKey(sender)}_${System.currentTimeMillis()}_${(100..999).random()}"
        putRaw("data/webrtc_signals/$roomId/candidates/$candKey", json.encodeToString(WebRtcSignalEnvelope.serializer(), envelope))
    }

    suspend fun fetchWebRtcSignalsRaw(roomId: String): JsonObject? {
        val raw = getRaw("data/webrtc_signals/$roomId") ?: return null
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    suspend fun clearWebRtcRoom(roomId: String) {
        delete("data/webrtc_signals/$roomId")
        delete("data/webrtc_mesh/$roomId")
        delete("data/active_calls/$roomId")
    }

    // --- Call Logs & Active Group Calls ---

    suspend fun logCall(username: String, entry: CallLogEntry): Boolean {
        val key = FirebaseKeys.cleanKey(username)
        val body = json.encodeToString(CallLogEntry.serializer(), entry)
        return putRaw("data/call_logs/$key/${entry.id}", body)
    }

    suspend fun fetchCallLogs(username: String): List<CallLogEntry> {
        val key = FirebaseKeys.cleanKey(username)
        val raw = getRaw("data/call_logs/$key") ?: return emptyList()
        return parseObjectMap(raw) { k, obj ->
            CallLogEntry(
                id = obj.str("id").ifBlank { k },
                peerName = obj.str("peerName"),
                direction = obj.str("direction").ifBlank { "outgoing" },
                roomId = obj.str("room_id"),
                groupName = obj.str("group_name"),
                durationSec = obj.int("duration_sec"),
                time = obj.str("time"),
                timestamp = obj.long("timestamp")
            )
        }.sortedByDescending { it.timestamp }
    }

    suspend fun clearCallLogs(username: String): Boolean {
        val key = FirebaseKeys.cleanKey(username)
        return delete("data/call_logs/$key")
    }

    suspend fun registerGroupCallRoom(roomId: String, groupId: String, groupName: String, username: String) {
        val userKey = FirebaseKeys.cleanKey(username)
        val nowSec = System.currentTimeMillis() / 1000L
        putRaw("data/active_calls/$roomId/meta", """{"isGroup":true,"groupId":${jsonString(groupId)},"groupName":${jsonString(groupName)},"started_at":$nowSec}""")
        putRaw("data/active_calls/$roomId/participants/$userKey", """{"name":${jsonString(username)},"joined_at":$nowSec,"last_ping":$nowSec}""")
    }

    suspend fun pingGroupCallParticipant(roomId: String, username: String) {
        val userKey = FirebaseKeys.cleanKey(username)
        val nowSec = System.currentTimeMillis() / 1000L
        putRaw("data/active_calls/$roomId/participants/$userKey/last_ping", nowSec.toString())
    }

    suspend fun fetchGroupCallParticipants(roomId: String): List<String> {
        val raw = getRaw("data/active_calls/$roomId/participants") ?: return emptyList()
        val nowSec = System.currentTimeMillis() / 1000L
        val names = mutableListOf<String>()
        runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            root.values.forEach { el ->
                if (el is JsonObject) {
                    val name = el.str("name")
                    val lastPing = el.long("last_ping").let { if (it > 0L) it else el.long("joined_at") }
                    if (name.isNotBlank() && (nowSec - lastPing <= 45L)) {
                        names.add(name)
                    }
                }
            }
        }
        return names.distinctBy { it.lowercase() }.sorted()
    }

    suspend fun fetchActiveGroupCalls(): List<ActiveGroupCallRoom> {
        val raw = getRaw("data/active_calls") ?: return emptyList()
        val nowSec = System.currentTimeMillis() / 1000L
        val rooms = mutableListOf<ActiveGroupCallRoom>()
        runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            root.forEach { (roomId, roomEl) ->
                if (roomEl is JsonObject) {
                    val meta = roomEl["meta"] as? JsonObject ?: return@forEach
                    val isGroup = meta["isGroup"]?.jsonPrimitive?.booleanOrNull == true
                    if (!isGroup) return@forEach
                    val groupId = meta.str("groupId")
                    val groupName = meta.str("groupName").ifBlank { "Group Call" }
                    val startedAt = meta.long("started_at")
                    val partsObj = roomEl["participants"] as? JsonObject
                    val activeNames = mutableListOf<String>()
                    partsObj?.values?.forEach { pEl ->
                        if (pEl is JsonObject) {
                            val name = pEl.str("name")
                            val lastPing = pEl.long("last_ping").let { if (it > 0L) it else pEl.long("joined_at") }
                            if (name.isNotBlank() && (nowSec - lastPing <= 45L)) {
                                activeNames.add(name)
                            }
                        }
                    }
                    if (activeNames.isNotEmpty()) {
                        rooms.add(
                            ActiveGroupCallRoom(
                                roomId = roomId,
                                groupId = groupId,
                                groupName = groupName,
                                participants = activeNames.distinctBy { it.lowercase() }.sorted(),
                                startedAt = startedAt
                            )
                        )
                    }
                }
            }
        }
        return rooms.sortedByDescending { it.startedAt }
    }

    suspend fun sendMeshSignal(roomId: String, targetUserKey: String, envelope: WebRtcSignalEnvelope) {
        val sigId = "m_${System.currentTimeMillis()}_${(100..999).random()}"
        val body = json.encodeToString(WebRtcSignalEnvelope.serializer(), envelope)
        putRaw("data/webrtc_mesh/$roomId/$targetUserKey/$sigId", body)
    }

    suspend fun fetchAndClearMeshSignals(roomId: String, myUserKey: String): List<WebRtcSignalEnvelope> {
        val raw = getRaw("data/webrtc_mesh/$roomId/$myUserKey") ?: return emptyList()
        delete("data/webrtc_mesh/$roomId/$myUserKey")
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            root.values.mapNotNull { el ->
                runCatching { json.decodeFromString(WebRtcSignalEnvelope.serializer(), el.toString()) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    // --- Parsing Helpers ---

    private fun parseMessages(raw: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        val seen = mutableSetOf<String>()
        runCatching {
            val root = json.parseToJsonElement(raw)
            val entries = when (root) {
                is JsonObject -> root.entries.map { it.key to it.value }
                is JsonArray -> root.mapIndexed { idx, el -> idx.toString() to el }
                else -> emptyList()
            }
            for ((key, elem) in entries) {
                if (elem is JsonObject) {
                    val sender = elem.str("sender")
                    val text = elem.str("text")
                    val ts = elem.long("timestamp")
                    val time = elem.str("time")
                    val isVoice = elem["isVoice"]?.jsonPrimitive?.booleanOrNull == true ||
                        elem.str("audio").isNotBlank() ||
                        elem.str("audio_id").isNotBlank()
                    val sig = "${sender.lowercase()}|$text|$isVoice|$time|$ts"
                    if (seen.add(sig) && (sender.isNotBlank() || text.isNotBlank() || isVoice)) {
                        result.add(
                            ChatMessage(
                                id = key,
                                sender = sender,
                                recipient = elem.str("recipient"),
                                groupId = elem.str("groupId"),
                                text = text,
                                isVoice = isVoice,
                                audio = elem.str("audio"),
                                audioId = elem.str("audio_id"),
                                duration = elem.int("duration"),
                                sizeKb = elem.double("size_kb"),
                                time = time,
                                timestamp = ts,
                                reaction = elem.str("reaction")
                            )
                        )
                    }
                }
            }
        }
        return result.sortedWith(compareBy({ it.timestamp }, { it.id }))
    }

    private fun <T> parseObjectMap(raw: String, mapper: (String, JsonObject) -> T): List<T> {
        val list = mutableListOf<T>()
        runCatching {
            val root = json.parseToJsonElement(raw)
            if (root is JsonObject) {
                root.forEach { (k, v) ->
                    if (v is JsonObject) {
                        list.add(mapper(k, v))
                    }
                }
            }
        }
        return list
    }

    private fun jsonString(value: String): String {
        return json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(value))
    }

    private fun JsonObject.str(key: String): String {
        val el = this[key] ?: return ""
        return if (el is JsonNull) "" else runCatching { el.jsonPrimitive.content }.getOrDefault("")
    }

    private fun JsonObject.long(key: String): Long {
        val el = this[key] ?: return 0L
        return if (el is JsonNull) 0L else runCatching { el.jsonPrimitive.longOrNull ?: 0L }.getOrDefault(0L)
    }

    private fun JsonObject.int(key: String): Int {
        val el = this[key] ?: return 0
        return if (el is JsonNull) 0 else runCatching { el.jsonPrimitive.intOrNull ?: 0 }.getOrDefault(0)
    }

    private fun JsonObject.double(key: String): Double {
        val el = this[key] ?: return 0.0
        return if (el is JsonNull) 0.0 else runCatching { el.jsonPrimitive.doubleOrNull ?: 0.0 }.getOrDefault(0.0)
    }

    private fun JsonPrimitive.contentOrNullCompat(): String? = if (isString) content else contentOrNull
    private val JsonPrimitive.contentOrNull: String?
        get() = if (this is JsonNull) null else content
}
