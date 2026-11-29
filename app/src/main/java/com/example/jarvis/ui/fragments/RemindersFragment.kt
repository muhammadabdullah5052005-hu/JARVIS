package com.example.jarvis.ui.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.jarvis.JarvisApplication
import com.example.jarvis.R
import com.example.jarvis.databinding.FragmentRemindersBinding
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.MainViewModelFactory
import com.example.jarvis.ui.adapters.ReminderAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class RemindersFragment : Fragment() {

    private var _binding: FragmentRemindersBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels {
        val app = requireActivity().application as JarvisApplication
        MainViewModelFactory(
            app.taskRepository,
            app.noteRepository,
            app.reminderRepository,
            app.conversationRepository,
            app.preferencesRepository,
            app.assistantEngine,
            app.speechRecognizer,
            app.textToSpeech,
            app.reminderScheduler,
            app.localLanguageModel
        )
    }

    private lateinit var reminderAdapter: ReminderAdapter

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            Toast.makeText(
                requireContext(),
                "Notification permission is needed to alert you when reminders trigger.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRemindersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        checkNotificationPermission()
        setupRecyclerView()
        setupListeners()
        observeViewModel()
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setupRecyclerView() {
        reminderAdapter = ReminderAdapter(
            onReminderCancel = { reminder ->
                viewModel.cancelReminder(reminder)
                Toast.makeText(requireContext(), "Reminder cancelled", Toast.LENGTH_SHORT).show()
            }
        )
        binding.recyclerRemindersList.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerRemindersList.adapter = reminderAdapter
    }

    private fun setupListeners() {
        binding.fabAddReminder.setOnClickListener {
            showAddReminderDialog()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.remindersFlow.collect { reminders ->
                    reminderAdapter.submitList(reminders)
                    binding.textEmptyReminders.visibility = if (reminders.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun showAddReminderDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_reminder, null)
        val editTitle = dialogView.findViewById<EditText>(R.id.editDialogReminderTitle)
        val editDesc = dialogView.findViewById<EditText>(R.id.editDialogReminderDesc)
        val editMins = dialogView.findViewById<EditText>(R.id.editDialogReminderMinutes)

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton("Schedule") { _, _ ->
                val title = editTitle.text.toString().trim()
                val desc = editDesc.text.toString().trim()
                val mins = editMins.text.toString().toLongOrNull() ?: 10L

                if (title.isNotBlank()) {
                    viewModel.createReminder(title, desc, mins)
                    Toast.makeText(requireContext(), "Reminder scheduled for $mins min(s) from now", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), "Reminder title cannot be empty", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
