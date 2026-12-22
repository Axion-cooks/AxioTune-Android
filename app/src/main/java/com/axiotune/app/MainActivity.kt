package com.axiotune.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.axiotune.app.player.PlayerController
import com.axiotune.app.ui.AxioTuneApp
import com.axiotune.app.ui.theme.AxioTuneTheme

class MainActivity : ComponentActivity() {
    private lateinit var controller: PlayerController

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        controller = PlayerController(applicationContext)
        setContent {
            AxioTuneTheme {
                AxioTuneApp(controller = controller)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            controller.release()
        }
    }
}
