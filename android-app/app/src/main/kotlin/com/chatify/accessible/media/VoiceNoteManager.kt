package com.chatify.accessible.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val activeMessageId: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0
)

class VoiceNoteManager(private val context: Context) {
    private val tag = "VoiceNoteManager"
    private val cacheDir: File by lazy {
        File(context.cacheDir, "voice_notes").apply { if (!exists()) mkdirs() }
    }

    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartTimeMs: Long = 0L

    private var player: MediaPlayer? = null
    private var progressJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    /**
     * Starts recording with MPEG-4/AAC (24 kbps, 16 kHz mono) first for universal Android/Web support,
     * falling back to THREE_GPP/AMR_NB if the device rejects AAC.
     * Returns null on success, or a human-readable error message on failure.
     */
    fun startRecording(): String? {
        stopPlayback()
        stopRecordingInternal()
        if (!cacheDir.exists()) cacheDir.mkdirs()

        val aacResult = tryStartWithFormat(
            extension = "m4a",
            outputFormat = MediaRecorder.OutputFormat.MPEG_4,
            encoder = MediaRecorder.AudioEncoder.AAC,
            bitRate = 24000,
            sampleRate = 16000
        )
        if (aacResult == null) return null
        Log.w(tag, "AAC recording failed ($aacResult), falling back to AMR_NB")

        val amrResult = tryStartWithFormat(
            extension = "3gp",
            outputFormat = MediaRecorder.OutputFormat.THREE_GPP,
            encoder = MediaRecorder.AudioEncoder.AMR_NB,
            bitRate = 12200,
            sampleRate = 8000
        )
        if (amrResult == null) return null
        Log.e(tag, "AMR_NB fallback also failed ($amrResult)")
        return amrResult
    }

    private fun tryStartWithFormat(
        extension: String,
        outputFormat: Int,
        encoder: Int,
        bitRate: Int,
        sampleRate: Int
    ): String? {
        val file = File(cacheDir, "rec_${System.currentTimeMillis()}.$extension")
        var rec: MediaRecorder? = null
        return try {
            rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(outputFormat)
            rec.setAudioEncoder(encoder)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(sampleRate)
            rec.setAudioEncodingBitRate(bitRate)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()

            recorder = rec
            recordingFile = file
            recordingStartTimeMs = System.currentTimeMillis()
            _isRecording.value = true
            null
        } catch (e: Exception) {
            Log.e(tag, "tryStartWithFormat($extension) failed", e)
            runCatching { rec?.reset() }
            runCatching { rec?.release() }
            runCatching { file.delete() }
            recorder = null
            _isRecording.value = false
            e.localizedMessage ?: e.javaClass.simpleName
        }
    }

    /**
     * Stops recording and returns Triple(base64Audio, durationSec, sizeKb), or null if failed/empty.
     */
    fun stopRecordingAndEncode(): Triple<String, Int, Double>? {
        val file = recordingFile
        val durationSec = ((System.currentTimeMillis() - recordingStartTimeMs) / 1000L).toInt().coerceAtLeast(1)
        stopRecordingInternal()
        if (file == null || !file.exists() || file.length() == 0L) return null
        return runCatching {
            val bytes = file.readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val sizeKb = ((bytes.size / 1024.0) * 10.0).toInt() / 10.0
            Triple(b64, durationSec, sizeKb)
        }.getOrNull()
    }

    fun cancelRecording() {
        val file = recordingFile
        stopRecordingInternal()
        runCatching { file?.delete() }
    }

    private fun stopRecordingInternal() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        _isRecording.value = false
    }

    fun togglePlayBase64(messageId: String, base64Audio: String) {
        val current = _playbackState.value
        if (current.activeMessageId == messageId && player != null) {
            if (current.isPlaying) {
                runCatching { player?.pause() }
                _playbackState.value = current.copy(isPlaying = false)
            } else {
                runCatching { player?.start() }
                _playbackState.value = current.copy(isPlaying = true)
            }
            return
        }

        stopPlayback()
        val cachedFile = resolveCachedFile(messageId, base64Audio) ?: return
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(cachedFile.absolutePath)
                prepare()
                setOnCompletionListener {
                    _playbackState.value = PlaybackState()
                    progressJob?.cancel()
                }
                start()
            }
            player = mp
            _playbackState.value = PlaybackState(
                activeMessageId = messageId,
                isPlaying = true,
                positionMs = 0,
                durationMs = mp.duration.coerceAtLeast(1)
            )
            progressJob = scope.launch {
                while (isActive && player != null) {
                    val p = player ?: break
                    val playing = runCatching { p.isPlaying }.getOrDefault(false)
                    if (playing) {
                        _playbackState.value = _playbackState.value.copy(
                            isPlaying = true,
                            positionMs = runCatching { p.currentPosition }.getOrDefault(0),
                            durationMs = runCatching { p.duration }.getOrDefault(1).coerceAtLeast(1)
                        )
                    }
                    delay(250L)
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Playback failed", e)
            stopPlayback()
        }
    }

    fun seekTo(positionMs: Int) {
        val mp = player ?: return
        runCatching {
            val clamped = positionMs.coerceIn(0, mp.duration.coerceAtLeast(0))
            mp.seekTo(clamped)
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
        }
    }

    fun jumpBy(deltaMs: Int) {
        val mp = player ?: return
        runCatching {
            seekTo(mp.currentPosition + deltaMs)
        }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        progressJob = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        _playbackState.value = PlaybackState()
    }

    fun release() {
        stopRecordingInternal()
        stopPlayback()
    }

    private fun resolveCachedFile(messageId: String, base64Audio: String): File? {
        if (base64Audio.isBlank()) return null
        val safeName = messageId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "voice" }
        val existing = listOf("m4a", "3gp", "webm")
            .map { File(cacheDir, "$safeName.$it") }
            .firstOrNull { it.exists() && it.length() > 0L }
        if (existing != null) return existing

        val ext = when {
            base64Audio.contains("audio/webm", ignoreCase = true) -> "webm"
            base64Audio.contains("audio/3gpp", ignoreCase = true) -> "3gp"
            else -> "m4a"
        }
        val file = File(cacheDir, "$safeName.$ext")
        return runCatching {
            val cleanB64 = base64Audio.substringAfter(",", base64Audio).replace(Regex("\\s+"), "")
            val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
            file.writeBytes(bytes)
            file
        }.getOrNull()
    }
}
