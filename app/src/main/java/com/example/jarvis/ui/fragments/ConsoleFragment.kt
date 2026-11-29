package com.example.jarvis.ui.fragments

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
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
import com.example.jarvis.databinding.FragmentConsoleBinding
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.MainViewModelFactory
import com.example.jarvis.ui.adapters.ConversationAdapter
import com.example.jarvis.voice.VoiceState
import kotlinx.coroutines.launch

class ConsoleFragment : Fragment() {

    private var _binding: FragmentConsoleBinding? = null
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

    private lateinit var conversationAdapter: ConversationAdapter
    private lateinit var arcReactorVisualizer: com.example.jarvis.ui.ArcReactorVisualizerView

    private val requestAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startListening()
        } else {
            Toast.makeText(
                requireContext(),
                "Microphone permission is required for voice commands.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentConsoleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        arcReactorVisualizer = com.example.jarvis.ui.ArcReactorVisualizerView(requireContext()).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                (120 * resources.displayMetrics.density).toInt(),
                (120 * resources.displayMetrics.density).toInt(),
                android.view.Gravity.CENTER
            )
        }
        binding.visualizerContainer.addView(arcReactorVisualizer)

        setupRecyclerView()
        setupListeners()
        observeViewModel()
    }

    private fun setupRecyclerView() {
        conversationAdapter = ConversationAdapter()
        val layoutManager = LinearLayoutManager(requireContext()).apply {
            stackFromEnd = true
        }
        binding.recyclerConversation.layoutManager = layoutManager
        binding.recyclerConversation.adapter = conversationAdapter
    }

    private fun setupListeners() {
        // Text command input submission
        binding.btnSend.setOnClickListener {
            val text = binding.editCommandInput.text.toString().trim()
            if (text.isNotBlank()) {
                viewModel.sendCommand(text)
                binding.editCommandInput.text?.clear()
            }
        }

        binding.editCommandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                binding.btnSend.performClick()
                true
            } else {
                false
            }
        }

        // Voice microphone button
        binding.btnMic.setOnClickListener {
            when (viewModel.voiceState.value) {
                VoiceState.LISTENING -> viewModel.stopListening()
                else -> checkAudioPermissionAndListen()
            }
        }

        // Stop button
        binding.btnStopVoice.setOnClickListener {
            viewModel.stopSpeaking()
        }

        // Voice output toggle
        binding.btnToggleVoice.setOnClickListener {
            viewModel.toggleSpeechOutput()
        }

        // Quick prompt chips
        binding.chipAgenda.setOnClickListener {
            viewModel.sendCommand("What's on my agenda today?")
        }
        binding.chipAddTask.setOnClickListener {
            binding.editCommandInput.setText("Add task ")
            binding.editCommandInput.setSelection(binding.editCommandInput.text?.length ?: 0)
            binding.editCommandInput.requestFocus()
        }
        binding.chipTakeNote.setOnClickListener {
            binding.editCommandInput.setText("Take a note: ")
            binding.editCommandInput.setSelection(binding.editCommandInput.text?.length ?: 0)
            binding.editCommandInput.requestFocus()
        }
        binding.chipCalculate.setOnClickListener {
            viewModel.sendCommand("Calculate 45 * 18")
        }
        binding.chipYouTube.setOnClickListener {
            viewModel.sendCommand("Open YouTube")
        }
        binding.chipInstalledApps.setOnClickListener {
            viewModel.sendCommand("Show me all installed apps")
        }
        binding.chipFiles.setOnClickListener {
            viewModel.sendCommand("Open my Downloads folder")
        }
        binding.chipTime.setOnClickListener {
            viewModel.sendCommand("What time is it?")
        }
    }

    private fun checkAudioPermissionAndListen() {
        if (ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.startListening()
        } else {
            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.conversationFlow.collect { messages ->
                        conversationAdapter.submitList(messages) {
                            if (messages.isNotEmpty()) {
                                binding.recyclerConversation.smoothScrollToPosition(messages.size - 1)
                            }
                        }
                    }
                }

                launch {
                    viewModel.voiceState.collect { state ->
                        arcReactorVisualizer.setVoiceState(state)
                        updateStatusBadge(state)

                        when (state) {
                            VoiceState.LISTENING -> {
                                binding.btnStopVoice.visibility = View.VISIBLE
                                binding.textPartialTranscript.visibility = View.VISIBLE
                            }
                            VoiceState.SPEAKING -> {
                                binding.btnStopVoice.visibility = View.VISIBLE
                                binding.textPartialTranscript.visibility = View.GONE
                            }
                            else -> {
                                binding.btnStopVoice.visibility = View.GONE
                                binding.textPartialTranscript.visibility = View.GONE
                            }
                        }
                    }
                }

                launch {
                    viewModel.rmsVolume.collect { rms ->
                        arcReactorVisualizer.setRmsLevel(rms)
                    }
                }

                launch {
                    viewModel.partialTranscript.collect { transcript ->
                        if (transcript.isNotBlank()) {
                            binding.textPartialTranscript.text = transcript
                        }
                    }
                }

                launch {
                    viewModel.userSettings.collect { settings ->
                        val iconRes = if (settings.voiceResponseEnabled) {
                            R.drawable.ic_volume_up
                        } else {
                            R.drawable.ic_volume_off
                        }
                        binding.btnToggleVoice.setImageResource(iconRes)
                    }
                }

                launch {
                    viewModel.systemStatusMessage.collect { msg ->
                        if (!msg.isNullOrBlank()) {
                            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                            viewModel.dismissStatusMessage()
                        }
                    }
                }
            }
        }
    }

    private fun updateStatusBadge(state: VoiceState) {
        val (text, colorRes) = when (state) {
            VoiceState.IDLE -> Pair("● IDLE", R.color.cyan_bright)
            VoiceState.LISTENING -> Pair("● LISTENING", R.color.status_listening)
            VoiceState.PROCESSING -> Pair("● PROCESSING", R.color.status_processing)
            VoiceState.SPEAKING -> Pair("● SPEAKING", R.color.status_speaking)
            VoiceState.ERROR -> Pair("● ERROR", R.color.status_error)
        }
        binding.textStatusBadge.text = text
        binding.textStatusBadge.setTextColor(ContextCompat.getColor(requireContext(), colorRes))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
