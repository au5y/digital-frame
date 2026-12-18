package com.pictureframe

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.pictureframe.ui.frame.SeekBar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SeekBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun showsTimesAndWaitsForDuration() {
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { SeekBar(player, onScrub = {}) }
        // No media loaded yet: 0:00 / 0:00 and the slider can't be dragged.
        compose.onNodeWithContentDescription("Video position").assertIsNotEnabled()
        assertEquals(2, compose.onAllNodesWithText("0:00").fetchSemanticsNodes().size)
        player.release()
    }
}
