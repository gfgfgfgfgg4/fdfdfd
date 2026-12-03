package com.vynex.editor

import android.app.Application
import android.content.Context
import com.vynex.core.ai.AiRegistry
import com.vynex.core.timeline.TimelineEngine
import com.vynex.editor.media.MediaImporter
import com.vynex.editor.media.ThumbnailCache
import com.vynex.editor.project.PresetStore
import com.vynex.editor.project.ProjectRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: small, explicit, no reflection. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    /** Outlives screens; used for saves that must finish after a ViewModel is cleared. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val projects = ProjectRepository(appContext)
    val importer = MediaImporter(appContext, projects)
    val thumbnails = ThumbnailCache(appContext)
    val presets = PresetStore(appContext, appScope)
    val timeline = TimelineEngine()
    val ai = AiRegistry() // register CaptionGenerator, BeatDetector, ... implementations here
}

class VynexApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as VynexApp).container
