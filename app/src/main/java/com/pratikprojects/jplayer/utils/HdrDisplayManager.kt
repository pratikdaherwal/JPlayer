package com.pratikprojects.jplayer.utils

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import java.util.function.Consumer

@OptIn(UnstableApi::class)
class HdrDisplayManager(
    private val activity: Activity,
    private val surfaceView: SurfaceView,
    private val onTelemetryUpdated: (String) -> Unit
) {

    private var isHdrContentActive = false
    private var activeCodecLabel = "SDR"
    private var surfaceReady = false

    private val hdrSdrRatioListener = Consumer<Display> { display ->
        val currentRatio = display.hdrSdrRatio
        val maxRatio = if (display.isHdrSdrRatioAvailable) {
            currentRatio.coerceAtLeast(1.0f)
        } else {
            1.0f
        }
        updateTelemetry(maxRatio)
    }

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            surfaceReady = true
            applyHdrHeadroom()
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            applyHdrHeadroom()
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
        }
    }

    fun attach() {
        surfaceView.holder.addCallback(surfaceCallback)
        val display = activity.display ?: return
        if (display.isHdrSdrRatioAvailable) {
            display.registerHdrSdrRatioChangedListener(
                activity.mainExecutor,
                hdrSdrRatioListener
            )
        }
    }

    fun detach() {
        surfaceView.holder.removeCallback(surfaceCallback)
        val display = activity.display ?: return
        if (display.isHdrSdrRatioAvailable) {
            display.unregisterHdrSdrRatioChangedListener(hdrSdrRatioListener)
        }
    }

    fun onVideoFormatChanged(format: Format?) {
        if (format == null) {
            setHdrState(isHdr = false, label = "None")
            return
        }

        val colorTransfer = format.colorInfo?.colorTransfer ?: Format.NO_VALUE
        val isDolbyVision = format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION
        val isPqOrHlg = colorTransfer == C.COLOR_TRANSFER_ST2084 ||
                colorTransfer == C.COLOR_TRANSFER_HLG

        val detectedHdr = isDolbyVision || isPqOrHlg
        val label = when {
            isDolbyVision -> "Dolby Vision"
            colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10 / PQ"
            colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
            else -> "SDR (BT.709)"
        }

        setHdrState(isHdr = detectedHdr, label = label)
    }

    private fun setHdrState(isHdr: Boolean, label: String) {
        isHdrContentActive = isHdr
        activeCodecLabel = label

        activity.window.colorMode = if (isHdr) {
            ActivityInfo.COLOR_MODE_HDR
        } else {
            ActivityInfo.COLOR_MODE_DEFAULT
        }

        applyHdrHeadroom()
    }

    fun applyHdrHeadroom() {
        val display = activity.display
        val targetRatio = if (isHdrContentActive) {
            val reportedRatio = if (display?.isHdrSdrRatioAvailable == true) {
                display.hdrSdrRatio
            } else {
                1.0f
            }
            maxOf(reportedRatio, 6.0f)
        } else {
            0f
        }

        activity.window.desiredHdrHeadroom = targetRatio
        if (surfaceReady) {
            surfaceView.setDesiredHdrHeadroom(targetRatio)
        }

        val liveRatio = if (display?.isHdrSdrRatioAvailable == true) display.hdrSdrRatio else 1.0f
        updateTelemetry(liveRatio)
    }

    private fun updateTelemetry(liveHdrSdrRatio: Float) {
        val formattedRatio = String.format("%.2fx", liveHdrSdrRatio)
        onTelemetryUpdated("$activeCodecLabel | HDR/SDR: $formattedRatio")
    }
}