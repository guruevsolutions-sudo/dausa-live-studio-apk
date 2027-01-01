package com.dausalive.studio

import android.media.MediaCodec
import android.util.Log
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

class MultiRtmpManager(private val onEvent: (targetId: String, state: String, message: String) -> Unit) {

    private val tag = "MultiRtmpManager"
    private val clients = ConcurrentHashMap<String, RtmpClient>()

    @Volatile
    private var cachedSps: ByteArray? = null
    @Volatile
    private var cachedPps: ByteArray? = null
    @Volatile
    private var audioSampleRate: Int = 48000
    @Volatile
    private var audioStereo: Boolean = true
    @Volatile
    private var width: Int = 1280
    @Volatile
    private var height: Int = 720
    @Volatile
    private var fps: Int = 30

    fun configureStream(w: Int, h: Int, frameRate: Int, sampleRate: Int, isStereo: Boolean) {
        width = if (w > 0) w else 1280
        height = if (h > 0) h else 720
        fps = if (frameRate > 0) frameRate else 30
        audioSampleRate = if (sampleRate > 0) sampleRate else 48000
        audioStereo = isStereo
    }

    fun startTarget(targetId: String, rtmpUrl: String, streamKey: String) {
        val fullUrl = buildFullRtmpUrl(rtmpUrl, streamKey)
        if (fullUrl.isBlank()) {
            onEvent(targetId, "error", "RTMP URL या Stream Key खाली है")
            return
        }
        stopTarget(targetId)

        val checker = object : ConnectChecker {
            override fun onConnectionStarted(url: String) {
                onEvent(targetId, "connecting", "Connecting...")
            }
            override fun onConnectionSuccess() {
                onEvent(targetId, "live", "LIVE connected")
            }
            override fun onConnectionFailed(reason: String) {
                Log.e(tag, "$targetId failed: $reason")
                onEvent(targetId, "error", reason)
                clients.remove(targetId)
            }
            override fun onNewBitrate(bitrate: Long) {}
            override fun onDisconnect() {
                onEvent(targetId, "stopped", "Disconnected")
                clients.remove(targetId)
            }
            override fun onAuthError() {
                onEvent(targetId, "error", "RTMP Auth Error (Stream Key जांचें)")
                clients.remove(targetId)
            }
            override fun onAuthSuccess() {}
        }

        val client = RtmpClient(checker)
        client.setVideoCodec(VideoCodec.H264)
        client.setAudioCodec(AudioCodec.AAC)
        client.setVideoResolution(width, height)
        client.setFps(fps)
        client.setAudioInfo(audioSampleRate, audioStereo)

        val sps = cachedSps
        val pps = cachedPps
        if (sps != null && pps != null) {
            client.setVideoInfo(ByteBuffer.wrap(sps), ByteBuffer.wrap(pps), null)
        }

        clients[targetId] = client
        try {
            client.connect(fullUrl)
        } catch (e: Exception) {
            clients.remove(targetId)
            onEvent(targetId, "error", e.message ?: "Connect error")
        }
    }

    fun stopTarget(targetId: String) {
        val client = clients.remove(targetId) ?: return
        try {
            client.disconnect()
        } catch (_: Exception) {}
        onEvent(targetId, "stopped", "Stopped")
    }

    fun stopAll() {
        val keys = clients.keys().toList()
        for (k in keys) {
            stopTarget(k)
        }
    }

    fun hasActiveTargets(): Boolean = clients.isNotEmpty()

    fun pushVideoAnnexB(data: ByteArray, ptsUs: Long, isKeyFrame: Boolean) {
        if (data.isEmpty()) return
        // Extract SPS/PPS from Annex-B keyframes so RTMP servers always get AVC sequence header
        if (isKeyFrame || cachedSps == null || cachedPps == null) {
            val extracted = extractSpsPps(data)
            if (extracted.first != null && extracted.second != null) {
                cachedSps = extracted.first
                cachedPps = extracted.second
                for (client in clients.values) {
                    try {
                        client.setVideoInfo(
                            ByteBuffer.wrap(extracted.first!!),
                            ByteBuffer.wrap(extracted.second!!),
                            null
                        )
                    } catch (_: Exception) {}
                }
            }
        }

        val info = MediaCodec.BufferInfo().apply {
            offset = 0
            size = data.size
            presentationTimeUs = ptsUs
            flags = if (isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
        }

        for (client in clients.values) {
            if (!client.isStreaming) continue
            try {
                client.sendVideo(ByteBuffer.wrap(data), info)
            } catch (e: Exception) {
                Log.w(tag, "sendVideo error: ${e.message}")
            }
        }
    }

    fun pushAudioAac(data: ByteArray, ptsUs: Long, sampleRate: Int, isStereo: Boolean) {
        if (data.isEmpty()) return
        if (sampleRate > 0 && (sampleRate != audioSampleRate || isStereo != audioStereo)) {
            audioSampleRate = sampleRate
            audioStereo = isStereo
            for (client in clients.values) {
                try { client.setAudioInfo(sampleRate, isStereo) } catch (_: Exception) {}
            }
        }
        val info = MediaCodec.BufferInfo().apply {
            offset = 0
            size = data.size
            presentationTimeUs = ptsUs
            flags = 0
        }
        for (client in clients.values) {
            if (!client.isStreaming) continue
            try {
                client.sendAudio(ByteBuffer.wrap(data), info)
            } catch (e: Exception) {
                Log.w(tag, "sendAudio error: ${e.message}")
            }
        }
    }

    private fun buildFullRtmpUrl(rtmpUrl: String, streamKey: String): String {
        val base = rtmpUrl.trim()
        val key = streamKey.trim()
        if (base.isEmpty()) return ""
        if (key.isEmpty()) return base
        return if (base.endsWith("/")) "$base$key" else "$base/$key"
    }

    private fun extractSpsPps(data: ByteArray): Pair<ByteArray?, ByteArray?> {
        var sps: ByteArray? = null
        var pps: ByteArray? = null
        val starts = ArrayList<Int>()
        var i = 0
        while (i < data.size - 3) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                if (data[i + 2] == 1.toByte()) {
                    starts.add(i + 3)
                    i += 3
                    continue
                } else if (i < data.size - 4 && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
                    starts.add(i + 4)
                    i += 4
                    continue
                }
            }
            i++
        }
        for (idx in starts.indices) {
            val start = starts[idx]
            val end = if (idx + 1 < starts.size) {
                var e = starts[idx + 1] - 3
                if (e > start && data[e - 1] == 0.toByte()) e--
                e
            } else {
                data.size
            }
            if (start >= end || start >= data.size) continue
            val nalType = data[start].toInt() and 0x1F
            if (nalType == 7) sps = data.copyOfRange(start, end)
            else if (nalType == 8) pps = data.copyOfRange(start, end)
        }
        return Pair(sps, pps)
    }
}
