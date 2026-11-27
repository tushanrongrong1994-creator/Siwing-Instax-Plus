package com.siwing.instax

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.siwing.instax.ui.CameraScreen
import com.siwing.instax.ui.theme.InstaxChassisBlack
import com.siwing.instax.ui.theme.SiwingInstaxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val transparentBar = Color.Transparent.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(transparentBar, transparentBar),
            navigationBarStyle = SystemBarStyle.light(transparentBar, transparentBar)
        )
        setContent {
            SiwingInstaxTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = InstaxChassisBlack
                ) {
                    CameraScreen()
                }
            }
        }
    }
}
