package com.pratikprojects.jplayer.utils

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.R
import java.util.Locale
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlayerGestureController(
    private val activity: Activity,
    private val playerView: PlayerView,
    private val getPlayer: () -> ExoPlayer?,
    private val onShowHud: (title: String, value: String) -> Unit,
    private val onHideHud: () -> Unit,
    private val onGestureFinished: () -> Unit,
    private val onZoomChanged: (scale: Float, tx: Float, ty: Float) -> Unit = { _, _, _ -> }
) : View.OnTouchListener {

    private enum class GestureMode {
        NONE,
        BRIGHTNESS,
        VOLUME,
        SEEK,
        MULTI_TOUCH_ZOOM_PAN
    }

    private val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val edgeMarginPx = 24f * activity.resources.displayMetrics.density

    private var currentMode = GestureMode.NONE
    private var isMultiTouchSession = false

    private var initialX = 0f
    private var initialY = 0f
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private var currentScale = 1.0f
    private var translationX = 0f
    private var translationY = 0f

    private var startBrightness = 0.5f
    private var startVolume = 0
    private var startSeekPositionMs = 0L
    private var targetSeekPositionMs = 0L

    private val scaleGestureDetector = ScaleGestureDetector(
        activity,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                currentMode = GestureMode.MULTI_TOUCH_ZOOM_PAN
                isMultiTouchSession = true
                lastFocusX = detector.focusX
                lastFocusY = detector.focusY
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val targetView = getZoomTargetView() ?: return false

                currentScale = (currentScale * detector.scaleFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)

                if (currentScale > 1.0f) {
                    val focusDx = detector.focusX - lastFocusX
                    val focusDy = detector.focusY - lastFocusY
                    translationX += focusDx
                    translationY += focusDy
                }

                lastFocusX = detector.focusX
                lastFocusY = detector.focusY

                if (abs(currentScale - 1.0f) < 0.04f) {
                    currentScale = 1.0f
                    translationX = 0f
                    translationY = 0f
                }

                applyTransform(targetView)
                val percent = (currentScale * 100).toInt()
                onShowHud("ZOOM", "$percent%")
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        activity,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isMultiTouchSession) return false
                if (playerView.isControllerFullyVisible) {
                    playerView.hideController()
                } else {
                    playerView.showController()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isMultiTouchSession) return false
                val player = getPlayer() ?: return false
                val duration = player.duration
                if (duration == C.TIME_UNSET || duration <= 0L) return false

                val isRightSide = e.x >= playerView.width / 2f
                val deltaMs = if (isRightSide) DOUBLE_TAP_SEEK_MS else -DOUBLE_TAP_SEEK_MS
                val newPos = (player.currentPosition + deltaMs).coerceIn(0L, duration)
                player.seekTo(newPos)

                val label = if (isRightSide) "+10s" else "-10s"
                onShowHud("SEEK", "${formatDuration(newPos)} ($label)")
                playerView.postDelayed({ onHideHud() }, 650L)
                return true
            }
        }
    )

    fun resetZoom() {
        currentScale = 1.0f
        translationX = 0f
        translationY = 0f
        getZoomTargetView()?.let { applyTransform(it) }
    }

    private fun getZoomTargetView(): View? {
        return playerView.findViewById(R.id.exo_content_frame)
            ?: playerView.videoSurfaceView
    }

    private fun applyTransform(targetView: View) {
        val scaledWidth = targetView.width * currentScale
        val scaledHeight = targetView.height * currentScale

        val maxOffsetX = (scaledWidth - playerView.width).coerceAtLeast(0f) / 2f
        val maxOffsetY = (scaledHeight - playerView.height).coerceAtLeast(0f) / 2f

        translationX = translationX.coerceIn(-maxOffsetX, maxOffsetX)
        translationY = translationY.coerceIn(-maxOffsetY, maxOffsetY)

        targetView.scaleX = currentScale
        targetView.scaleY = currentScale
        targetView.translationX = translationX
        targetView.translationY = translationY
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        if (!isMultiTouchSession && event.pointerCount == 1) {
            gestureDetector.onTouchEvent(event)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialX = event.x
                initialY = event.y
                currentMode = GestureMode.NONE
                isMultiTouchSession = false

                if (initialX < edgeMarginPx || initialX > v.width - edgeMarginPx ||
                    initialY < edgeMarginPx || initialY > v.height - edgeMarginPx
                ) {
                    return false
                }

                startBrightness = resolveCurrentBrightness()
                startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                startSeekPositionMs = getPlayer()?.currentPosition ?: 0L
                targetSeekPositionMs = startSeekPositionMs
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isMultiTouchSession = true
                currentMode = GestureMode.MULTI_TOUCH_ZOOM_PAN
                lastFocusX = calculateFocalX(event)
                lastFocusY = calculateFocalY(event)
            }

            MotionEvent.ACTION_MOVE -> {
                if (isMultiTouchSession || scaleGestureDetector.isInProgress || event.pointerCount > 1) {
                    if (!scaleGestureDetector.isInProgress && event.pointerCount > 1 && currentScale > 1.0f) {
                        val focusX = calculateFocalX(event)
                        val focusY = calculateFocalY(event)
                        translationX += (focusX - lastFocusX)
                        translationY += (focusY - lastFocusY)
                        lastFocusX = focusX
                        lastFocusY = focusY
                        getZoomTargetView()?.let { applyTransform(it) }
                    }
                    return true
                }

                val dx = event.x - initialX
                val dy = event.y - initialY

                if (currentMode == GestureMode.NONE) {
                    if (abs(dx) > TOUCH_SLOP_PX || abs(dy) > TOUCH_SLOP_PX) {
                        currentMode = when {
                            abs(dx) > abs(dy) -> GestureMode.SEEK
                            initialX < v.width / 2f -> GestureMode.BRIGHTNESS
                            else -> GestureMode.VOLUME
                        }
                    }
                }

                when (currentMode) {
                    GestureMode.BRIGHTNESS -> handleBrightnessDrag(dy, v.height)
                    GestureMode.VOLUME -> handleVolumeDrag(dy, v.height)
                    GestureMode.SEEK -> handleSeekDrag(dx, v.width)
                    GestureMode.MULTI_TOUCH_ZOOM_PAN, GestureMode.NONE -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (currentMode == GestureMode.SEEK && !isMultiTouchSession) {
                    getPlayer()?.seekTo(targetSeekPositionMs)
                }
                if (currentMode == GestureMode.MULTI_TOUCH_ZOOM_PAN || isMultiTouchSession) {
                    onZoomChanged(currentScale, translationX, translationY)
                }
                if (currentMode != GestureMode.NONE || isMultiTouchSession) {
                    currentMode = GestureMode.NONE
                    isMultiTouchSession = false
                    onHideHud()
                    onGestureFinished()
                }
            }
        }

        return true
    }

    private fun calculateFocalX(event: MotionEvent): Float {
        var sumX = 0f
        for (i in 0 until event.pointerCount) {
            sumX += event.getX(i)
        }
        return sumX / event.pointerCount
    }

    private fun calculateFocalY(event: MotionEvent): Float {
        var sumY = 0f
        for (i in 0 until event.pointerCount) {
            sumY += event.getY(i)
        }
        return sumY / event.pointerCount
    }
    private fun handleBrightnessDrag(dy: Float, viewHeight: Int) {
        if (viewHeight <= 0) return
        val deltaFraction = (-dy / (viewHeight * 0.75f))
        val newBrightness = (startBrightness + deltaFraction).coerceIn(0f, 1f)
        val params = activity.window.attributes
        params.screenBrightness = if (newBrightness <= 0.01f) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            newBrightness
        }
        activity.window.attributes = params
        val displayText = if (newBrightness <= 0.01f) {
            "AUTO"
        } else {
            "${(newBrightness * 100).toInt()}%"
        }
        onShowHud("BRIGHTNESS", displayText)
    }
    private fun handleVolumeDrag(dy: Float, viewHeight: Int) {
        if (viewHeight <= 0) return
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (maxVolume <= 0) return
        val deltaSteps = ((-dy / (viewHeight * 0.75f)) * maxVolume).toInt()
        val targetVolume = (startVolume + deltaSteps).coerceIn(0, maxVolume)
        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != targetVolume) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0)
        }
        val percent = ((targetVolume.toFloat() / maxVolume.toFloat()) * 100).toInt()
        onShowHud("VOLUME", "$percent%")
    }
    private fun handleSeekDrag(dx: Float, viewWidth: Int) {
        val player = getPlayer() ?: return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L || viewWidth <= 0) return
        val maxSwipeSeekMs = minOf(duration, MAX_FULL_SWIPE_SEEK_MS)
        val deltaMs = ((dx / viewWidth.toFloat()) * maxSwipeSeekMs).toLong()
        targetSeekPositionMs = (startSeekPositionMs + deltaMs).coerceIn(0L, duration)
        val actualDeltaSec = (targetSeekPositionMs - startSeekPositionMs) / 1000L
        val sign = if (actualDeltaSec >= 0) "+" else "-"
        val deltaFormatted = String.format(
            Locale.US,
            "%s%02d:%02d",
            sign,
            abs(actualDeltaSec) / 60,
            abs(actualDeltaSec) % 60
        )
        onShowHud("SEEK", "${formatDuration(targetSeekPositionMs)} [$deltaFormatted]")
    }
    private fun resolveCurrentBrightness(): Float {
        val currentWindowBrightness = activity.window.attributes.screenBrightness
        if (currentWindowBrightness >= 0f) return currentWindowBrightness
        return runCatching {
            val sysVal = Settings.System.getInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            (sysVal / 255f).coerceIn(0.05f, 1f)
        }.getOrDefault(0.5f)
    }
    private fun formatDuration(timeMs: Long): String {
        val totalSeconds = (timeMs.coerceAtLeast(0L)) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun getCurrentTransform(): Triple<Float, Float, Float> {
        return Triple(currentScale, translationX, translationY)
    }

    fun restoreTransform(scale: Float, tx: Float, ty: Float) {
        currentScale = scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        translationX = tx
        translationY = ty
        val targetView = getZoomTargetView() ?: return
        if (targetView.width > 0 && targetView.height > 0) {
            applyTransform(targetView)
        } else {
            targetView.post { applyTransform(targetView) }
        }
    }

    companion object {
        private const val TOUCH_SLOP_PX = 28f
        private const val DOUBLE_TAP_SEEK_MS = 10_000L
        private const val MAX_FULL_SWIPE_SEEK_MS = 90_000L
        private const val MIN_ZOOM = 0.5f
        private const val MAX_ZOOM = 4.0f
    }
}