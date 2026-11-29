package com.example.jarvis.ui.dialogs

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.jarvis.databinding.BottomSheetFileManagerBinding
import com.example.jarvis.databinding.DialogCreateTextFileBinding
import com.example.jarvis.files.FileItem
import com.example.jarvis.files.FileMediaType
import com.example.jarvis.ui.MainViewModel
import com.example.jarvis.ui.adapters.FileAdapter
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class FileManagerBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetFileManagerBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()
    private lateinit var fileAdapter: FileAdapter

    // Storage Access Framework Tree Picker Launcher
    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.authorizeFolder(treeUri)
            Toast.makeText(requireContext(), "Folder access authorized, Sir.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetFileManagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        fileAdapter = FileAdapter(
            onFileClicked = { file ->
                if (file.isDirectory) {
                    viewModel.loadFiles(file.path)
                } else {
                    viewModel.openFile(file.id)
                }
            },
            onFileOptionsClicked = { file ->
                showFileOptionsDialog(file)
            }
        )

        binding.rvFiles.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = fileAdapter
        }

        binding.btnAuthorizeSaf.setOnClickListener {
            openDocumentTreeLauncher.launch(null)
        }

        binding.btnManageStorageSettings.setOnClickListener {
            val intent = viewModel.fileManager?.getManageExternalStorageIntent()
            if (intent != null) {
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Unable to open storage settings: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnCreateFile.setOnClickListener {
            showCreateFileDialog()
        }

        // Chip selection for locations / categories
        binding.chipDownloads.setOnClickListener {
            viewModel.loadFiles(null) // defaults to Downloads
        }
        binding.chipDocuments.setOnClickListener {
            viewModel.loadFiles("documents")
        }
        binding.chipPhotos.setOnClickListener {
            viewModel.queryMediaFiles(FileMediaType.IMAGES)
        }
        binding.chipAudio.setOnClickListener {
            viewModel.queryMediaFiles(FileMediaType.AUDIO)
        }

        binding.etFileSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString() ?: ""
                if (query.isBlank()) {
                    viewModel.loadFiles(null)
                } else {
                    viewModel.searchFiles(query)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.fileList.collect { files ->
                        fileAdapter.submitList(files)
                        binding.tvFilesCount.text = "${files.size} Files"
                    }
                }

                launch {
                    viewModel.isStorageManagerGranted.collect { granted ->
                        binding.cardStoragePermission.visibility = if (granted) View.GONE else View.VISIBLE
                    }
                }
            }
        }

        viewModel.checkStoragePermission()
        viewModel.loadFiles(null)
    }

    private fun showFileOptionsDialog(file: FileItem) {
        val options = mutableListOf<String>()
        options.add("Open with supported app")
        if (file.extension in listOf("txt", "md", "json", "csv", "log") || !file.isDirectory) {
            options.add("Read aloud with JARVIS")
        }
        options.add("Delete file")

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(file.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Open with supported app" -> viewModel.openFile(file.id)
                    "Read aloud with JARVIS" -> viewModel.readTextFileAloud(file.id)
                    "Delete file" -> confirmDeleteFile(file)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteFile(file: FileItem) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Confirm Deletion")
            .setMessage("Are you sure you want to permanently delete \"${file.name}\"?")
            .setPositiveButton("Delete") { _, _ ->
                viewModel.deleteFile(file.id) { success ->
                    if (success) {
                        Toast.makeText(requireContext(), "File deleted, Sir.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCreateFileDialog() {
        val dialogBinding = DialogCreateTextFileBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogBinding.root)
            .setPositiveButton("Create") { _, _ ->
                val fileName = dialogBinding.etFileName.text?.toString()?.trim() ?: ""
                val content = dialogBinding.etFileContent.text?.toString() ?: ""
                if (fileName.isNotBlank()) {
                    viewModel.createTextFile(null, fileName, content) { success ->
                        if (success) {
                            Toast.makeText(requireContext(), "Text file created, Sir.", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    Toast.makeText(requireContext(), "Please provide a valid file name.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "FileManagerBottomSheet"
        fun newInstance() = FileManagerBottomSheet()
    }
}
