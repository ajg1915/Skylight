package com.skylight.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.skylight.editor.ui.EditorScreen
import com.skylight.editor.ui.HomeScreen
import com.skylight.editor.ui.SkylightTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SkylightTheme {
                var editor by remember { mutableStateOf<EditorState?>(null) }
                val current = editor
                if (current == null) {
                    HomeScreen(onOpen = { editor = it })
                } else {
                    EditorScreen(state = current, onClose = { editor = null })
                }
            }
        }
    }
}
