package com.example.jarvis.ui.adapters

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.jarvis.R
import com.example.jarvis.data.model.TaskEntity
import com.example.jarvis.data.model.TaskPriority

class TaskAdapter(
    private val onTaskChecked: (TaskEntity, Boolean) -> Unit,
    private val onTaskDelete: (TaskEntity) -> Unit
) : ListAdapter<TaskEntity, TaskAdapter.TaskViewHolder>(DiffCallback) {

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<TaskEntity>() {
            override fun areItemsTheSame(oldItem: TaskEntity, newItem: TaskEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TaskEntity, newItem: TaskEntity): Boolean =
                oldItem == newItem
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false)
        return TaskViewHolder(view)
    }

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class TaskViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val checkCompleted: CheckBox = itemView.findViewById(R.id.checkTaskCompleted)
        private val textTitle: TextView = itemView.findViewById(R.id.textTaskTitle)
        private val textDesc: TextView = itemView.findViewById(R.id.textTaskDesc)
        private val textPriority: TextView = itemView.findViewById(R.id.textTaskPriority)
        private val btnDelete: ImageButton = itemView.findViewById(R.id.btnDeleteTask)

        fun bind(task: TaskEntity) {
            checkCompleted.setOnCheckedChangeListener(null)
            checkCompleted.isChecked = task.isCompleted
            textTitle.text = task.title

            if (task.isCompleted) {
                textTitle.paintFlags = textTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                textTitle.alpha = 0.5f
            } else {
                textTitle.paintFlags = textTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                textTitle.alpha = 1.0f
            }

            if (task.description.isNotBlank()) {
                textDesc.visibility = View.VISIBLE
                textDesc.text = task.description
            } else {
                textDesc.visibility = View.GONE
            }

            textPriority.text = task.priority.name
            when (task.priority) {
                TaskPriority.HIGH -> textPriority.setTextColor(itemView.context.getColor(R.color.priority_high))
                TaskPriority.MEDIUM -> textPriority.setTextColor(itemView.context.getColor(R.color.priority_medium))
                TaskPriority.LOW -> textPriority.setTextColor(itemView.context.getColor(R.color.priority_low))
            }

            checkCompleted.setOnCheckedChangeListener { _, isChecked ->
                onTaskChecked(task, isChecked)
            }

            btnDelete.setOnClickListener {
                onTaskDelete(task)
            }
        }
    }
}
