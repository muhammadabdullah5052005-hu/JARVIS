package com.example.jarvis.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.jarvis.databinding.ItemFileBinding
import com.example.jarvis.files.FileItem

class FileAdapter(
    private val onFileClicked: (FileItem) -> Unit,
    private val onFileOptionsClicked: (FileItem) -> Unit
) : ListAdapter<FileItem, FileAdapter.FileViewHolder>(FileDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val binding = ItemFileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return FileViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FileViewHolder(private val binding: ItemFileBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(file: FileItem) {
            binding.tvFileName.text = file.name
            binding.tvFileSize.text = file.formattedSize
            binding.tvFileDate.text = file.formattedDate

            binding.tvFileIcon.text = when {
                file.isDirectory -> "📁"
                file.extension == "pdf" -> "📕"
                file.extension in listOf("txt", "md", "json", "csv", "log") -> "📝"
                file.extension in listOf("jpg", "jpeg", "png", "webp") -> "🖼️"
                file.extension in listOf("mp4", "mkv", "avi") -> "🎬"
                file.extension in listOf("mp3", "wav", "m4a", "flac") -> "🎵"
                file.extension in listOf("apk", "zip", "rar") -> "📦"
                else -> "📄"
            }

            binding.root.setOnClickListener {
                onFileClicked(file)
            }

            binding.btnFileOptions.setOnClickListener {
                onFileOptionsClicked(file)
            }

            binding.root.setOnLongClickListener {
                onFileOptionsClicked(file)
                true
            }
        }
    }

    class FileDiffCallback : DiffUtil.ItemCallback<FileItem>() {
        override fun areItemsTheSame(oldItem: FileItem, newItem: FileItem): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: FileItem, newItem: FileItem): Boolean {
            return oldItem.name == newItem.name && oldItem.sizeBytes == newItem.sizeBytes
        }
    }
}
