package com.chatify.accessible.webrtc

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.chatify.accessible.data.FirebaseKeys
import com.chatify.accessible.data.FirebaseRtdbClient
import com.chatify.accessible.data.WebRtcCandidate
import com.chatify.accessible.data.WebRtcSdp
import com.chatify.accessible.data.WebRtcSignalEnvelope
import com.chatify.accessible.notify.ActiveCallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

enum class CallPhase {
    IDLE,
    CALLING,
    INCOMING,
    CONNECTING,
    CONNECTED,
    ENDED
}

data class ActiveCallUiState(
    val phase: CallPhase = CallPhase.IDLE,
    val roomId: String = "",
    val peerName: String = "",
    val isCaller: Boolean = false,
    val isGroupCall: Boolean = false,
    val groupId: String = "",
    val participants: List<String> = emptyList(),
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val durationSec: Int = 0,
    val statusText: String = ""
)

class WebRtcCallManager(
    private val context: Context,
    private val firebase: FirebaseRtdbClient,
    private val onAnnounce: (String) -> Unit
) {
    private val tag = "WebRtcCallManager"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var factory: PeerConnectionFactory? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var peerConnection: PeerConnection? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    // Group WebRTC Mesh (up to 5 participants)
    private val meshPeers = mutableMapOf<String, PeerConnection>()
    private val meshCandidateQueues = mutableMapOf<String, MutableList<IceCandidate>>()
    private val meshHasRemoteDesc = mutableSetOf<String>()
    private var myActiveUsername: String = ""

    private var signalingJob: Job? = null
    private var timerJob: Job? = null

    private val candidateQueue = mutableListOf<IceCandidate>()
    private val processedSignalKeys = mutableSetOf<String>()
    private var hasRemoteDescription = false

    private val _callState = MutableStateFlow(ActiveCallUiState())
    val callState: StateFlow<ActiveCallUiState> = _callState.asStateFlow()

    private fun ensureFactory() {
        if (factory != null) return
        val initOptions = PeerConnectionFactory.InitializationOptions.builder(context)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)

        audioDeviceModule = JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()

        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioDeviceModule)
            .createPeerConnectionFactory()
    }

    private fun fallbackStunServers(): List<PeerConnection.IceServer> {
        return listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        )
    }

    @Volatile
    private var resolvedIceServers: List<PeerConnection.IceServer>? = null

    fun startSession(
        roomId: String,
        myUsername: String,
        peerName: String,
        isCaller: Boolean
    ) {
        endCallInternal(clearRemote = false, notifyUser = false, stopService = false)
        candidateQueue.clear()
        processedSignalKeys.clear()
        hasRemoteDescription = false

        _callState.value = ActiveCallUiState(
            phase = if (isCaller) CallPhase.CALLING else CallPhase.CONNECTING,
            roomId = roomId,
            peerName = peerName,
            isCaller = isCaller,
            isMuted = false,
            isSpeakerOn = false,
            durationSec = 0,
            statusText = if (isCaller) "Calling $peerName..." else "Connecting to $peerName..."
        )

        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }
        ActiveCallService.start(
            context = context,
            peerName = peerName,
            statusText = if (isCaller) "Calling $peerName..." else "Connecting to $peerName..."
        )

        try {
            ensureFactory()
            scope.launch {
                val iceServers = runCatching { IceServerProvider.getIceServers() }
                    .getOrDefault(fallbackStunServers())
                resolvedIceServers = iceServers
                setupSinglePeerConnection(iceServers, roomId, myUsername, peerName, isCaller)
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to start WebRTC session", e)
            onAnnounce("Failed to initialize voice call: ${e.message}")
            endCall(notifyUser = false)
        }
    }

    private fun setupSinglePeerConnection(
        iceServers: List<PeerConnection.IceServer>,
        roomId: String,
        myUsername: String,
        peerName: String,
        isCaller: Boolean
    ) {
        if (_callState.value.phase == CallPhase.IDLE || _callState.value.phase == CallPhase.ENDED) return
        try {
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            val pc = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState?) {
                    Log.d(tag, "SIGNAL_STATE=$state")
                }

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                    Log.d(tag, "ICE_STATE=$state")
                    when (state) {
                        PeerConnection.IceConnectionState.CHECKING -> {
                            _callState.value = _callState.value.copy(
                                phase = CallPhase.CONNECTING,
                                statusText = "Connecting audio with $peerName..."
                            )
                        }
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            _callState.value = _callState.value.copy(
                                phase = CallPhase.CONNECTED,
                                statusText = "Connected with $peerName"
                            )
                            ActiveCallService.update(context, peerName, "Connected")
                            startDurationTimer()
                            onAnnounce("Call connected with $peerName.")
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            _callState.value = _callState.value.copy(
                                statusText = "Connection failed (NAT/TURN). Trying again..."
                            )
                            onAnnounce("Call connection failed. Please check internet connection.")
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            _callState.value = _callState.value.copy(
                                statusText = "Connection unstable ($state)"
                            )
                        }
                        else -> Unit
                    }
                }

                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit

                override fun onIceCandidate(candidate: IceCandidate?) {
                    candidate ?: return
                    scope.launch {
                        firebase.sendWebRtcCandidate(
                            roomId = roomId,
                            sender = myUsername,
                            envelope = WebRtcSignalEnvelope(
                                type = "candidate",
                                sender = myUsername,
                                room = roomId,
                                candidate = WebRtcCandidate(
                                    candidate = candidate.sdp,
                                    sdpMid = candidate.sdpMid ?: "",
                                    sdpMLineIndex = candidate.sdpMLineIndex
                                )
                            )
                        )
                    }
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
                override fun onAddStream(stream: MediaStream?) = Unit
                override fun onRemoveStream(stream: MediaStream?) = Unit
                override fun onDataChannel(channel: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit
                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    Log.d(tag, "REMOTE_AUDIO_TRACK_RECEIVED")
                }
            }) ?: return

            peerConnection = pc

            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            }
            val audioSource = factory?.createAudioSource(audioConstraints)
            localAudioSource = audioSource
            val audioTrack = factory?.createAudioTrack("ARDAMSa0", audioSource)
            localAudioTrack = audioTrack
            if (audioTrack != null) {
                audioTrack.setEnabled(true)
                pc.addTrack(audioTrack, listOf("ARDAMS"))
            }

            scope.launch {
                firebase.joinActiveCallRoom(roomId, myUsername)
            }

            if (isCaller) {
                createAndSendOffer(pc, roomId, myUsername)
            }

            startSignalingPoll(roomId, myUsername)
        } catch (e: Exception) {
            Log.e(tag, "Failed to start WebRTC session", e)
            onAnnounce("Failed to initialize voice call: ${e.message}")
            endCall(notifyUser = false)
        }
    }

    private fun createAndSendOffer(pc: PeerConnection, roomId: String, myUsername: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        _callState.value = _callState.value.copy(statusText = "Ringing (Offer sent)...")
                        scope.launch {
                            firebase.sendWebRtcOffer(
                                roomId,
                                WebRtcSignalEnvelope(
                                    type = "offer",
                                    sender = myUsername,
                                    room = roomId,
                                    sdp = WebRtcSdp(type = "offer", sdp = desc.description)
                                )
                            )
                        }
                    }
                    override fun onSetFailure(error: String?) {
                        Log.e(tag, "setLocalDescription(offer) failed: $error")
                        _callState.value = _callState.value.copy(statusText = "Offer error: $error")
                    }
                }, desc)
            }
            override fun onCreateFailure(error: String?) {
                Log.e(tag, "createOffer failed: $error")
                _callState.value = _callState.value.copy(statusText = "Create offer failed: $error")
            }
        }, constraints)
    }

    private fun startSignalingPoll(roomId: String, myUsername: String) {
        signalingJob?.cancel()
        signalingJob = scope.launch {
            while (isActive && _callState.value.phase != CallPhase.IDLE && _callState.value.phase != CallPhase.ENDED) {
                val obj = firebase.fetchWebRtcSignalsRaw(roomId)
                val pc = peerConnection
                if (obj != null && pc != null) {
                    // Offer
                    obj["offer"]?.let { offerEl ->
                        runCatching {
                            val o = offerEl.jsonObject
                            val sender = o["sender"]?.jsonPrimitive?.content ?: ""
                            if (!sender.equals(myUsername, ignoreCase = true) && processedSignalKeys.add("offer")) {
                                val sdpStr = o["sdp"]?.jsonObject?.get("sdp")?.jsonPrimitive?.content
                                    ?: o["sdp"]?.jsonPrimitive?.content ?: ""
                                if (sdpStr.isNotBlank()) {
                                    applyRemoteOfferAndAnswer(pc, roomId, myUsername, sdpStr)
                                }
                            }
                        }
                    }
                    // Answer
                    obj["answer"]?.let { ansEl ->
                        runCatching {
                            val a = ansEl.jsonObject
                            val sender = a["sender"]?.jsonPrimitive?.content ?: ""
                            if (!sender.equals(myUsername, ignoreCase = true) && processedSignalKeys.add("answer")) {
                                val sdpStr = a["sdp"]?.jsonObject?.get("sdp")?.jsonPrimitive?.content
                                    ?: a["sdp"]?.jsonPrimitive?.content ?: ""
                                if (sdpStr.isNotBlank() && pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                                    val desc = SessionDescription(SessionDescription.Type.ANSWER, sdpStr)
                                    pc.setRemoteDescription(object : SimpleSdpObserver() {
                                        override fun onSetSuccess() {
                                            hasRemoteDescription = true
                                            drainCandidateQueue(pc)
                                        }
                                    }, desc)
                                }
                            }
                        }
                    }
                    // Candidates
                    obj["candidates"]?.let { candsEl ->
                        runCatching {
                            val candsObj = candsEl.jsonObject
                            candsObj.forEach { (key, valEl) ->
                                if (processedSignalKeys.add("cand_$key")) {
                                    val cObj = valEl.jsonObject
                                    val sender = cObj["sender"]?.jsonPrimitive?.content ?: ""
                                    if (!sender.equals(myUsername, ignoreCase = true)) {
                                        val candInner = cObj["candidate"]?.jsonObject
                                        val sdp = candInner?.get("candidate")?.jsonPrimitive?.content ?: ""
                                        val sdpMid = candInner?.get("sdpMid")?.jsonPrimitive?.content ?: "0"
                                        val sdpMLineIndex = candInner?.get("sdpMLineIndex")?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                                        if (sdp.isNotBlank()) {
                                            val ice = IceCandidate(sdpMid, sdpMLineIndex, sdp)
                                            synchronized(candidateQueue) {
                                                if (!hasRemoteDescription) {
                                                    candidateQueue.add(ice)
                                                } else {
                                                    pc.addIceCandidate(ice)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                delay(1000L)
            }
        }
    }

    private fun applyRemoteOfferAndAnswer(
        pc: PeerConnection,
        roomId: String,
        myUsername: String,
        offerSdp: String
    ) {
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                hasRemoteDescription = true
                drainCandidateQueue(pc)
                _callState.value = _callState.value.copy(statusText = "Answering call...")
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                _callState.value = _callState.value.copy(statusText = "Connecting audio...")
                                scope.launch {
                                    firebase.sendWebRtcAnswer(
                                        roomId,
                                        WebRtcSignalEnvelope(
                                            type = "answer",
                                            sender = myUsername,
                                            room = roomId,
                                            sdp = WebRtcSdp(type = "answer", sdp = desc.description)
                                        )
                                    )
                                }
                            }
                            override fun onSetFailure(error: String?) {
                                Log.e(tag, "setLocalDescription(answer) failed: $error")
                                _callState.value = _callState.value.copy(statusText = "Answer error: $error")
                            }
                        }, desc)
                    }
                    override fun onCreateFailure(error: String?) {
                        Log.e(tag, "createAnswer failed: $error")
                        _callState.value = _callState.value.copy(statusText = "Create answer failed: $error")
                    }
                }, MediaConstraints())
            }
            override fun onSetFailure(error: String?) {
                Log.e(tag, "setRemoteDescription(offer) failed: $error")
                _callState.value = _callState.value.copy(statusText = "Remote offer error: $error")
            }
        }, remoteDesc)
    }

    private fun drainCandidateQueue(pc: PeerConnection) {
        synchronized(candidateQueue) {
            for (ice in candidateQueue) {
                runCatching { pc.addIceCandidate(ice) }
            }
            candidateQueue.clear()
        }
    }

    fun startGroupMeshSession(
        roomId: String,
        groupId: String,
        groupName: String,
        myUsername: String
    ) {
        endCallInternal(clearRemote = false, notifyUser = false, stopService = false)
        myActiveUsername = myUsername
        val myKey = FirebaseKeys.cleanKey(myUsername)

        _callState.value = ActiveCallUiState(
            phase = CallPhase.CONNECTED,
            roomId = roomId,
            peerName = groupName,
            isCaller = false,
            isGroupCall = true,
            groupId = groupId,
            participants = listOf(myUsername),
            isMuted = false,
            isSpeakerOn = true,
            durationSec = 0,
            statusText = "Live Group Call — Waiting for others..."
        )

        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = true
        }
        ActiveCallService.start(
            context = context,
            peerName = groupName,
            statusText = "Group call active"
        )

        try {
            ensureFactory()
            val audioConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            }
            val audioSource = factory?.createAudioSource(audioConstraints)
            localAudioSource = audioSource
            val audioTrack = factory?.createAudioTrack("ARDAMSa0", audioSource)
            localAudioTrack = audioTrack
            audioTrack?.setEnabled(true)

            startDurationTimer()
            onAnnounce("Joined group voice call in $groupName.")

            signalingJob = scope.launch {
                resolvedIceServers = runCatching { IceServerProvider.getIceServers() }
                    .getOrDefault(fallbackStunServers())
                firebase.registerGroupCallRoom(roomId, groupId, groupName, myUsername)
                var lastPingAt = System.currentTimeMillis()
                while (isActive && _callState.value.phase != CallPhase.IDLE && _callState.value.phase != CallPhase.ENDED) {
                    if (System.currentTimeMillis() - lastPingAt > 10_000L) {
                        firebase.pingGroupCallParticipant(roomId, myUsername)
                        lastPingAt = System.currentTimeMillis()
                    }

                    // 1. Discover active participants (max 5 in mesh)
                    val activeNames = firebase.fetchGroupCallParticipants(roomId)
                    _callState.value = _callState.value.copy(
                        participants = activeNames.ifEmpty { listOf(myUsername) },
                        statusText = if (activeNames.size <= 1) {
                            "Live Group Call (1 participant)"
                        } else {
                            "Live Group Call (${activeNames.size} participants)"
                        }
                    )

                    val activeKeys = activeNames.map { FirebaseKeys.cleanKey(it) }.toSet()
                    // Remove departed peers WITHOUT holding lock during close/dispose (prevents deadlock)
                    val departedPcs = synchronized(meshPeers) {
                        val toRemove = meshPeers.keys.filter { it !in activeKeys }
                        toRemove.mapNotNull { dk ->
                            meshCandidateQueues.remove(dk)
                            meshHasRemoteDesc.remove(dk)
                            meshPeers.remove(dk)
                        }
                    }
                    departedPcs.forEach { pc ->
                        runCatching { pc.close() }
                        runCatching { pc.dispose() }
                    }

                    // Connect to newly discovered peers (deterministic offerer: lower key creates offer)
                    for (peerName in activeNames.take(5)) {
                        val peerKey = FirebaseKeys.cleanKey(peerName)
                        if (peerKey == myKey) continue
                        val exists = synchronized(meshPeers) { meshPeers.containsKey(peerKey) }
                        if (!exists) {
                            val pc = createMeshPeerConnection(roomId, myUsername, myKey, peerKey)
                            if (pc != null && myKey < peerKey) {
                                val offerConstraints = MediaConstraints().apply {
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
                                }
                                pc.createOffer(object : SimpleSdpObserver() {
                                    override fun onCreateSuccess(desc: SessionDescription?) {
                                        desc ?: return
                                        pc.setLocalDescription(object : SimpleSdpObserver() {
                                            override fun onSetSuccess() {
                                                scope.launch {
                                                    firebase.sendMeshSignal(
                                                        roomId,
                                                        peerKey,
                                                        WebRtcSignalEnvelope(
                                                            type = "offer",
                                                            sender = myUsername,
                                                            room = roomId,
                                                            sdp = WebRtcSdp(type = "offer", sdp = desc.description)
                                                        )
                                                    )
                                                }
                                            }
                                        }, desc)
                                    }
                                }, offerConstraints)
                            }
                        }
                    }

                    // 2. Process incoming mesh signals
                    val incoming = firebase.fetchAndClearMeshSignals(roomId, myKey)
                    for (sig in incoming) {
                        val senderKey = FirebaseKeys.cleanKey(sig.sender)
                        if (senderKey == myKey || senderKey.isBlank()) continue
                        val pc = synchronized(meshPeers) { meshPeers[senderKey] }
                            ?: createMeshPeerConnection(roomId, myUsername, myKey, senderKey)
                            ?: continue

                        when (sig.type) {
                            "offer" -> {
                                val sdpStr = sig.sdp?.sdp ?: continue
                                val remote = SessionDescription(SessionDescription.Type.OFFER, sdpStr)
                                pc.setRemoteDescription(object : SimpleSdpObserver() {
                                    override fun onSetSuccess() {
                                        synchronized(meshHasRemoteDesc) { meshHasRemoteDesc.add(senderKey) }
                                        drainMeshCandidates(senderKey, pc)
                                        pc.createAnswer(object : SimpleSdpObserver() {
                                            override fun onCreateSuccess(desc: SessionDescription?) {
                                                desc ?: return
                                                pc.setLocalDescription(object : SimpleSdpObserver() {
                                                    override fun onSetSuccess() {
                                                        scope.launch {
                                                            firebase.sendMeshSignal(
                                                                roomId,
                                                                senderKey,
                                                                WebRtcSignalEnvelope(
                                                                    type = "answer",
                                                                    sender = myUsername,
                                                                    room = roomId,
                                                                    sdp = WebRtcSdp(type = "answer", sdp = desc.description)
                                                                )
                                                            )
                                                        }
                                                    }
                                                }, desc)
                                            }
                                        }, MediaConstraints())
                                    }
                                }, remote)
                            }
                            "answer" -> {
                                val sdpStr = sig.sdp?.sdp ?: continue
                                if (pc.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                                    val remote = SessionDescription(SessionDescription.Type.ANSWER, sdpStr)
                                    pc.setRemoteDescription(object : SimpleSdpObserver() {
                                        override fun onSetSuccess() {
                                            synchronized(meshHasRemoteDesc) { meshHasRemoteDesc.add(senderKey) }
                                            drainMeshCandidates(senderKey, pc)
                                        }
                                    }, remote)
                                }
                            }
                            "candidate" -> {
                                val c = sig.candidate ?: continue
                                if (c.candidate.isNotBlank()) {
                                    val ice = IceCandidate(c.sdpMid.ifBlank { "0" }, c.sdpMLineIndex, c.candidate)
                                    val ready = synchronized(meshHasRemoteDesc) { meshHasRemoteDesc.contains(senderKey) }
                                    if (ready) {
                                        runCatching { pc.addIceCandidate(ice) }
                                    } else {
                                        synchronized(meshCandidateQueues) {
                                            meshCandidateQueues.getOrPut(senderKey) { mutableListOf() }.add(ice)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    delay(1200L)
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Group mesh call failed", e)
            onAnnounce("Failed to join group call: ${e.message}")
            endCall(clearRemote = false, notifyUser = false)
        }
    }

    private fun createMeshPeerConnection(
        roomId: String,
        myUsername: String,
        myKey: String,
        peerKey: String
    ): PeerConnection? {
        val rtcConfig = PeerConnection.RTCConfiguration(resolvedIceServers ?: fallbackStunServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = factory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                Log.d(tag, "MESH[$peerKey] ICE=$state")
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
                scope.launch {
                    firebase.sendMeshSignal(
                        roomId,
                        peerKey,
                        WebRtcSignalEnvelope(
                            type = "candidate",
                            sender = myUsername,
                            room = roomId,
                            candidate = WebRtcCandidate(
                                candidate = candidate.sdp,
                                sdpMid = candidate.sdpMid ?: "0",
                                sdpMLineIndex = candidate.sdpMLineIndex
                            )
                        )
                    )
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                Log.d(tag, "MESH[$peerKey] REMOTE_AUDIO_TRACK")
            }
        }) ?: return null

        localAudioTrack?.let { pc.addTrack(it, listOf("ARDAMS_$myKey")) }
        synchronized(meshPeers) { meshPeers[peerKey] = pc }
        return pc
    }

    private fun drainMeshCandidates(peerKey: String, pc: PeerConnection) {
        val list = synchronized(meshCandidateQueues) { meshCandidateQueues.remove(peerKey) } ?: return
        for (ice in list) {
            runCatching { pc.addIceCandidate(ice) }
        }
    }

    private fun startDurationTimer() {
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            while (isActive && _callState.value.phase == CallPhase.CONNECTED) {
                delay(1000L)
                _callState.value = _callState.value.copy(durationSec = _callState.value.durationSec + 1)
            }
        }
    }

    fun toggleMute() {
        val newMuted = !_callState.value.isMuted
        localAudioTrack?.setEnabled(!newMuted)
        _callState.value = _callState.value.copy(isMuted = newMuted)
        onAnnounce(if (newMuted) "Microphone muted." else "Microphone unmuted.")
    }

    fun toggleSpeaker() {
        val newSpeaker = !_callState.value.isSpeakerOn
        runCatching {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = newSpeaker
        }
        _callState.value = _callState.value.copy(isSpeakerOn = newSpeaker)
        onAnnounce(if (newSpeaker) "Speakerphone on." else "Speakerphone off.")
    }

    fun endCall(clearRemote: Boolean = true, notifyUser: Boolean = true) {
        endCallInternal(clearRemote, notifyUser, stopService = true)
    }

    private fun endCallInternal(
        clearRemote: Boolean,
        notifyUser: Boolean,
        stopService: Boolean = true
    ) {
        val roomId = _callState.value.roomId
        val wasGroup = _callState.value.isGroupCall
        val myUser = myActiveUsername
        signalingJob?.cancel()
        signalingJob = null
        timerJob?.cancel()
        timerJob = null

        val peersToDispose = synchronized(meshPeers) {
            val copy = meshPeers.values.toList()
            meshPeers.clear()
            copy
        }
        peersToDispose.forEach { pc ->
            runCatching { pc.close() }
            runCatching { pc.dispose() }
        }
        synchronized(meshCandidateQueues) { meshCandidateQueues.clear() }
        synchronized(meshHasRemoteDesc) { meshHasRemoteDesc.clear() }

        runCatching { localAudioTrack?.setEnabled(false) }
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null

        runCatching { localAudioSource?.dispose() }
        localAudioSource = null

        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null

        synchronized(candidateQueue) {
            candidateQueue.clear()
        }
        hasRemoteDescription = false

        runCatching {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
        }

        if (roomId.isNotBlank()) {
            if (wasGroup && myUser.isNotBlank()) {
                scope.launch {
                    firebase.leaveActiveCallRoom(roomId, myUser)
                    val remaining = firebase.fetchGroupCallParticipants(roomId)
                    if (remaining.isEmpty()) {
                        firebase.clearWebRtcRoom(roomId)
                    }
                }
            } else if (clearRemote) {
                scope.launch { firebase.clearWebRtcRoom(roomId) }
            }
        }

        if (stopService) {
            ActiveCallService.stop(context)
        }

        _callState.value = ActiveCallUiState(phase = CallPhase.IDLE)
        if (notifyUser) onAnnounce("Call ended.")
    }

    fun release() {
        endCallInternal(clearRemote = false, notifyUser = false)
        runCatching { factory?.dispose() }
        factory = null
        runCatching { audioDeviceModule?.release() }
        audioDeviceModule = null
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }
}
