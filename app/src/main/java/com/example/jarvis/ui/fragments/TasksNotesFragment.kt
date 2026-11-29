package com.example.jarvis.ui.fragments

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.jarvis.JarvisApplication
import com.example.jarvis.R
import com.example.jarvis.data.model.NoteEntity
import com.example.jarvis.data.model.TaskPriority
import com.example.jarvis.databinding.FragmentTasksNotesBinding
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.MainViewModelFactory
import com.example.jarvis.ui.adapters.NoteAdapter
import com.example.jarvis.ui.adapters.TaskAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class TasksNotesFragment : Fragment() {

    private var _binding: FragmentTasksNotesBinding? = null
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

    private lateinit var taskAdapter: TaskAdapter
    private lateinit var noteAdapter: NoteAdapter
    private var isTasksTabActive = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTasksNotesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerViews()
        setupListeners()
        observeViewModel()
    }

    private fun setupRecyclerViews() {
        taskAdapter = TaskAdapter(
            onTaskChecked = { task, isChecked ->
                viewModel.toggleTaskCompleted(task, isChecked)
            },
            onTaskDelete = { task ->
                viewModel.deleteTask(task)
            }
        )
        binding.recyclerTasksList.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerTasksList.adapter = taskAdapter

        noteAdapter = NoteAdapter(
            onNoteClick = { note ->
                showViewNoteDialog(note)
            },
            onNoteDelete = { note ->
                viewModel.deleteNote(note)
            }
        )
        binding.recyclerNotesList.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerNotesList.adapter = noteAdapter
    }

    private fun setupListeners() {
        binding.toggleTasksNotes.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                if (checkedId == R.id.btnTabTasks) {
                    isTasksTabActive = true
                    binding.containerTasks.visibility = View.VISIBLE
                    binding.containerNotes.visibility = View.GONE
                } else {
                    isTasksTabActive = false
                    binding.containerTasks.visibility = View.GONE
                    binding.containerNotes.visibility = View.VISIBLE
                }
            }
        }

        binding.editSearchNotes.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                viewModel.searchNotes(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.fabAdd.setOnClickListener {
            if (isTasksTabActive) {
                showAddTaskDialog()
            } else {
                showAddNoteDialog()
            }
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.tasksFlow.collect { tasks ->
                        taskAdapter.submitList(tasks)
                        binding.textEmptyTasks.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    viewModel.notesFlow.collect { notes ->
                        noteAdapter.submitList(notes)
                        binding.textEmptyNotes.visibility = if (notes.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
            }
        }
    }

    private fun showAddTaskDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_task, null)
        val editTitle = dialogView.findViewById<EditText>(R.id.editDialogTaskTitle)
        val editDesc = dialogView.findViewById<EditText>(R.id.editDialogTaskDesc)
        val radioPriority = dialogView.findViewById<RadioGroup>(R.id.radioGroupPriority)

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton("Create") { _, _ ->
                val title = editTitle.text.toString().trim()
                val desc = editDesc.text.toString().trim()
                if (title.isNotBlank()) {
                    val priority = when (radioPriority.checkedRadioButtonId) {
                        R.id.radioHigh -> TaskPriority.HIGH
                        R.id.radioLow -> TaskPriority.LOW
                        else -> TaskPriority.MEDIUM
                    }
                    viewModel.createTask(title, desc, priority)
                } else {
                    Toast.makeText(requireContext(), "Task title cannot be empty", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddNoteDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_note, null)
        val editTitle = dialogView.findViewById<EditText>(R.id.editDialogNoteTitle)
        val editContent = dialogView.findViewById<EditText>(R.id.editDialogNoteContent)

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val title = editTitle.text.toString().trim()
                val content = editContent.text.toString().trim()
                if (content.isNotBlank()) {
                    viewModel.createNote(title, content)
                } else {
                    Toast.makeText(requireContext(), "Note content cannot be empty", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showViewNoteDialog(note: NoteEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(note.title)
            .setMessage(note.content)
            .setPositiveButton("Close", null)
            .setNegativeButton("Delete") { _, _ ->
                viewModel.deleteNote(note)
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
