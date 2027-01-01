package com.note.journal.nativeapp

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NativeSubscribersViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = NativeDatabase.get(application).subscriberDao()

    val subscribers: StateFlow<List<SubscriberEntity>> =
        dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(subscriber: SubscriberEntity) {
        viewModelScope.launch { dao.upsert(subscriber.copy(updatedAt = System.currentTimeMillis())) }
    }

    fun delete(id: String) {
        viewModelScope.launch { dao.deleteById(id) }
    }
}

class NativeNotesViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = NativeDatabase.get(application).noteDao()

    val notes: StateFlow<List<NoteEntity>> =
        dao.observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(note: NoteEntity) {
        viewModelScope.launch { dao.upsert(note.copy(updatedAt = System.currentTimeMillis())) }
    }

    suspend fun findById(id: String): NoteEntity? = dao.getById(id)

    fun delete(id: String) {
        viewModelScope.launch { dao.deleteById(id) }
    }
}

class NativeNotebooksViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = NativeDatabase.get(application).notebookDao()

    val notebooks: StateFlow<List<NotebookEntity>> =
        dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(notebook: NotebookEntity) {
        viewModelScope.launch { dao.upsert(notebook.copy(updatedAt = System.currentTimeMillis())) }
    }

    fun delete(id: String) {
        viewModelScope.launch { dao.deleteById(id) }
    }
}
