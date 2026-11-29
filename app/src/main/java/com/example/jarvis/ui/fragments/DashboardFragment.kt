package com.example.jarvis.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.jarvis.JarvisApplication
import com.example.jarvis.databinding.FragmentDashboardBinding
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.MainViewModelFactory
import com.example.jarvis.ui.adapters.TaskAdapter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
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

    private lateinit var agendaAdapter: TaskAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val dateFormat = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        binding.textCurrentDateTime.text = dateFormat.format(Date())

        agendaAdapter = TaskAdapter(
            onTaskChecked = { task, isChecked ->
                viewModel.toggleTaskCompleted(task, isChecked)
            },
            onTaskDelete = { task ->
                viewModel.deleteTask(task)
            }
        )
        binding.recyclerDashboardAgenda.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerDashboardAgenda.adapter = agendaAdapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.pendingTasksCount.collect { count ->
                        binding.textStatTasksCount.text = count.toString()
                    }
                }

                launch {
                    viewModel.activeRemindersCount.collect { count ->
                        binding.textStatRemindersCount.text = count.toString()
                    }
                }

                launch {
                    viewModel.totalNotesCount.collect { count ->
                        binding.textStatNotesCount.text = count.toString()
                    }
                }

                launch {
                    viewModel.tasksFlow.collect { tasks ->
                        // Show up to 5 pending tasks in the dashboard agenda
                        val pending = tasks.filter { !it.isCompleted }.take(5)
                        agendaAdapter.submitList(pending)
                    }
                }

                launch {
                    viewModel.installedApps.collect { apps ->
                        binding.textInstalledAppsCount.text = "${apps.size} Apps"
                    }
                }

                launch {
                    viewModel.isStorageManagerGranted.collect { granted ->
                        binding.textFileStorageStatus.text = if (granted) "All Access" else "SAF Active"
                    }
                }
            }
        }

        binding.btnOpenAppLauncher.setOnClickListener {
            com.example.jarvis.ui.dialogs.AppLauncherBottomSheet.newInstance()
                .show(childFragmentManager, com.example.jarvis.ui.dialogs.AppLauncherBottomSheet.TAG)
        }

        binding.btnOpenFileManager.setOnClickListener {
            com.example.jarvis.ui.dialogs.FileManagerBottomSheet.newInstance()
                .show(childFragmentManager, com.example.jarvis.ui.dialogs.FileManagerBottomSheet.TAG)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
