package dev.jelly.toolbox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.jelly.toolbox.ui.JellyApp

class MainActivity : ComponentActivity() {
    private val model by viewModels<JellyViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { JellyApp(model) }
    }
}
