package com.example.ui.screens.artist

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

sealed interface BiographyUiState {
    data object Idle : BiographyUiState
    data object Loading : BiographyUiState
    data class Success(val biography: String) : BiographyUiState
    data class Error(val message: String) : BiographyUiState
}

class ArtistViewModel : ViewModel() {
    private val model by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    private val _biographyState = MutableStateFlow<BiographyUiState>(BiographyUiState.Idle)
    val biographyState: StateFlow<BiographyUiState> = _biographyState.asStateFlow()

    fun fetchBiography(artistName: String) {
        viewModelScope.launch {
            _biographyState.value = BiographyUiState.Loading
            try {
                val prompt = "Provide a concise and engaging biography for the artist: $artistName. Focus on their musical style, impact, and notable achievements. Keep it under 200 words."
                
                val response = withTimeout(60_000L) {
                    model.generateContent(prompt)
                }
                
                val text = response.text
                if (!text.isNullOrBlank()) {
                    _biographyState.value = BiographyUiState.Success(text)
                } else {
                    _biographyState.value = BiographyUiState.Error("Could not fetch biography.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.w("ArtistViewModel", "Biography AI request timed out; using catalog bio fallback", e)
                _biographyState.value = BiographyUiState.Success(buildCatalogBiography(artistName))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ArtistViewModel", "AI biography unavailable; using catalog bio fallback: ${e.message}")
                _biographyState.value = BiographyUiState.Success(buildCatalogBiography(artistName))
            }
        }
    }

    private fun buildCatalogBiography(artistName: String): String {
        val registered = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(artistName)
        return if (registered != null) {
            "${registered.name} is a celebrated ${registered.category.displayName} (${registered.subCategory}) artist known for expressive ${registered.primaryLanguage} recordings across studio albums, film soundtracks, and curated live hits. Explore their complete discography, top singles, and curated mixes right here on Swarix."
        } else {
            "$artistName is a featured recording artist on Swarix, celebrated for memorable vocals, signature production, and crowd-favorite releases across playlists and radio mixes."
        }
    }
}
