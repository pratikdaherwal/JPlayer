package com.pratikprojects.jplayer

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.SurfaceView
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.pratikprojects.jplayer.databinding.ActivityPlayerBinding
import com.pratikprojects.jplayer.utils.HdrDisplayManager
import com.pratikprojects.jplayer.utils.PlaybackPositionStore
import com.pratikprojects.jplayer.utils.PlayerGestureController
import com.pratikprojects.jplayer.utils.TracksBottomSheet
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import java.util.Locale

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var positionStore: PlaybackPositionStore
    private var player: ExoPlayer? = null
    private var hdrDisplayManager: HdrDisplayManager? = null
    private var gestureController: PlayerGestureController? = null
    private var currentVideoUri: Uri? = null
    private var externalSubtitleConfig: MediaItem.SubtitleConfiguration? = null

    private var isScreenLocked = false
    private var currentSpeed = 1.0f
    private var currentResizeModeIndex = 0
    private val resizeModes = listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT to "FIT",
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "FILL",
        AspectRatioFrameLayout.RESIZE_MODE_FILL to "STRETCH"
    )
    private var tvVideoTitle: TextView? = null
    private var tvHdrTelemetry: TextView? = null

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            externalSubtitleConfig = null
            loadVideo(it, customTitle = it.lastPathSegment?.substringAfterLast('/'))
        }
    }

    private val openSubtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { subUri: Uri? ->
        subUri?.let { attachExternalSubtitle(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        positionStore = PlaybackPositionStore(this)

        configureImmersiveSystemBars()
        setupUiControls()
        setupGestureControls()
        initializePlayer()

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        persistCurrentPlaybackPosition()
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        configureImmersiveSystemBars()
        gestureController?.resetZoom()
        hdrDisplayManager?.applyHdrHeadroom()
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        val uri = incomingIntent?.data ?: return
        externalSubtitleConfig = null
        val title = incomingIntent.getStringExtra(EXTRA_VIDEO_TITLE)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "Video"
        loadVideo(uri, customTitle = title)
    }

    private fun configureImmersiveSystemBars() {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun setupUiControls() {
        binding.rootContainer.clipChildren = false
        binding.rootContainer.clipToPadding = false
        binding.playerView.clipChildren = false
        binding.playerView.clipToPadding = false

        // Hide internal SubtitleView and configure screen-anchored SubtitleView
        binding.playerView.subtitleView?.visibility = View.GONE
        binding.fixedSubtitleView.apply {
            setUserDefaultStyle()
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setStyle(
                CaptionStyleCompat(
                    Color.WHITE,
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                    Color.BLACK,
                    null
                )
            )
        }

        // Bind views inside layout_vlc_controller.xml
        tvVideoTitle = binding.playerView.findViewById(R.id.tvVideoTitle)
        tvVideoTitle?.isSelected = true
        tvHdrTelemetry = binding.playerView.findViewById(R.id.tvHdrTelemetry)

        binding.playerView.findViewById<ImageButton>(R.id.btnNavBack)?.setOnClickListener {
            finish()
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnOpenFile)?.setOnClickListener {
            persistCurrentPlaybackPosition()
            openDocumentLauncher.launch(arrayOf("video/*", "application/x-matroska"))
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnLockScreen)?.setOnClickListener {
            setScreenLocked(true)
        }

        binding.btnUnlockScreen.setOnClickListener {
            setScreenLocked(false)
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnTracks)?.setOnClickListener {
            val exoPlayer = player ?: return@setOnClickListener
            TracksBottomSheet(
                player = exoPlayer,
                onRequestExternalSubtitle = {
                    openSubtitleLauncher.launch(arrayOf("*/*"))
                }
            ).show(supportFragmentManager, "vlc_tracks_sheet")
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnSpeed)?.setOnClickListener {
            showPlaybackSpeedDialog()
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnResizeMode)?.setOnClickListener {
            currentResizeModeIndex = (currentResizeModeIndex + 1) % resizeModes.size
            val (mode, label) = resizeModes[currentResizeModeIndex]
            binding.playerView.resizeMode = mode
            gestureController?.resetZoom()

            showTransientHud("ASPECT RATIO", label)
            hdrDisplayManager?.applyHdrHeadroom()
        }

        binding.playerView.findViewById<ImageButton>(R.id.btnRotate)?.setOnClickListener {
            val isCurrentlyLandscape =
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            requestedOrientation = if (isCurrentlyLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }

        val controllerLiftPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            96f,
            resources.displayMetrics
        )

        binding.playerView.setControllerVisibilityListener(
            androidx.media3.ui.PlayerView.ControllerVisibilityListener { visibility ->
                if (visibility == View.GONE) {
                    configureImmersiveSystemBars()
                    binding.fixedSubtitleView.animate().translationY(0f).setDuration(150L).start()
                } else {
                    binding.fixedSubtitleView.animate().translationY(-controllerLiftPx).setDuration(150L).start()
                }
            }
        )
    }

    private fun setScreenLocked(locked: Boolean) {
        isScreenLocked = locked
        if (locked) {
            binding.playerView.hideController()
            binding.playerView.useController = false
            binding.btnUnlockScreen.visibility = View.VISIBLE
            showTransientHud("SCREEN", "LOCKED")
        } else {
            binding.btnUnlockScreen.visibility = View.GONE
            binding.playerView.useController = true
            binding.playerView.showController()
            showTransientHud("SCREEN", "UNLOCKED")
        }
    }

    private fun showPlaybackSpeedDialog() {
        val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        val labels = speeds.map { "${it}x" }.toTypedArray()
        val checkedIndex = speeds.indexOfFirst { it == currentSpeed }.coerceAtLeast(2)

        MaterialAlertDialogBuilder(this)
            .setTitle("Playback Speed")
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                currentSpeed = speeds[which]
                player?.setPlaybackSpeed(currentSpeed)
                showTransientHud("SPEED", "${currentSpeed}x")
                dialog.dismiss()
            }
            .show()
    }
    private fun attachExternalSubtitle(subUri: Uri) {
        val videoUri = currentVideoUri ?: return
        val exoPlayer = player ?: return
        val fileName = subUri.lastPathSegment?.lowercase(Locale.US).orEmpty()
        val mimeType = when {
            fileName.endsWith(".ass") || fileName.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            fileName.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        externalSubtitleConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
            .setMimeType(mimeType)
            .setLanguage("en")
            .setLabel(subUri.lastPathSegment?.substringAfterLast('/') ?: "External Sub")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val resumePos = exoPlayer.currentPosition
        val mediaItem = MediaItem.Builder()
            .setUri(videoUri)
            .setSubtitleConfigurations(listOfNotNull(externalSubtitleConfig))
            .build()
        exoPlayer.setMediaItem(mediaItem, resumePos)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        showTransientHud("SUBTITLE", "LOADED")
    }
    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestureControls() {
        val controller = PlayerGestureController(
            activity = this,
            playerView = binding.playerView,
            getPlayer = { player },
            onShowHud = { title, value ->
                if (isScreenLocked) return@PlayerGestureController
                binding.tvGestureTitle.text = title
                binding.tvGestureValue.text = value
                if (binding.gestureHudContainer.visibility != View.VISIBLE) {
                    binding.gestureHudContainer.visibility = View.VISIBLE
                }
            },
            onHideHud = {
                binding.gestureHudContainer.visibility = View.GONE
            },
            onGestureFinished = {
                hdrDisplayManager?.applyHdrHeadroom()
            },
            onZoomChanged = { _, _, _ ->
                persistCurrentPlaybackPosition()
            }

        )
        gestureController = controller
        binding.playerView.setOnTouchListener { v, event ->
            if (isScreenLocked) {
                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                    binding.btnUnlockScreen.visibility = View.VISIBLE
                }
                true
            } else {
                controller.onTouch(v, event)
            }
        }
    }
    private fun showTransientHud(title: String, value: String) {
        binding.tvGestureTitle.text = title
        binding.tvGestureValue.text = value
        binding.gestureHudContainer.visibility = View.VISIBLE
        binding.gestureHudContainer.removeCallbacks(hideHudRunnable)
        binding.gestureHudContainer.postDelayed(hideHudRunnable, 650L)
    }
    private val hideHudRunnable = Runnable {
        binding.gestureHudContainer.visibility = View.GONE
    }
    private fun initializePlayer() {
        if (player != null) return
        val renderersFactory = NextRenderersFactory(this).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setEnableDecoderFallback(true)
        }
        val trackSelector = DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setTunnelingEnabled(false)
            )
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        player = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .build()
            .also { exoPlayer ->
                binding.playerView.player = exoPlayer
                val videoSurfaceView = binding.playerView.videoSurfaceView as? SurfaceView
                if (videoSurfaceView != null) {
                    hdrDisplayManager = HdrDisplayManager(
                        activity = this,
                        surfaceView = videoSurfaceView,
                        onTelemetryUpdated = { telemetry ->
                            runOnUiThread {
                                tvHdrTelemetry?.text = telemetry
                            }
                        }
                    ).also { it.attach() }
                }
                exoPlayer.addListener(playerListener)
            }
        currentVideoUri?.let { loadVideo(it) }
    }
    private fun loadVideo(uri: Uri, customTitle: String? = null) {
        val savedZoom = positionStore.getZoomState(uri)
        currentResizeModeIndex = savedZoom.resizeModeIndex.coerceIn(0, resizeModes.lastIndex)
        binding.playerView.resizeMode = resizeModes[currentResizeModeIndex].first
        gestureController?.restoreTransform(savedZoom.scale, savedZoom.translationX, savedZoom.translationY)

        persistCurrentPlaybackPosition()

        currentVideoUri = uri
        gestureController?.resetZoom()
        val exoPlayer = player ?: return
        val displayTitle = customTitle
            ?: intent?.getStringExtra(EXTRA_VIDEO_TITLE)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "JPlayer"
        tvVideoTitle?.text = displayTitle
        val savedPositionMs = positionStore.getSavedPosition(uri)
        val mediaItemBuilder = MediaItem.Builder().setUri(uri)
        externalSubtitleConfig?.let {
            mediaItemBuilder.setSubtitleConfigurations(listOf(it))
        }
        exoPlayer.setMediaItem(mediaItemBuilder.build(), savedPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        if (savedPositionMs > 0L) {
            val totalSec = savedPositionMs / 1000L
            val formatted = String.format(
                Locale.US,
                "%02d:%02d",
                totalSec / 60L,
                totalSec % 60L
            )
        }
    }
    private fun persistCurrentPlaybackPosition() {
        val uri = currentVideoUri ?: return
        val exoPlayer = player ?: return
        val title = tvVideoTitle?.text?.toString().orEmpty()

        positionStore.savePosition(
            uri = uri,
            positionMs = exoPlayer.currentPosition,
            durationMs = exoPlayer.duration,
            title = title
        )

        val (scale, tx, ty) = gestureController?.getCurrentTransform() ?: Triple(1.0f, 0f, 0f)
        positionStore.saveZoomState(
            uri = uri,
            state = VideoZoomState(
                scale = scale,
                translationX = tx,
                translationY = ty,
                resizeModeIndex = currentResizeModeIndex
            )
        )

    }
    private val playerListener = object : Player.Listener {
        override fun onCues(cueGroup: CueGroup) {
            binding.fixedSubtitleView.setCues(cueGroup.cues)
        }
        override fun onTracksChanged(tracks: Tracks) {
            val activeVideoFormat = tracks.groups
                .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                ?.let { group ->
                    (0 until group.length)
                        .firstOrNull { group.isTrackSelected(it) }
                        ?.let { group.getTrackFormat(it) }
                }
            hdrDisplayManager?.onVideoFormatChanged(activeVideoFormat)
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> hdrDisplayManager?.applyHdrHeadroom()
                Player.STATE_ENDED -> currentVideoUri?.let { positionStore.clearPosition(it) }
            }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) {
                persistCurrentPlaybackPosition()
            }
        }
        override fun onPlayerError(error: PlaybackException) {
            Snackbar.make(
                binding.root,
                "Playback error (${error.errorCodeName}): ${error.localizedMessage}",
                Snackbar.LENGTH_LONG
            ).show()
        }

        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            val uri = currentVideoUri ?: return
            val savedZoom = positionStore.getZoomState(uri)
            gestureController?.restoreTransform(
                savedZoom.scale,
                savedZoom.translationX,
                savedZoom.translationY
            )
        }

    }
    override fun onResume() {
        super.onResume()
        configureImmersiveSystemBars()
        hdrDisplayManager?.applyHdrHeadroom()
    }
    override fun onPause() {
        super.onPause()
        persistCurrentPlaybackPosition()
    }
    override fun onStop() {
        super.onStop()
        player?.pause()
    }
    override fun onDestroy() {
        super.onDestroy()
        binding.gestureHudContainer.removeCallbacks(hideHudRunnable)
        persistCurrentPlaybackPosition()
        hdrDisplayManager?.detach()
        hdrDisplayManager = null
        player?.removeListener(playerListener)
        player?.release()
        player = null
    }
    companion object {
        const val EXTRA_VIDEO_TITLE = "extra_video_title"
    }
}