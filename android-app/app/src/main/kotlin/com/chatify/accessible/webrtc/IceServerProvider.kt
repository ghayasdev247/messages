package com.chatify.accessible.webrtc

import android.util.Log
import com.chatify.accessible.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.webrtc.PeerConnection
import java.util.concurrent.TimeUnit

object IceServerProvider {
    private const val TAG = "IceServerProvider"
    private const val CACHE_TTL_MS = 10 * 60 * 1000L

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    private var cachedServers: List<PeerConnection.IceServer>? = null
    @Volatile
    private var cacheTimestampMs: Long = 0L

    private fun baseStunServers(): List<PeerConnection.IceServer> {
        return listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        )
    }

    /**
     * Fetches live TURN credentials from Metered.ca when METERED_DOMAIN and METERED_API_KEY
     * are set in local.properties (injected via BuildConfig, never committed to git).
     * Falls back cleanly to public Google & Cloudflare STUN servers.
     */
    suspend fun getIceServers(): List<PeerConnection.IceServer> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = cachedServers
        if (cached != null && (now - cacheTimestampMs) < CACHE_TTL_MS) {
            return@withContext cached
        }

        val turnUser = BuildConfig.METERED_TURN_USERNAME.trim()
        val turnPass = BuildConfig.METERED_TURN_PASSWORD.trim()
        if (turnUser.isNotBlank() && turnPass.isNotBlank()) {
            val staticServers = mutableListOf<PeerConnection.IceServer>()
            staticServers.addAll(baseStunServers())
            staticServers.add(PeerConnection.IceServer.builder("stun:stun.relay.metered.ca:80").createIceServer())
            staticServers.add(
                PeerConnection.IceServer.builder("turn:global.relay.metered.ca:80")
                    .setUsername(turnUser).setPassword(turnPass).createIceServer()
            )
            staticServers.add(
                PeerConnection.IceServer.builder("turn:global.relay.metered.ca:80?transport=tcp")
                    .setUsername(turnUser).setPassword(turnPass).createIceServer()
            )
            staticServers.add(
                PeerConnection.IceServer.builder("turn:global.relay.metered.ca:443")
                    .setUsername(turnUser).setPassword(turnPass).createIceServer()
            )
            staticServers.add(
                PeerConnection.IceServer.builder("turns:global.relay.metered.ca:443?transport=tcp")
                    .setUsername(turnUser).setPassword(turnPass).createIceServer()
            )
            Log.d(TAG, "Loaded ${staticServers.size} ICE servers (live Metered global relay).")
            cachedServers = staticServers
            cacheTimestampMs = now
            return@withContext staticServers
        }

        val domain = BuildConfig.METERED_DOMAIN.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
        val apiKey = BuildConfig.METERED_API_KEY.trim()

        if (domain.isBlank() || apiKey.isBlank()) {
            Log.w(TAG, "METERED_DOMAIN / METERED_API_KEY not set in local.properties; using STUN only.")
            return@withContext baseStunServers()
        }

        val result = mutableListOf<PeerConnection.IceServer>()
        result.addAll(baseStunServers())

        runCatching {
            val url = "https://$domain/api/v1/turn/credentials?apiKey=$apiKey"
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Metered TURN API HTTP ${resp.code}")
                    return@use
                }
                val body = resp.body?.string() ?: return@use
                val arr = json.parseToJsonElement(body).jsonArray
                for (elem in arr) {
                    val obj = elem.jsonObject
                    val urlsEl = obj["urls"] ?: continue
                    val urls = runCatching {
                        urlsEl.jsonArray.map { it.jsonPrimitive.content }
                    }.getOrElse {
                        listOf(urlsEl.jsonPrimitive.content)
                    }.filter { it.isNotBlank() }

                    val username = obj["username"]?.jsonPrimitive?.content ?: ""
                    val credential = obj["credential"]?.jsonPrimitive?.content ?: ""
                    if (urls.isNotEmpty()) {
                        val builder = PeerConnection.IceServer.builder(urls)
                        if (username.isNotBlank() && credential.isNotBlank()) {
                            builder.setUsername(username).setPassword(credential)
                        }
                        result.add(builder.createIceServer())
                    }
                }
                Log.d(TAG, "Loaded ${result.size} ICE servers (including live Metered TURN).")
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to fetch Metered TURN credentials", e)
        }

        cachedServers = result
        cacheTimestampMs = now
        result
    }
}
