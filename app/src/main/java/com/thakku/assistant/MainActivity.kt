package com.thakku.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.thakku.assistant.ui.navigation.ThakkuNavHost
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
        enableEdgeToEdge()
        viewModel.handleIncomingIntent(intent)
        setContent {
            ThakkuTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ThakkuNavHost(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding)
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
