package com.pratikprojects.jplayer.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.pratikprojects.jplayer.FileBrowserAdapter
import com.pratikprojects.jplayer.utils.MediaVideoRepository
import com.pratikprojects.jplayer.PlayerActivity
import com.pratikprojects.jplayer.databinding.FragmentBrowseBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

class BrowseFragment : Fragment() {

    private var _binding: FragmentBrowseBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: MediaVideoRepository
    private lateinit var rootDirectory: File
    private var currentDirectory: File? = null
    private var directoryObserverJob: Job? = null

    private val browserAdapter = FileBrowserAdapter(
        onFolderClick = { dirNode -> navigateToDirectory(dirNode.file) },
        onVideoClick = { videoNode ->
            val intent = Intent(requireContext(), PlayerActivity::class.java).apply {
                data = videoNode.uri
                putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, videoNode.name)
            }
            startActivity(intent)
        }
    )

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            navigateUpOneLevel()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBrowseBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = MediaVideoRepository(requireContext())
        rootDirectory = repository.getInternalStorageRoot()

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backPressedCallback)

        binding.rvBrowse.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = browserAdapter
        }

        navigateToDirectory(rootDirectory)
    }

    override fun onResume() {
        super.onResume()
        navigateToDirectory(currentDirectory ?: rootDirectory)
    }

    fun navigateToDirectory(directory: File) {
        currentDirectory = directory
        val isRoot = directory.absolutePath == rootDirectory.absolutePath
//        backPressedCallback.isEnabled = !isRoot
        updateBackCallbackState()

        if (_binding != null) {
            val relativeDisplay = directory.absolutePath
                .removePrefix(rootDirectory.absolutePath)
                .ifEmpty { "" }
            binding.tvCurrentPath.text = "Internal Storage$relativeDisplay"
        }

        directoryObserverJob?.cancel()
        directoryObserverJob = viewLifecycleOwner.lifecycleScope.launch {
            repository.observeDirectory(directory).collect { nodes ->
                if (_binding == null) return@collect
                browserAdapter.submitList(nodes)
            }
        }
    }

    private fun navigateUpOneLevel() {
        val current = currentDirectory ?: return
        if (current.absolutePath == rootDirectory.absolutePath) return
        val parent = current.parentFile ?: rootDirectory
        navigateToDirectory(parent)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        directoryObserverJob?.cancel()
        _binding = null
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        updateBackCallbackState()
        if (!hidden) {
            navigateToDirectory(currentDirectory ?: rootDirectory)
        }
    }

    private fun updateBackCallbackState() {
        val current = currentDirectory
        val isAtRoot = current == null || current.absolutePath == rootDirectory.absolutePath
        backPressedCallback.isEnabled = !isHidden && isResumed && !isAtRoot
    }

}