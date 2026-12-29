package com.armadamining.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.armadamining.app.screens.ArmadaApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            // Always dark signs on a light bar: the app has one look, day and night.
            navigationBarStyle = SystemBarStyle.auto(getColor(R.color.bar), getColor(R.color.bar)) { false },
        )
        super.onCreate(savedInstanceState)
        val state = (application as ArmadaApplication).state
        setContent { ArmadaApp(state) }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { state.inFront() } }
    }
}
