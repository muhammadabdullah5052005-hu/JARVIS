package com.example.jarvis.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.jarvis.apps.AppInfo
import com.example.jarvis.databinding.ItemAppBinding

class AppAdapter(
    private val onAppClicked: (AppInfo) -> Unit
) : ListAdapter<AppInfo, AppAdapter.AppViewHolder>(AppDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AppViewHolder(private val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(app: AppInfo) {
            binding.tvAppName.text = app.appName
            binding.tvAppPackage.text = app.packageName
            if (app.icon != null) {
                binding.imgAppIcon.setImageDrawable(app.icon)
            } else {
                binding.imgAppIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }

            binding.btnLaunchApp.setOnClickListener {
                onAppClicked(app)
            }
            binding.root.setOnClickListener {
                onAppClicked(app)
            }
        }
    }

    class AppDiffCallback : DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.packageName == newItem.packageName
        }

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.appName == newItem.appName && oldItem.versionName == newItem.versionName
        }
    }
}
