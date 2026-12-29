package com.pulsetv.youtube

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.pulsetv.youtube.ui.PulseYtRoot
import com.pulsetv.youtube.ui.theme.PulseYtTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as PulseYtApp).container
        setContent {
            PulseYtTheme {
                PulseYtRoot(container = appContainer)
            }
        }
    }
}
