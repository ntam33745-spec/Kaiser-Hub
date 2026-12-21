package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun open_settings_first() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("provider_card_gemini").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("back_to_chat_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun launch_chat_first_skills_lab_memory_and_slash_calc() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_skills").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("back_to_chat_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_lab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lab_tab_tools").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("back_to_chat_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_memory").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("back_to_chat_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_agent_chat").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_prompt_input").performTextInput("/calc sqrt(144)*5")
        composeRule.onNodeWithTag("send_message_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("power_attach_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun switch_model_from_top_bar() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_quick_chat").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("model_selector_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_model_gemini-helium").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun open_telegram_bridge_and_export_templates() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reasoning_chip_medium").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_install_repo_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("repo_url_input").assertExists()
        composeRule.onNodeWithTag("repo_install_confirm_button").assertExists()
        composeRule.onNodeWithTag("open_drawer_button").assertExists()
    }

    @Test
    fun delete_last_remaining_session() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()

        val deleteDesc = composeRule.activity.getString(R.string.cd_delete_item)
        val deleteNodes = composeRule.onAllNodesWithContentDescription(deleteDesc)
        assertTrue("Delete button should be visible even with 1 session", deleteNodes.fetchSemanticsNodes().isNotEmpty())
        deleteNodes[0].performClick()
        composeRule.waitForIdle()

        // After deleting the sole session, a fresh empty session should exist and still be deletable
        val afterNodes = composeRule.onAllNodesWithContentDescription(deleteDesc)
        assertTrue("A fresh session should still show a delete button", afterNodes.fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun open_quota_dashboard_from_drawer() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_quota").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quota_dashboard_screen").assertExists()
        composeRule.onNodeWithTag("back_to_chat_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun error_mapper_covers_all_categories() {
        val mapper = com.example.data.remote.GeminiErrorMapper
        val rpmErr = mapper.mapHttpError(
            httpCode = 429,
            responseBody = """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel","quotaValue":"10"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"25s"}]}}""",
            nowMs = 1_000_000L,
        )
        assertTrue(rpmErr.label == mapper.LABEL_RATE_LIMITED_MINUTE)
        assertTrue(rpmErr.parsedLimitValue == 10)
        assertTrue((rpmErr.cooldownUntilMs ?: 0L) >= 1_025_000L)

        val rpdErr = mapper.mapHttpError(
            httpCode = 429,
            responseBody = """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded for metric requests_per_day"}}""",
            nowMs = 1_000_000L,
        )
        assertTrue(rpdErr.label == mapper.LABEL_DAILY_QUOTA_EXHAUSTED)

        val billing403 = mapper.mapHttpError(403, """{"error":{"message":"Project billing quota suspended"}}""")
        assertTrue(billing403.label == mapper.LABEL_BILLING_OR_QUOTA_403)

        val transient503 = mapper.mapHttpError(503, "Service Unavailable")
        assertTrue(transient503.label == mapper.LABEL_TRANSIENT_SERVER)

        val invalid401 = mapper.mapHttpError(401, "API key not valid")
        assertTrue(invalid401.label == mapper.LABEL_INVALID_KEY_OR_API)

        val other418 = mapper.mapHttpError(418, "Teapot")
        assertTrue(other418.label == mapper.LABEL_UNKNOWN)
    }
}
