package com.alishahabi.kokua

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.alishahabi.kokua.device.KokuaNotifier
import com.alishahabi.kokua.ui.KokuaRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Let our bottom bar extend behind the navigation bar without a system scrim.
        window.isNavigationBarContrastEnforced = false
        val container = (application as KokuaApp).container
        if (intent.getBooleanExtra(KokuaNotifier.EXTRA_OPEN_CHAT, false)) container.requestOpenChat()
        setContent {
            KokuaRoot(container)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(KokuaNotifier.EXTRA_OPEN_CHAT, false)) {
            (application as KokuaApp).container.requestOpenChat()
        }
    }

    override fun onResume() {
        super.onResume()
        (application as KokuaApp).container.onAppForeground()
    }
}
