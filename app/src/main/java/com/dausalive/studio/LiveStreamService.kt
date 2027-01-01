package com.dausalive.studio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

class RtmpBridge(
    private val context: Context,
    private val webView: WebView
) {
    private val manager = MultiRtmpManager { targetId, state, message ->
        val safeMsg = JSONObject.quote(message)
        val safeId = JSONObject.quote(targetId)
        val safeState = JSONObject.quote(state)
        webView.post {
            webView.evaluateJavascript(
                "window.onAndroidRtmpStatus && window.onAndroidRtmpStatus($safeId, $safeState, $safeMsg);",
                null
            )
        }
    }

    @JavascriptInterface
    fun isAvailable(): Boolean = true

    @JavascriptInterface
    fun configure(width: Int, height: Int, fps: Int, sampleRate: Int, isStereo: Boolean) {
        manager.configureStream(width, height, fps, sampleRate, isStereo)
    }

    @JavascriptInterface
    fun startTarget(targetId: String, rtmpUrl: String, streamKey: String) {
        startForegroundService("Live: $targetId (Direct RTMPS)")
        manager.startTarget(targetId, rtmpUrl, streamKey)
    }

    @JavascriptInterface
    fun stopTarget(targetId: String) {
        manager.stopTarget(targetId)
        if (!manager.hasActiveTargets()) {
            stopForegroundService()
        }
    }

    @JavascriptInterface
    fun stopAll() {
        manager.stopAll()
        stopForegroundService()
    }

    @JavascriptInterface
    fun pushVideo(base64Data: String, ptsUs: Long, isKeyFrame: Boolean) {
        try {
            val bytes = Base64.decode(base64Data, Base64.NO_WRAP)
            manager.pushVideoAnnexB(bytes, ptsUs, isKeyFrame)
        } catch (_: Exception) {}
    }

    @JavascriptInterface
    fun pushAudio(base64Data: String, ptsUs: Long, sampleRate: Int, isStereo: Boolean) {
        try {
            val bytes = Base64.decode(base64Data, Base64.NO_WRAP)
            manager.pushAudioAac(bytes, ptsUs, sampleRate, isStereo)
        } catch (_: Exception) {}
    }

    private fun startForegroundService(status: String) {
        val intent = Intent(context, LiveStreamService::class.java).apply {
            action = LiveStreamService.ACTION_START
            putExtra("status", status)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {}
    }

    private fun stopForegroundService() {
        val intent = Intent(context, LiveStreamService::class.java).apply {
            action = LiveStreamService.ACTION_STOP
        }
        try {
            context.startService(intent)
        } catch (_: Exception) {}
    }
}
