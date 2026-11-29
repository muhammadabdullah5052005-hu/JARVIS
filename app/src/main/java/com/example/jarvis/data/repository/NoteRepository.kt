package com.example.jarvis.data.repository

import com.example.jarvis.data.dao.NoteDao
import com.example.jarvis.data.model.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

interface INoteRepository {
    fun getAllNotes(): Flow<List<NoteEntity>>
    fun searchNotesFlow(query: String): Flow<List<NoteEntity>>
    fun getTotalNotesCount(): Flow<Int>
    suspend fun getAllNotesSync(): List<NoteEntity>
    suspend fun getNoteById(noteId: Long): NoteEntity?
    suspend fun createNote(title: String, content: String, tags: String = ""): Long
    suspend fun updateNote(note: NoteEntity)
    suspend fun deleteNote(note: NoteEntity)
    suspend fun deleteNoteById(noteId: Long): Boolean
    suspend fun searchNotes(query: String): List<NoteEntity>
}

class NoteRepository(private val noteDao: NoteDao) : INoteRepository {

    override fun getAllNotes(): Flow<List<NoteEntity>> = noteDao.getAllNotesFlow()

    override fun searchNotesFlow(query: String): Flow<List<NoteEntity>> = noteDao.searchNotesFlow(query)

    override fun getTotalNotesCount(): Flow<Int> = noteDao.getTotalNotesCountFlow()

    override suspend fun getAllNotesSync(): List<NoteEntity> = getAllNotes().first()

    override suspend fun getNoteById(noteId: Long): NoteEntity? = withContext(Dispatchers.IO) {
        noteDao.getNoteById(noteId)
    }

    override suspend fun createNote(title: String, content: String, tags: String): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = NoteEntity(
            title = if (title.isBlank()) "Note - ${java.text.SimpleDateFormat("MMM dd, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(now))}" else title.trim(),
            content = content.trim(),
            tags = tags.trim(),
            createdAtMillis = now,
            updatedAtMillis = now
        )
        noteDao.insertNote(entity)
    }

    override suspend fun updateNote(note: NoteEntity): Unit = withContext(Dispatchers.IO) {
        noteDao.updateNote(note.copy(updatedAtMillis = System.currentTimeMillis()))
    }

    override suspend fun deleteNote(note: NoteEntity): Unit = withContext(Dispatchers.IO) {
        noteDao.deleteNote(note)
    }

    override suspend fun deleteNoteById(noteId: Long): Boolean = withContext(Dispatchers.IO) {
        noteDao.deleteNoteById(noteId) > 0
    }

    override suspend fun searchNotes(query: String): List<NoteEntity> = withContext(Dispatchers.IO) {
        noteDao.searchNotes(query)
    }
}
