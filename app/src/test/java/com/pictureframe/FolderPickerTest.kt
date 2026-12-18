package com.pictureframe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pictureframe.data.dropbox.FolderEntry
import com.pictureframe.data.dropbox.FolderListing
import com.pictureframe.ui.picker.FolderPickerContent
import com.pictureframe.ui.picker.PickerState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs the folder picker UI on Robolectric, the way the tablet does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land")
class FolderPickerTest {
    @get:Rule val compose = createComposeRule()

    private val root = PickerState(
        path = "", display = "", loading = false,
        listing = FolderListing(
            listOf(FolderEntry("Family", "/family", "/Family"), FolderEntry("Trips", "/trips", "/Trips")),
            imageCount = 3, videoCount = 0,
        ),
    )

    @Test fun tappingAFolderOpensIt() {
        var state by mutableStateOf(root)
        compose.setContent {
            FolderPickerContent(
                state = state, hasFolder = false, includeSub = false,
                onIncludeSubChange = {},
                // Same transition as FolderPickerViewModel.load(): loading, no listing yet.
                onOpen = { path, display -> state = PickerState(path, display, loading = true) },
                onUp = {}, onRetry = {}, onChoose = {}, onClose = {},
            )
        }
        compose.onNodeWithText("Family").performClick()
        compose.waitForIdle()

        // Listing arrives.
        state = PickerState(
            "/family", "/Family", loading = false,
            listing = FolderListing(listOf(FolderEntry("2024", "/family/2024", "/Family/2024")), 12, 1),
        )
        compose.onNodeWithText("2024").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Play this folder").assertExists()
    }
}
