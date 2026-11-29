package com.example.jarvis.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.jarvis.R
import com.example.jarvis.data.model.ReminderEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderAdapter(
    private val onReminderCancel: (ReminderEntity) -> Unit
) : ListAdapter<ReminderEntity, ReminderAdapter.ReminderViewHolder>(DiffCallback) {

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<ReminderEntity>() {
            override fun areItemsTheSame(oldItem: ReminderEntity, newItem: ReminderEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: ReminderEntity, newItem: ReminderEntity): Boolean =
                oldItem == newItem
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReminderViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_reminder, parent, false)
        return ReminderViewHolder(view)
    }

    override fun onBindViewHolder(holder: ReminderViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ReminderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val textTitle: TextView = itemView.findViewById(R.id.textReminderTitle)
        private val textDesc: TextView = itemView.findViewById(R.id.textReminderDesc)
        private val textTime: TextView = itemView.findViewById(R.id.textReminderTime)
        private val btnCancel: ImageButton = itemView.findViewById(R.id.btnCancelReminder)
        private val dateTimeFormat = SimpleDateFormat("EEE, MMM d 'at' h:mm a", Locale.getDefault())

        fun bind(reminder: ReminderEntity) {
            textTitle.text = reminder.title
            textTime.text = dateTimeFormat.format(Date(reminder.triggerTimeMillis))

            if (reminder.description.isNotBlank()) {
                textDesc.visibility = View.VISIBLE
                textDesc.text = reminder.description
            } else {
                textDesc.visibility = View.GONE
            }

            btnCancel.setOnClickListener {
                onReminderCancel(reminder)
            }
        }
    }
}
