package com.thakku.assistant

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.thakku.assistant.ui.navigation.ThakkuNavHost
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.ui.theme.ThakkuTheme
import com.thakku.assistant.viewmodel.ThakkuViewModel

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: ThakkuViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            com.thakku.assistant.agent.configureAppCheck(this, intent)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Non-fatal AppCheck config error: ${e.message}")
        }
        try {
            viewModel = androidx.lifecycle.ViewModelProvider(this)[ThakkuViewModel::class.java]
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Fatal ViewModel initialization error", e)
            throw e
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )
        viewModel.handleIncomingIntent(intent)
        setContent {
            ThakkuTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ThakkuColors.AmoledBlack
                ) {
                    ThakkuNavHost(
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        com.thakku.assistant.wake.WakeCapabilityInspector.inspect(this)
        viewModel.syncOnAppOpen()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
        viewModel.syncOnAppOpen()
    }
}
