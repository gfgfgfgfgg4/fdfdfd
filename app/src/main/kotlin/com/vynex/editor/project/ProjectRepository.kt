package com.vynex.editor.project

import android.content.Context
import com.vynex.core.model.CanvasFormat
import com.vynex.core.model.MediaClip
import com.vynex.core.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class ProjectSummary(
    val id: String,
    val name: String,
    val updatedAtMs: Long,
    val durationUs: Long,
    val canvas: CanvasFormat,
    /** First main-track media uri, used for the cover thumbnail. */
    val coverUri: String?,
    val coverIsImage: Boolean,
)

/**
 * Projects live in filesDir/projects/<id>/project.json; imported copies and recordings in .../<id>/media/.
 * Writes go to a temp file and are renamed, so a crash mid-save never leaves a truncated project.
 */
class ProjectRepository(private val context: Context) {
    private val root = File(context.filesDir, "projects").apply { mkdirs() }
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    private val _summaries = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val summaries: StateFlow<List<ProjectSummary>> = _summaries

    fun projectDir(id: String) = File(root, id)
    fun mediaDir(id: String) = File(projectDir(id), "media").apply { mkdirs() }

    suspend fun create(name: String, canvas: CanvasFormat = CanvasFormat.PORTRAIT_9_16): Project {
        val now = System.currentTimeMillis()
        val p = Project(id = UUID.randomUUID().toString(), name = name, createdAtMs = now, updatedAtMs = now, canvas = canvas)
        save(p)
        return p
    }

    suspend fun load(id: String): Project? = withContext(Dispatchers.IO) {
        val f = File(projectDir(id), FILE)
        if (!f.isFile) return@withContext null
        runCatching { json.decodeFromString(Project.serializer(), f.readText()) }.getOrNull()
    }

    suspend fun save(project: Project) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val dir = projectDir(project.id).apply { mkdirs() }
            val tmp = File(dir, "$FILE.tmp")
            tmp.writeText(json.encodeToString(Project.serializer(), project))
            if (!tmp.renameTo(File(dir, FILE))) {
                File(dir, FILE).delete()
                check(tmp.renameTo(File(dir, FILE))) { "Could not commit ${project.id}" }
            }
        }
        refresh()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock { projectDir(id).deleteRecursively() }
        refresh()
    }

    suspend fun rename(id: String, name: String) {
        val p = load(id) ?: return
        save(p.copy(name = name, updatedAtMs = System.currentTimeMillis()))
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val list = root.listFiles().orEmpty().mapNotNull { dir ->
            val f = File(dir, FILE)
            if (!f.isFile) return@mapNotNull null
            val p = runCatching { json.decodeFromString(Project.serializer(), f.readText()) }.getOrNull()
                ?: return@mapNotNull null
            val first = p.mainTrack.clips.firstOrNull() as MediaClip?
            ProjectSummary(
                p.id, p.name, p.updatedAtMs, p.durationUs, p.canvas,
                first?.source?.uri, first?.source?.type == com.vynex.core.model.MediaType.IMAGE,
            )
        }.sortedByDescending { it.updatedAtMs }
        _summaries.value = list
    }

    private companion object { const val FILE = "project.json" }
}
