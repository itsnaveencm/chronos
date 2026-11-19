package com.thakku.assistant.ui.screens.telegram

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen
import com.thakku.assistant.ui.screens.settings.TelegramRoute
import com.thakku.assistant.viewmodel.ThakkuViewModel

/**
 * Unified Telegram Hub delegating directly to TelegramConnectionCentreScreen
 * so there is one coherent vertical architecture across Workspace and System.
 */
@Composable
fun TelegramHubScreen(
    viewModel: ThakkuViewModel,
    onNavigateBack: () -> Unit = {},
    initialRoute: TelegramRoute = TelegramRoute.LANDING,
    modifier: Modifier = Modifier
) {
    TelegramConnectionCentreScreen(
        viewModel = viewModel,
        onNavigateBack = onNavigateBack,
        initialRoute = initialRoute,
        modifier = modifier
    )
}
