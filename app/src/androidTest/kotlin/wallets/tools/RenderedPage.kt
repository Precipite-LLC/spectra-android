package com.precipite.spectra.wallets.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onLast
import androidx.test.platform.app.InstrumentationRegistry
import com.precipite.spectra.app.IsolatedAppState
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.components.SpectraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Draw [content] as the app draws a page, over this state, then run [check]
 * off the main thread, which Compose's test rule takes to wait on it.
 *
 * [compose] is a `junit4.v2` rule. The older one resumes a page's coroutine on
 * the thread that finished its call: core's own, which holds that call's lock
 * while it reports, so the call would wait for itself for good.
 */
internal suspend fun IsolatedAppState.render(
    compose: ComposeContentTestRule,
    content: @Composable () -> Unit,
    check: ComposeContentTestRule.() -> Unit,
) = withContext(Dispatchers.Default) {
    compose.setContent {
        CompositionLocalProvider(LocalAppState provides app, LocalNavigator provides app.navigator) {
            SpectraTheme(darkTheme = false, content = content)
        }
    }
    compose.waitForIdle()
    compose.check()
}

/** Wait for the button named [text] to be on, as one is once the page has what it asked core for. */
internal fun ComposeContentTestRule.waitUntilEnabled(text: String) =
    waitUntil(timeoutMillis = 10_000) {
        onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

/** Leave a picture of what is on screen among the run's outputs, which Gradle copies off the device. */
internal fun ComposeContentTestRule.record(name: String) {
    val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
    val image = onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
    File(directory).mkdirs()
    File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
