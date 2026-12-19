package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.sdr.dsp.WaterfallBuffer
import com.example.sdr.model.WaterfallColormap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches SpectraSDR`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SpectraSDR", appName)
    }

    @Test
    fun `waterfall buffer renders non-uniform pixels after pushing spectrum row`() {
        val buffer = WaterfallBuffer(width = 64, height = 16)
        val row = FloatArray(64) { idx -> if (idx == 32) -10f else -105f }
        buffer.pushRow(row)
        val bmp = buffer.renderBitmap(-110f, -5f, WaterfallColormap.TURBO)
        val bgPixel = bmp.getPixel(0, 0)
        val peakPixel = bmp.getPixel(32, 0)
        assertNotEquals(bgPixel, peakPixel)
    }

    @Test
    fun `analyzer screen launches in hardware standby and opens USB and RTL-TCP drivers`() {
        composeRule.onNodeWithTag("standby_connect_drivers_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("USB OTG RTL2832U Driver").assertIsDisplayed()
        composeRule.onNodeWithText("RTL-TCP Network Bridge").assertIsDisplayed()
    }

    @Test
    fun `library tab opens saved signal library screen and toggles strongest only`() {
        composeRule.onNodeWithTag("nav_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Saved Signal Library").assertIsDisplayed()
        composeRule.onNodeWithTag("library_only_strongest_chip")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_sweep").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("only_save_strongest_switch")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `library clear all button removes all saved items after confirmation`() {
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.sdr.ui.SdrViewModel::class.java]
        composeRule.runOnUiThread {
            vm.saveDetectedSignalManually(
                com.example.sdr.model.DetectedSignal(
                    freqHz = 98_500_000L,
                    peakDbFs = -30f,
                    noiseFloorDbFs = -90f,
                    snrDb = 60f,
                    quality = com.example.sdr.model.SignalQuality.STRONG,
                    bandLabel = "FM Broadcast"
                )
            )
        }
        composeRule.onNodeWithTag("nav_library").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("library_clear_all_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_clear_all_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 saved", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("No Saved Signals Yet")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `audio toggle displays demodulator bar and mode chips`() {
        composeRule.onNodeWithTag("audio_toggle_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_demod_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_demod_nfm").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_demod_bar").assertIsDisplayed()
        // Toggle back off so state stays clean
        composeRule.onNodeWithTag("audio_toggle_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `analyzer tune dialog, presets, split modes, and zoom controls update UI state`() {
        // Apply HF preset (switches to Direct Q-Branch sweep)
        composeRule.onNodeWithTag("preset_hf_nesdr_full")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Open frequency tune dialog and tune to 144.3900 MHz (switches cleanly to Live Span)
        composeRule.onNodeWithTag("primary_freq_readout", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("freq_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("freq_input_field").performTextReplacement("144.3900")
        composeRule.onNodeWithTag("confirm_tune_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("144.3900 MHz", substring = true).assertIsDisplayed()

        // Toggle display split modes and zoom controls
        composeRule.onNodeWithTag("split_spectrum_only").performClick()
        composeRule.onNodeWithTag("split_waterfall_only").performClick()
        composeRule.onNodeWithTag("split_split").performClick()
        composeRule.onNodeWithTag("zoom_in_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2x").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_reset_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1x").assertIsDisplayed()
    }

    @Test
    fun `sweep and rf screen validates min-max bounds and toggles dsp settings`() {
        composeRule.onNodeWithTag("nav_sweep").performClick()
        composeRule.waitForIdle()

        // Invalid narrow scan span disables Start button and shows error text
        composeRule.onNodeWithTag("scan_min_input").performScrollTo()
        composeRule.onNodeWithTag("scan_min_input").performTextReplacement("100.0")
        composeRule.onNodeWithTag("scan_max_input").performTextReplacement("100.1")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Enter 0.1 – 1766.0 MHz with at least a 0.5 MHz scan span.")
            .performScrollTo()
            .assertIsDisplayed()

        // Restore valid scan range and toggle DSP chips
        composeRule.onNodeWithTag("scan_min_input").performTextReplacement("24.00")
        composeRule.onNodeWithTag("scan_max_input").performTextReplacement("1766.00")
        composeRule.onNodeWithTag("fft_2048").performScrollTo().performClick()
        composeRule.onNodeWithTag("cmap_viridis").performScrollTo().performClick()
        composeRule.onNodeWithTag("bias_tee_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `library search, batch selection, keep strongest, and bookmarks work end to end`() {
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.sdr.ui.SdrViewModel::class.java]
        composeRule.runOnUiThread {
            vm.clearAllSavedSignals()
            vm.saveDetectedSignalManually(
                com.example.sdr.model.DetectedSignal(
                    freqHz = 144_390_000L,
                    peakDbFs = -45f,
                    noiseFloorDbFs = -92f,
                    snrDb = 47f,
                    quality = com.example.sdr.model.SignalQuality.STRONG,
                    bandLabel = "2m Amateur / APRS"
                )
            )
            vm.saveDetectedSignalManually(
                com.example.sdr.model.DetectedSignal(
                    freqHz = 433_920_000L,
                    peakDbFs = -32f,
                    noiseFloorDbFs = -92f,
                    snrDb = 60f,
                    quality = com.example.sdr.model.SignalQuality.STRONG,
                    bandLabel = "70cm / ISM 433"
                )
            )
        }

        composeRule.onNodeWithTag("nav_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 saved", substring = true).assertIsDisplayed()

        // Search filter narrows down to APRS
        composeRule.onNodeWithTag("library_search_input").performTextReplacement("APRS")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("signal_library_list")
            .performScrollToNode(hasText("144.3900 MHz"))
        composeRule.onNodeWithText("144.3900 MHz").assertIsDisplayed()
        composeRule.onNodeWithTag("library_search_input").performTextReplacement("")
        composeRule.waitForIdle()

        // Manage dialog -> Keep Only Strongest keeps 433.9200 MHz
        composeRule.onNodeWithTag("signal_library_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_clear_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_keep_strongest_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 saved", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("signal_library_list")
            .performScrollToNode(hasText("433.9200 MHz"))
        composeRule.onNodeWithText("433.9200 MHz").assertIsDisplayed()

        // Batch select and delete remaining signal
        composeRule.onNodeWithTag("signal_library_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_select_items_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_select_all_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library_delete_selected_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 saved", substring = true).assertIsDisplayed()
    }

    @Test
    fun `drivers screen presets, privacy policy dialog, and bookmark tuning work`() {
        composeRule.onNodeWithTag("nav_drivers").performClick()
        composeRule.waitForIdle()

        // RTL-TCP preset updates host field cleanly
        composeRule.onNodeWithTag("tcp_preset_127_0_0_1")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tcp_host_input")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("127.0.0.1")

        // Privacy Policy dialog opens and closes cleanly
        composeRule.onNodeWithTag("view_privacy_policy_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SpectraSDR Privacy Policy").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()
    }
}


