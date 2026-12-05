package com.myop.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myop.app.data.MyopDatabase
import com.myop.app.data.TrackImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImportUiState(
    val busy: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val message: String? = null,
)

class ImportViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = MyopDatabase.get(app).trackDao()
    private val importer = TrackImporter(app, dao)

    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    fun import(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.busy) return
        viewModelScope.launch {
            _state.value = ImportUiState(busy = true, total = uris.size)
            val result = withContext(Dispatchers.IO) {
                importer.import(uris) { done -> _state.update { it.copy(done = done) } }
            }
            _state.value = ImportUiState(message = result.summary(getApplication<Application>().resources))
        }
    }
}
