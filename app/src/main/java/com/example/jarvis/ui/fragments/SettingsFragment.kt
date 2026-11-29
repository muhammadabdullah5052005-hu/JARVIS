package com.example.jarvis.ui.fragments

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.jarvis.JarvisApplication
import com.example.jarvis.databinding.FragmentSettingsBinding
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.MainViewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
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

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupUI()
        setupListeners()
        observeViewModel()
        updatePermissionsOverview()
    }

    private fun setupUI() {
        binding.textLocalAiModelInfo.text = viewModel.localLanguageModel.getHardwareRequirementsInfo()
    }

    private fun setupListeners() {
        binding.switchVoiceOutput.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setVoiceOutputEnabled(isChecked)
        }

        binding.switchPreferOfflineSpeech.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setPreferOfflineSpeech(isChecked)
        }

        binding.switchStoreHistory.setOnCheckedChangeListener { _, isChecked ->
            viewModel.setStoreConversationHistory(isChecked)
        }

        binding.seekBarSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val rate = 0.5f + (progress * 0.1f)
                    binding.textSpeechRateLabel.text = "Speech Rate: %.1fx".format(rate)
                    viewModel.updateSpeechRate(rate)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.seekBarSpeechPitch.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val pitch = 0.5f + (progress * 0.1f)
                    binding.textSpeechPitchLabel.text = "Voice Pitch: %.1fx".format(pitch)
                    viewModel.updateSpeechPitch(pitch)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnTestVoice.setOnClickListener {
            val settings = viewModel.userSettings.value
            viewModel.textToSpeech.speak(
                text = "JARVIS voice protocols operational and ready, Sir.",
                rate = settings.speechRate,
                pitch = settings.speechPitch
            )
        }

        binding.btnClearHistory.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear Conversation History")
                .setMessage("Are you sure you want to permanently delete all local conversation history? This cannot be undone.")
                .setPositiveButton("Clear") { _, _ ->
                    viewModel.clearConversationHistory()
                    Toast.makeText(requireContext(), "Conversation history cleared", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.btnOpenAppSettings.setOnClickListener {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", requireContext().packageName, null)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Could not open settings: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.userSettings.collect { settings ->
                    binding.switchVoiceOutput.isChecked = settings.voiceResponseEnabled
                    binding.switchPreferOfflineSpeech.isChecked = settings.preferOfflineSpeech
                    binding.switchStoreHistory.isChecked = settings.storeConversationHistory

                    val rateProgress = ((settings.speechRate - 0.5f) / 0.1f).toInt().coerceIn(0, 15)
                    binding.seekBarSpeechRate.progress = rateProgress
                    binding.textSpeechRateLabel.text = "Speech Rate: %.1fx".format(settings.speechRate)

                    val pitchProgress = ((settings.speechPitch - 0.5f) / 0.1f).toInt().coerceIn(0, 15)
                    binding.seekBarSpeechPitch.progress = pitchProgress
                    binding.textSpeechPitchLabel.text = "Voice Pitch: %.1fx".format(settings.speechPitch)
                }
            }
        }
    }

    private fun updatePermissionsOverview() {
        val audioStatus = if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            "✓ Granted"
        } else {
            "✗ Not Granted (Required for voice)"
        }

        val notifStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                "✓ Granted"
            } else {
                "✗ Not Granted (Required for reminders)"
            }
        } else {
            "✓ Allowed"
        }

        val alarmManager = requireContext().getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactAlarmStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                "✓ Allowed"
            } else {
                "⚠️ Inexact fallback active"
            }
        } else {
            "✓ Allowed"
        }

        val storageStatus = if (viewModel.fileManager?.isManageExternalStorageGranted() == true) {
            "✓ All Files Access Granted"
        } else {
            val count = viewModel.fileManager?.getAuthorizedFolders()?.size ?: 0
            "⚠️ Scoped / MediaStore ($count SAF folder(s) authorized)"
        }

        binding.textPermissionsOverview.text = """
            • Audio Recording (Microphone): $audioStatus
            • Notifications: $notifStatus
            • Exact Alarms: $exactAlarmStatus
            • Local Storage: $storageStatus
            • Package Visibility: ✓ Launchable App Query Enabled
        """.trimIndent()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionsOverview()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
