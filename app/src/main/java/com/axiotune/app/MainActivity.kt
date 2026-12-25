package com.axiotune.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.axiotune.app.player.PlayerController
import com.axiotune.app.ui.AxioTuneApp
import com.axiotune.app.ui.theme.AxioTuneTheme

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    val controller = PlayerController(app.applicationContext)

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }
}

class MainActivity : ComponentActivity() {
    private val playerVm: PlayerViewModel by viewModels()

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            AxioTuneTheme {
                AxioTuneApp(controller = playerVm.controller)
            }
        }
    }
}
