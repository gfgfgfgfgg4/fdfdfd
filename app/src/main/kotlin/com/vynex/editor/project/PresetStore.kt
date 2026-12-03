package com.vynex.editor.project

import android.content.Context
import com.vynex.core.presets.Preset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PresetLibrary(
    val favorites: List<String> = emptyList(),
    val userPresets: List<Preset> = emptyList(),
)

/** Favorites and user-made presets, stored in filesDir/presets.json (atomic write). */
class PresetStore(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "presets.json")
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; classDiscriminator = "type" }

    private val _library = MutableStateFlow(PresetLibrary())
    val library: StateFlow<PresetLibrary> = _library

    init {
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching { json.decodeFromString(PresetLibrary.serializer(), file.readText()) }.getOrNull()
            if (loaded != null) _library.value = loaded
        }
    }

    fun toggleFavorite(id: String) = mutate { lib ->
        lib.copy(favorites = if (id in lib.favorites) lib.favorites - id else lib.favorites + id)
    }

    fun saveUserPreset(preset: Preset) = mutate { it.copy(userPresets = it.userPresets.filterNot { p -> p.id == preset.id } + preset) }

    fun deleteUserPreset(id: String) = mutate { lib ->
        lib.copy(userPresets = lib.userPresets.filterNot { it.id == id }, favorites = lib.favorites - id)
    }

    private fun mutate(f: (PresetLibrary) -> PresetLibrary) {
        _library.update(f)
        val snapshot = _library.value
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                val tmp = File(file.parentFile, "presets.json.tmp")
                tmp.writeText(json.encodeToString(PresetLibrary.serializer(), snapshot))
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            }
        }
    }
}
