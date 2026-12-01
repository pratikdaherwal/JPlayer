package com.pratikprojects.jplayer.fragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pratikprojects.jplayer.utils.MediaVideoRepository
import com.pratikprojects.jplayer.utils.PlaybackPositionStore
import com.pratikprojects.jplayer.PlayerActivity
import com.pratikprojects.jplayer.RecentVideosAdapter
import com.pratikprojects.jplayer.WatchHistoryAdapter
import com.pratikprojects.jplayer.databinding.FragmentHomeBinding
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: MediaVideoRepository
    private lateinit var positionStore: PlaybackPositionStore

    private val recentAdapter = RecentVideosAdapter { video ->
        launchPlayer(video.uri, video.title)
    }

    private val historyAdapter = WatchHistoryAdapter { uri, title ->
        launchPlayer(uri, title)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = MediaVideoRepository(requireContext())
        positionStore = PlaybackPositionStore(requireContext())

        binding.rvRecentlyAdded.apply {
            layoutManager = GridLayoutManager(requireContext(), 3, RecyclerView.HORIZONTAL, false)
            adapter = recentAdapter
        }

        binding.rvWatchHistory.apply {
            layoutManager = LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
            adapter = historyAdapter
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeRecentVideos().collect { videos ->
                    if (_binding == null) return@collect
                    recentAdapter.submitList(videos)
                    binding.rvRecentlyAdded.visibility = if (videos.isEmpty()) View.GONE else View.VISIBLE
                    binding.tvEmptyRecent.visibility = if (videos.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHistory()
    }

    fun refreshHistory() {
        if (_binding == null) return
        val history = positionStore.getWatchHistory()
        historyAdapter.submitList(history)
        binding.rvWatchHistory.visibility = if (history.isEmpty()) View.GONE else View.VISIBLE
        binding.tvEmptyHistory.visibility = if (history.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun launchPlayer(uri: Uri, title: String) {
        val intent = Intent(requireContext(), PlayerActivity::class.java).apply {
            data = uri
            putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, title)
        }
        startActivity(intent)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}