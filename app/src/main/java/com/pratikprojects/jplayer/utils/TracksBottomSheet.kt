package com.pratikprojects.jplayer.utils

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.pratikprojects.jplayer.databinding.BottomSheetTracksBinding
import java.util.Locale
import androidx.core.graphics.toColorInt
import com.google.android.material.R
import com.google.android.material.bottomsheet.BottomSheetBehavior

@OptIn(UnstableApi::class)
class TracksBottomSheet(
    private val player: ExoPlayer,
    private val onRequestExternalSubtitle: () -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetTracksBinding? = null
    private val binding get() = _binding!!

    private val vlcAccentColor = "#A123B8".toColorInt()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetTracksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        populateAudioColumn()
        populateSubtitleColumn()

        binding.btnLoadExternalSub.setOnClickListener {
            dismiss()
            onRequestExternalSubtitle()
        }
    }

    private fun populateAudioColumn() {
        val rg = binding.rgAudioTracks
        rg.removeAllViews()

        val audioDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
        val disableBtn = createStyledRadioButton("Disable", audioDisabled) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            dismiss()
        }
        rg.addView(disableBtn)

        var trackCounter = 1
        for (group in player.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val lang = format.language?.uppercase(Locale.US)
                    val baseName = format.label ?: "Track $trackCounter"
                    val codecTag = format.sampleMimeType
                        ?.substringAfter('/')
                        ?.uppercase(Locale.US)
                        ?.replace("EAC3", "E-AC3")
                        ?: ""
                    val channels = if (format.channelCount > 0) "${format.channelCount}ch" else ""

                    val title = buildString {
                        if (!lang.isNullOrBlank() && lang != "UND") append("[$lang] ")
                        append(baseName)
                        val meta = listOf(codecTag, channels).filter { it.isNotBlank() }.joinToString(" ")
                        if (meta.isNotBlank()) append(" ($meta)")
                    }

                    val isSelected = !audioDisabled && group.isTrackSelected(i)
                    val radio = createStyledRadioButton(title, isSelected) {
                        player.trackSelectionParameters = player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                            .build()
                        dismiss()
                    }
                    rg.addView(radio)
                    trackCounter++
                }
            }
        }
    }

    private fun populateSubtitleColumn() {
        val rg = binding.rgSubtitleTracks
        rg.removeAllViews()

        val subDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val disableBtn = createStyledRadioButton("Disable", subDisabled) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            dismiss()
        }
        rg.addView(disableBtn)

        var subCounter = 1
        for (group in player.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val lang = format.language?.uppercase(Locale.US)
                    val baseName = format.label ?: "Track $subCounter"
                    val title = if (!lang.isNullOrBlank() && lang != "UND") {
                        "[$lang] $baseName"
                    } else {
                        baseName
                    }

                    val isSelected = !subDisabled && group.isTrackSelected(i)
                    val radio = createStyledRadioButton(title, isSelected) {
                        player.trackSelectionParameters = player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                            .build()
                        dismiss()
                    }
                    rg.addView(radio)
                    subCounter++
                }
            }
        }
    }

    private fun createStyledRadioButton(
        label: String,
        checked: Boolean,
        onSelected: () -> Unit
    ): RadioButton {
        return RadioButton(requireContext()).apply {
            id = View.generateViewId()
            text = label
            isChecked = checked
            setTextColor(if (checked) vlcAccentColor else Color.WHITE)
            textSize = 13.5f
            buttonTintList = ColorStateList.valueOf(vlcAccentColor)
            setPadding(12, 18, 12, 18)
            setOnClickListener { onSelected() }
        }
    }

    override fun onStart() {
        super.onStart()
        val bottomSheet = dialog?.findViewById<View>(
            R.id.design_bottom_sheet
        ) ?: return

        BottomSheetBehavior.from(bottomSheet).apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
            isDraggable = true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
