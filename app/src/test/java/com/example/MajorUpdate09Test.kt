package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.navigation.ThakkuNavHost
import com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen
import com.thakku.assistant.ui.theme.ThakkuTheme
import com.thakku.assistant.viewmodel.ThakkuViewModel
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-420dpi")
class MajorUpdate09Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: ShadowNetwork.newInstance(1002)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        KillSwitchManager.setKillSwitch(context, false)

        val store = SecureCredentialStore.getInstance(context)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)
    }

    private fun glassInputNode(tag: String): SemanticsNodeInteraction {
        return composeRule.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag(tag)),
            useUnmergedTree = true
        )
    }

    private fun scrollListToTag(listTag: String, targetTag: String) {
        composeRule.onNodeWithTag(listTag).performScrollToNode(hasTestTag(targetTag))
        composeRule.waitForIdle()
    }

    @Test
    fun test01_BottomDockAndThreeHubBentoArchitecture() {
        val viewModel = ThakkuViewModel(app)
        composeRule.setContent {
            ThakkuTheme {
                ThakkuNavHost(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // 1. Verify clean 3-tab AMOLED dock (COMMAND / CHANNELS / VAULT)
        composeRule.onNodeWithTag("tab_command").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_channels").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_vault").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_maps").assertDoesNotExist()
        composeRule.onNodeWithTag("tab_workspace").assertDoesNotExist()

        // 2. Verify Hub 1 (Command) preserves Mechanical Cosmic Hourglass + Dot-Matrix Clock + 2x2 Bento Grid
        composeRule.onNodeWithTag("temporal_command_centre").assertIsDisplayed()
        composeRule.onNodeWithTag("chronos_engine_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("dot_matrix_clock_readout").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_pill_strip").assertIsDisplayed()

        scrollListToTag("temporal_command_centre", "bento_card_up_next")
        composeRule.onNodeWithTag("bento_card_up_next").assertIsDisplayed()
        composeRule.onNodeWithTag("bento_card_intelligence").assertIsDisplayed()

        scrollListToTag("temporal_command_centre", "bento_card_time_vault")
        composeRule.onNodeWithTag("bento_card_time_vault").assertIsDisplayed()
        composeRule.onNodeWithTag("bento_card_quick_controls").assertIsDisplayed()

        // 3. Verify Hub 2 (Channels) displays all 4 Bento Channel Cards and drills down into all 4 control rooms
        composeRule.onNodeWithTag("tab_channels").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channels_hub_list").assertIsDisplayed()

        scrollListToTag("channels_hub_list", "channel_card_whatsapp")
        composeRule.onNodeWithTag("channel_card_whatsapp").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("whatsapp_control_room").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_owner_mode_selector").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        scrollListToTag("channels_hub_list", "channel_card_telegram")
        composeRule.onNodeWithTag("channel_card_telegram").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("telegram_control_room").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_room_module_a").assertIsDisplayed()
        scrollListToTag("telegram_control_room", "tg_room_module_b")
        composeRule.onNodeWithTag("tg_room_module_b").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        scrollListToTag("channels_hub_list", "channel_card_gmail")
        composeRule.onNodeWithTag("channel_card_gmail").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gmail_intelligence_room").assertIsDisplayed()
        composeRule.onNodeWithTag("gmail_connect_sync_button").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        scrollListToTag("channels_hub_list", "channel_card_sms")
        composeRule.onNodeWithTag("channel_card_sms").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sms_radar_room").assertIsDisplayed()
        composeRule.onNodeWithTag("sms_read_only_shield_card").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("channels_hub_list").assertIsDisplayed()
    }

    @Test
    fun test02_VaultHubAccordionsAndDiagnostics() {
        val viewModel = ThakkuViewModel(app)
        composeRule.setContent {
            ThakkuTheme {
                ThakkuNavHost(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tab_vault").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_hub_list").assertIsDisplayed()

        // Verify all 3 collapsible Bento Accordion cards exist
        scrollListToTag("vault_hub_list", "vault_accordion_memory")
        composeRule.onNodeWithTag("vault_accordion_memory").assertIsDisplayed()

        scrollListToTag("vault_hub_list", "vault_accordion_history")
        composeRule.onNodeWithTag("vault_accordion_history").assertIsDisplayed()

        scrollListToTag("vault_hub_list", "vault_accordion_diagnostics")
        composeRule.onNodeWithTag("vault_accordion_diagnostics").assertIsDisplayed()
    }

    @Test
    fun test03_TelegramConnectionCentreSeparationAndCredentialFlows() {
        val viewModel = ThakkuViewModel(app)
        val personalManager = TelegramPersonalManager.getInstance(context)

        composeRule.setContent {
            ThakkuTheme {
                TelegramConnectionCentreScreen(
                    viewModel = viewModel,
                    onNavigateBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Landing shows separate Bot API & Personal Account cards (no nested horizontal tab strip)
        composeRule.onNodeWithTag("tg_card_bot").assertIsDisplayed()
        scrollListToTag("tg_landing_list", "tg_card_personal")
        composeRule.onNodeWithTag("tg_card_personal").assertIsDisplayed()
        scrollListToTag("tg_landing_list", "tg_nav_permissions")
        composeRule.onNodeWithTag("tg_nav_permissions").assertIsDisplayed()
        scrollListToTag("tg_landing_list", "tg_nav_policy")
        composeRule.onNodeWithTag("tg_nav_policy").assertIsDisplayed()
        scrollListToTag("tg_landing_list", "tg_nav_diagnostics")
        composeRule.onNodeWithTag("tg_nav_diagnostics").assertIsDisplayed()

        // Drill into Bot API detail
        scrollListToTag("tg_landing_list", "tg_open_bot_setup")
        composeRule.onNodeWithTag("tg_open_bot_setup").performClick()
        composeRule.waitForIdle()

        scrollListToTag("tg_bot_detail_list", "tg_bot_token_input")
        composeRule.onNodeWithTag("tg_bot_token_input").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_bot_token_visibility").assertIsDisplayed()
        scrollListToTag("tg_bot_detail_list", "tg_bot_save_button")
        composeRule.onNodeWithTag("tg_bot_save_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tdlib_api_id_input").assertDoesNotExist()
        composeRule.onNodeWithText("Gemini API Key", substring = true, ignoreCase = true).assertDoesNotExist()

        // Submit empty token shows validation notice
        composeRule.onNodeWithTag("tg_bot_save_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bot token cannot be blank", substring = true).assertIsDisplayed()

        // Back to Landing -> Drill into Personal TDLib detail
        composeRule.onNodeWithTag("tg_header_back").performClick()
        composeRule.waitForIdle()
        scrollListToTag("tg_landing_list", "tg_open_personal_setup")
        composeRule.onNodeWithTag("tg_open_personal_setup").performClick()
        composeRule.waitForIdle()

        scrollListToTag("tg_personal_detail_list", "tdlib_api_id_input")
        composeRule.onNodeWithTag("tdlib_api_id_input").assertIsDisplayed()
        scrollListToTag("tg_personal_detail_list", "tdlib_api_hash_input")
        composeRule.onNodeWithTag("tdlib_api_hash_input").assertIsDisplayed()
        composeRule.onNodeWithTag("tdlib_hash_visibility_toggle").assertIsDisplayed()
        scrollListToTag("tg_personal_detail_list", "tdlib_save_credentials_button")
        composeRule.onNodeWithTag("tdlib_save_credentials_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tdlib_test_config_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tg_bot_token_input").assertDoesNotExist()
        composeRule.onNodeWithText("Gemini API Key", substring = true, ignoreCase = true).assertDoesNotExist()

        // Invalid API ID shows validation error
        scrollListToTag("tg_personal_detail_list", "tdlib_api_id_input")
        glassInputNode("tdlib_api_id_input").performTextInput("invalid-id")
        scrollListToTag("tg_personal_detail_list", "tdlib_api_hash_input")
        glassInputNode("tdlib_api_hash_input").performTextInput("short")
        scrollListToTag("tg_personal_detail_list", "tdlib_save_credentials_button")
        composeRule.onNodeWithTag("tdlib_save_credentials_button").performClick()
        composeRule.waitForIdle()
        assertFalse(personalManager.hasSavedTdLibCredentials())

        // Valid numeric API ID & 32-char hex API Hash save securely to Keystore
        scrollListToTag("tg_personal_detail_list", "tdlib_api_id_input")
        glassInputNode("tdlib_api_id_input").performTextReplacement("24681357")
        scrollListToTag("tg_personal_detail_list", "tdlib_api_hash_input")
        glassInputNode("tdlib_api_hash_input").performTextReplacement("0123456789abcdef0123456789abcdef")
        composeRule.onNodeWithTag("tdlib_hash_visibility_toggle").performClick()
        scrollListToTag("tg_personal_detail_list", "tdlib_save_credentials_button")
        composeRule.onNodeWithTag("tdlib_save_credentials_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            personalManager.hasSavedTdLibCredentials()
        }

        assertTrue("TDLib credentials must persist in Keystore", personalManager.hasSavedTdLibCredentials())

        // Clear credentials removes saved vault secrets cleanly
        scrollListToTag("tg_personal_detail_list", "tdlib_clear_credentials_button")
        composeRule.onNodeWithTag("tdlib_clear_credentials_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !personalManager.hasSavedTdLibCredentials()
        }
        assertFalse("Clear Credentials must wipe Keystore vault", personalManager.hasSavedTdLibCredentials())
    }

    @Test
    fun test04_ScheduleListHeaderButtonsRenderCleanly() {
        val viewModel = ThakkuViewModel(app)
        composeRule.setContent {
            ThakkuTheme {
                ThakkuNavHost(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_pill_strip")
            .performScrollToNode(hasTestTag("pill_open_schedules"))
        composeRule.onNodeWithTag("pill_open_schedules").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_open_clock_app").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_new_schedule").assertIsDisplayed()
        composeRule.onNodeWithText("New").assertIsDisplayed()
    }

    @Test
    fun test05_DotMatrixTypographyThemeOverrideAndFontResource() {
        // 1. Verify dot-matrix font resource XML and bundled TTF exist in R.font
        assertNotEquals(0, R.font.dot_matrix)
        assertNotEquals(0, R.font.dotgothic16)

        var resolvedDisplayLarge: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedDisplayMedium: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedDisplaySmall: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedHeadlineLarge: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedHeadlineMedium: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedHeadlineSmall: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedTitleSmall: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedBodyMedium: androidx.compose.ui.text.font.FontFamily? = null
        var resolvedClockHero: androidx.compose.ui.text.font.FontFamily? = null

        composeRule.setContent {
            ThakkuTheme {
                val typo = androidx.compose.material3.MaterialTheme.typography
                resolvedDisplayLarge = typo.displayLarge.fontFamily
                resolvedDisplayMedium = typo.displayMedium.fontFamily
                resolvedDisplaySmall = typo.displaySmall.fontFamily
                resolvedHeadlineLarge = typo.headlineLarge.fontFamily
                resolvedHeadlineMedium = typo.headlineMedium.fontFamily
                resolvedHeadlineSmall = typo.headlineSmall.fontFamily
                resolvedTitleSmall = typo.titleSmall.fontFamily
                resolvedBodyMedium = typo.bodyMedium.fontFamily
                resolvedClockHero = com.thakku.assistant.ui.theme.ChronosTheme.typography.clockHero.fontFamily
            }
        }
        composeRule.waitForIdle()

        val dotMatrix = com.thakku.assistant.ui.theme.DotMatrixFontFamily
        val sans = com.thakku.assistant.ui.theme.GeometricSansFontFamily

        assertEquals(dotMatrix, resolvedDisplayLarge)
        assertEquals(dotMatrix, resolvedDisplayMedium)
        assertEquals(dotMatrix, resolvedDisplaySmall)
        assertEquals(dotMatrix, resolvedHeadlineLarge)
        assertEquals(dotMatrix, resolvedHeadlineMedium)
        assertEquals(dotMatrix, resolvedHeadlineSmall)
        assertEquals(dotMatrix, resolvedTitleSmall)
        assertEquals(dotMatrix, resolvedClockHero)
        assertEquals(sans, resolvedBodyMedium)
    }
}
