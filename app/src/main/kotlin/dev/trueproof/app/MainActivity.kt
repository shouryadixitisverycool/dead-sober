package dev.trueproof.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

private val LegacyNavScrim = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

class MainActivity : ComponentActivity() {
    private var darkSystemBars: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // The cold-start backdrop is obsidian, so start with light icons on a dark bar.
        applySystemBars(dark = true)
        super.onCreate(savedInstanceState)
        val container = (application as TrueProofApplication).container
        setContent {
            TrueProofApp(container = container, onSystemBarsDarkChanged = ::applySystemBars)
        }
    }

    private fun applySystemBars(dark: Boolean) {
        if (darkSystemBars == dark) return
        darkSystemBars = dark
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            // API 26 can't draw dark nav icons, so it falls back to this scrim behind light ones.
            SystemBarStyle.light(Color.TRANSPARENT, LegacyNavScrim)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
