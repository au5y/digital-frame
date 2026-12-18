package com.pictureframe

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Runs the real MainActivity, screens and view models on Robolectric (a JVM Android runtime),
 * with only Dropbox replaced by [FakeSource].
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFlowTest {
    private lateinit var source: FakeSource

    private fun signIn(videos: Boolean = false, failDownloads: Boolean = false) {
        val app = ApplicationProvider.getApplicationContext<PictureFrameApp>()
        source = FakeSource(videos, failDownloads)
        val c = AppContainer(app, source)
        testContainer = c
        // DataStore is a process-wide singleton, so settings outlive each Robolectric app.
        runBlocking { c.settings.reset() }
        c.dropboxAuth.markSignedInForTest()
    }

    @After fun tearDown() {
        testContainer = null
    }

    private fun ComposeUiTest.waitFor(text: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** A full-screen slide (content description is the bare file name, unlike "Preview …"). */
    private val slide = SemanticsMatcher("slide") { node ->
        node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty().any { it.startsWith("photo") }
    }

    private fun ComposeUiTest.waitForPhoto() =
        waitUntil(timeoutMillis = 10_000) { onAllNodes(slide).fetchSemanticsNodes().isNotEmpty() }

    @Test fun pickSubfolderAndPlay() {
        signIn()
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Family").performClick()
            waitFor("2024")
            onNodeWithText("Play this folder").performClick()
            waitForPhoto()

            // Tap: pause + controls; skip; open settings and come back.
            onAllNodes(slide)[0].performTouchInput { click(center) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasContentDescription("Skip")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Skip").performClick()
            waitForPhoto()
            onNodeWithContentDescription("Settings").performClick()
            waitFor("Hidden photos")
            onNodeWithContentDescription("Back to frame").performClick()
            waitForPhoto()
        }
        assertTrue(source.calls.toString(), source.calls.any { it.startsWith("listMedia /family recursive=false") })
    }

    @Test fun playRootFolder() {
        signIn()
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Play this folder").performClick()
            waitForPhoto()
        }
    }

    @Test fun homeButtonReturnsToSourcePage() {
        signIn()
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Play this folder").performClick()
            waitForPhoto()
            onAllNodes(slide)[0].performTouchInput { click(center) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasContentDescription("Home")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Home").performClick()
            waitFor("Picture Frame")
            onNodeWithText("OneDrive").assertExists()
            onNodeWithText("Playing now").assertExists()
            onNodeWithText("Dropbox").performClick()
            waitForPhoto()
        }
    }

    @Test fun signedOutShowsSourcePage() {
        val app = ApplicationProvider.getApplicationContext<PictureFrameApp>()
        testContainer = AppContainer(app, FakeSource())
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Picture Frame")
            onNodeWithText("Dropbox").assertExists()
            onNodeWithText("OneDrive").assertExists()
        }
    }

    @Test fun panAndZoomModesPlay() {
        signIn()
        runBlocking {
            testContainer!!.settings.update {
                it.copy(photoDisplay = com.pictureframe.data.settings.PhotoDisplay.PAN, blurBackground = false)
            }
        }
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Play this folder").performClick()
            waitForPhoto()
            // Switch to Zoom in Settings and keep playing.
            onAllNodes(slide)[0].performTouchInput { click(center) }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasContentDescription("Settings")).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Settings").performClick()
            waitFor("Photo display")
            onNodeWithText("Zoom").performScrollTo().performClick()
            waitFor("Fills the screen with a slow zoom in")
            onNodeWithContentDescription("Back to frame").performClick()
            waitForPhoto()
        }
        val s = runBlocking { testContainer!!.settings.current() }
        assertTrue(s.photoDisplay == com.pictureframe.data.settings.PhotoDisplay.ZOOM && !s.blurBackground)
    }

    @Test fun playFolderWithVideo() {
        signIn(videos = true)
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Family").performClick()
            waitFor("2024")
            // Folder previews: photo thumbnails plus a video badge.
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasContentDescription("Preview photo1.jpg")).fetchSemanticsNodes().isNotEmpty()
            }
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasContentDescription("Video")).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Play this folder").performClick()
            waitForPhoto()
            mainClock.advanceTimeBy(5 * 60_000L)
            waitForIdle()
        }
    }

    @Test fun failedDownloadsShowTheError() {
        signIn(failDownloads = true)
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithText("Play this folder").performClick()
            waitFor("Can't load photos")
            onNode(hasText("missing_scope", substring = true)).assertExists()
            // An API error isn't a network problem: no offline cloud.
            onNode(hasContentDescription("Offline")).assertDoesNotExist()
        }
    }

    @Test fun searchFolders() {
        signIn()
        runAndroidComposeUiTest<MainActivity> {
            waitFor("Family")
            onNodeWithContentDescription("Search folders").performClick()
            onNode(hasText("Search all folders")).performTextInput("20")
            waitFor("2024")
            onNodeWithText("2024").performClick()
            waitFor("No subfolders") // inside /Family/2024
        }
        assertTrue(source.calls.toString(), source.calls.contains("search 20 in ''"))
        assertTrue(source.calls.toString(), source.calls.contains("listFolder /family/2024"))
    }
}
