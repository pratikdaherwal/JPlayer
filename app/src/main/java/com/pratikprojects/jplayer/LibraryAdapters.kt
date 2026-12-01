package com.pratikprojects.jplayer

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.pratikprojects.jplayer.databinding.ItemFolderBinding
import com.pratikprojects.jplayer.databinding.ItemVideoGridBinding
import com.pratikprojects.jplayer.databinding.ItemWatchHistoryBinding

class RecentVideosAdapter(
    private val onVideoClick: (VideoItem) -> Unit
) : ListAdapter<VideoItem, RecentVideosAdapter.ViewHolder>(VideoDiffCallback) {

    inner class ViewHolder(private val binding: ItemVideoGridBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: VideoItem) {
            binding.tvTitle.text = item.title
            binding.tvDuration.text = item.formattedDuration()

            Glide.with(binding.ivThumbnail)
                .load(item.uri)
                .frame(1_000_000L)
                .centerCrop()
                .into(binding.ivThumbnail)

            binding.root.setOnClickListener { onVideoClick(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemVideoGridBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    companion object {
        private val VideoDiffCallback = object : DiffUtil.ItemCallback<VideoItem>() {
            override fun areItemsTheSame(oldItem: VideoItem, newItem: VideoItem) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: VideoItem, newItem: VideoItem) =
                oldItem == newItem
        }
    }
}

class WatchHistoryAdapter(
    private val onHistoryClick: (Uri, String) -> Unit
) : ListAdapter<WatchHistoryEntry, WatchHistoryAdapter.ViewHolder>(HistoryDiffCallback) {

    inner class ViewHolder(private val binding: ItemWatchHistoryBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: WatchHistoryEntry) {
            binding.tvHistoryTitle.text = entry.title
            binding.progressWatch.progress = entry.progressPercent()

            Glide.with(binding.ivHistoryThumb)
                .load(entry.uri)
                .frame(entry.positionMs * 1000L)
                .centerCrop()
                .into(binding.ivHistoryThumb)

            binding.root.setOnClickListener { onHistoryClick(entry.uri, entry.title) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemWatchHistoryBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    companion object {
        private val HistoryDiffCallback = object : DiffUtil.ItemCallback<WatchHistoryEntry>() {
            override fun areItemsTheSame(oldItem: WatchHistoryEntry, newItem: WatchHistoryEntry) =
                oldItem.uri == newItem.uri

            override fun areContentsTheSame(oldItem: WatchHistoryEntry, newItem: WatchHistoryEntry) =
                oldItem == newItem
        }
    }
}

//sealed interface BrowserEntry {
//    data class Folder(val folder: VideoFolder) : BrowserEntry
//    data class Video(val video: VideoItem) : BrowserEntry
//}

class FileBrowserAdapter(
    private val onFolderClick: (FileNode.DirectoryNode) -> Unit,
    private val onVideoClick: (FileNode.VideoFileNode) -> Unit
) : ListAdapter<FileNode, FileBrowserAdapter.ViewHolder>(FileNodeDiffCallback) {

    inner class ViewHolder(private val binding: ItemFolderBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(node: FileNode) {
            when (node) {
                is FileNode.DirectoryNode -> {
                    binding.tvFolderName.text = node.name
                    val parts = mutableListOf<String>()
                    if (node.subFolderCount > 0) {
                        parts.add(if (node.subFolderCount == 1) "1 folder" else "${node.subFolderCount} folders")
                    }
                    if (node.videoFileCount > 0) {
                        parts.add(if (node.videoFileCount == 1) "1 video" else "${node.videoFileCount} videos")
                    }
                    binding.tvFolderMeta.text = if (parts.isEmpty()) "Empty folder" else parts.joinToString(" • ")

                    Glide.with(binding.ivFolderIcon).clear(binding.ivFolderIcon)
                    binding.ivFolderIcon.setImageResource(R.drawable.ic_folder)
                    binding.root.setOnClickListener { onFolderClick(node) }
                }

                is FileNode.VideoFileNode -> {
                    binding.tvFolderName.text = node.name
                    binding.tvFolderMeta.text = node.formattedSize()

                    Glide.with(binding.ivFolderIcon)
                        .load(node.uri)
                        .frame(1_000_000L)
                        .centerCrop()
                        .into(binding.ivFolderIcon)

                    binding.root.setOnClickListener { onVideoClick(node) }
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemFolderBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    companion object {
        private val FileNodeDiffCallback = object : DiffUtil.ItemCallback<FileNode>() {
            override fun areItemsTheSame(oldItem: FileNode, newItem: FileNode) =
                oldItem.file.absolutePath == newItem.file.absolutePath

            override fun areContentsTheSame(oldItem: FileNode, newItem: FileNode) =
                oldItem == newItem
        }
    }
}

