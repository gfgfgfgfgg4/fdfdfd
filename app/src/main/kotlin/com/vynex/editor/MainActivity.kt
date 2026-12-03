package com.vynex.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.vynex.editor.ui.editor.EditorScreen
import com.vynex.editor.ui.home.HomeScreen
import com.vynex.editor.ui.theme.VynexTheme

/** Two destinations; the open project id is the whole navigation state (survives process death). */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VynexTheme {
                var openProject by rememberSaveable { mutableStateOf<String?>(null) }
                AnimatedContent(openProject, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { id ->
                    if (id == null) HomeScreen(onOpen = { openProject = it })
                    else EditorScreen(projectId = id, onBack = { openProject = null })
                }
            }
        }
    }
}
