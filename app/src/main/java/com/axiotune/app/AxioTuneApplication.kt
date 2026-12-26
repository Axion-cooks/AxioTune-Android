package com.axiotune.app

import android.app.Application
import com.axiotune.app.player.PlayerController

/**
 * Owns the process-wide [PlayerController] so background playback, auto-next transitions,
 * radio queue filling, pre-caching, and notification controls survive Activity destruction
 * (e.g. Samsung OneUI reclaiming MainActivity while playing in WhatsApp or with screen off).
 */
class AxioTuneApplication : Application() {
    val playerController: PlayerController by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PlayerController(applicationContext)
    }
}
