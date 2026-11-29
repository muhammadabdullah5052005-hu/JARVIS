package com.example.jarvis.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.jarvis.R
import com.example.jarvis.data.model.ConversationMessageEntity
import com.example.jarvis.data.model.MessageSender
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ConversationAdapter : ListAdapter<ConversationMessageEntity, RecyclerView.ViewHolder>(DiffCallback) {

    companion object {
        private const val VIEW_TYPE_USER = 1
        private const val VIEW_TYPE_JARVIS = 2

        private val DiffCallback = object : DiffUtil.ItemCallback<ConversationMessageEntity>() {
            override fun areItemsTheSame(oldItem: ConversationMessageEntity, newItem: ConversationMessageEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: ConversationMessageEntity, newItem: ConversationMessageEntity): Boolean =
                oldItem == newItem
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position).sender) {
            MessageSender.USER -> VIEW_TYPE_USER
            MessageSender.JARVIS -> VIEW_TYPE_JARVIS
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_USER) {
            val view = inflater.inflate(R.layout.item_chat_user, parent, false)
            UserMessageViewHolder(view)
        } else {
            val view = inflater.inflate(R.layout.item_chat_jarvis, parent, false)
            JarvisMessageViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        if (holder is UserMessageViewHolder) {
            holder.bind(item)
        } else if (holder is JarvisMessageViewHolder) {
            holder.bind(item)
        }
    }

    class UserMessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val textMessage: TextView = itemView.findViewById(R.id.textUserMessage)
        private val textTime: TextView = itemView.findViewById(R.id.textUserTime)
        private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())

        fun bind(message: ConversationMessageEntity) {
            textMessage.text = message.text
            textTime.text = timeFormat.format(Date(message.timestampMillis))
        }
    }

    class JarvisMessageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val textMessage: TextView = itemView.findViewById(R.id.textJarvisMessage)
        private val textTime: TextView = itemView.findViewById(R.id.textJarvisTime)
        private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())

        fun bind(message: ConversationMessageEntity) {
            textMessage.text = message.text
            textTime.text = timeFormat.format(Date(message.timestampMillis))
        }
    }
}
