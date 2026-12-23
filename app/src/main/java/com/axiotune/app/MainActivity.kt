package com.axiotune.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.axiotune.app.player.PlayerController
import com.axiotune.app.ui.AxioNavState
import com.axiotune.app.ui.AxioTuneContentLayer
import com.axiotune.app.ui.AxioTuneOverlayLayer
import com.axiotune.app.ui.components.PlayerDock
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
        val nav = AxioNavState()
        val dock = PlayerDock()

        val root = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        // Sibling Layer 1: scrolling screens (Home / Explore / Library / Search / SeeAll)
        val contentHost = FrameLayout(this)
        val contentCompose = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AxioTuneTheme {
                    AxioTuneContentLayer(controller = controller, nav = nav, dock = dock)
                }
            }
        }
        contentHost.addView(contentCompose, match)

        // Sibling Layer 2: real BlurView frosted MiniPlayer & TabBar + FullPlayer + Sheets
        val overlayHost = FrameLayout(this)
        val overlayCompose = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AxioTuneTheme {
                    AxioTuneOverlayLayer(
                        controller = controller,
                        nav = nav,
                        dock = dock,
                        blurTarget = contentHost
                    )
                }
            }
        }
        overlayHost.addView(overlayCompose, match)

        root.addView(contentHost, match)
        root.addView(overlayHost, match)
        setContentView(root)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            controller.release()
        }
    }
}
