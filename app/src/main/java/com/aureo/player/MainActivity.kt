package com.aureo.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.aureo.player.ui.AureoApp
import com.aureo.player.ui.theme.AureoTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val connection = (application as AureoApplication).playbackConnection
        setContent {
            AureoTheme {
                AureoApp(connection)
            }
        }
    }
}
