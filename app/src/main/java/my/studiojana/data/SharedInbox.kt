package my.studiojana.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Gambar yang dikongsi (Share) dari app lain seperti Flow, Gemini atau galeri. */
object SharedInbox {
    private val _uris = MutableStateFlow<List<Uri>>(emptyList())
    val uris: StateFlow<List<Uri>> = _uris.asStateFlow()

    fun put(list: List<Uri>) {
        if (list.isNotEmpty()) _uris.value = list
    }

    fun clear() {
        _uris.value = emptyList()
    }
}
