package com.wikiglobal.iconconverter.ui

import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import com.wikiglobal.iconconverter.iconpack.AppIconAssignmentStore
import com.wikiglobal.iconconverter.model.IconEffects
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.InstalledApp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real ViewModel race tests for asynchronous icon picking; only the decode step is held by the test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickerChoiceRaceTest {
    private lateinit var app: Application
    private lateinit var viewModel: IconConverterViewModel
    private val pack = IconPack(
        "Pack", "example.pack", emptyList(), emptyList(), IconEffects(), { null },
        entries = listOf(IconEntry("example.pack", "alpha", 11), IconEntry("example.pack", "beta", 12)),
    )
    private val appA = InstalledApp("com.example.a", "com.example.a.Main", "App A", ColorDrawable())
    private val appB = InstalledApp("com.example.b", "com.example.b.Main", "App B", ColorDrawable())

    @Before fun setUp() {
        app = RuntimeEnvironment.getApplication()
        viewModel = IconConverterViewModel(app)
        awaitDrainingMain("initial load") { !viewModel.uiState.value.loading }
    }

    private fun drainMain() = shadowOf(Looper.getMainLooper()).idle()

    private fun awaitDrainingMain(label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            drainMain()
            Thread.sleep(5)
        }
        drainMain()
        assertTrue("timed out waiting for $label", condition())
    }

    /** Polls without draining the paused main looper, so a queued main-thread continuation stays queued. */
    private fun awaitWithoutDrainingMain(label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(2)
        assertTrue("timed out waiting for $label", condition())
    }

    private fun savedAssignments() = AppIconAssignmentStore(app).all()
    private fun savedFor(pkg: String) = savedAssignments().any { it.appIdentifier == pkg }

    @Test fun choiceSavedBeforeCancelMustNotClosePickerOpenedForAnotherApp() {
        val decode = CompletableDeferred<Drawable?>()
        viewModel.decodePickerEntry = { _, _ -> decode.await() }
        viewModel.installPickerForTest(listOf(pack), appA)
        viewModel.chooseIcon(pack.entries[0])
        // The icon finishes decoding while the request is still the newest one.
        decode.complete(ColorDrawable())
        // Wait until the mapping is persisted. With the racy implementation the main-thread
        // continuation that closes the picker is still queued at this point.
        awaitWithoutDrainingMain("mapping saved") { savedFor(appA.packageName) }
        // The user cancels the still-visible picker and opens another app's picker in that window.
        if (viewModel.uiState.value.iconPickerApp != null) viewModel.closeIconPicker()
        viewModel.openIconPicker(appB)
        drainMain()
        assertEquals(
            "the picker opened for the other app must stay open",
            appB.packageName,
            viewModel.uiState.value.iconPickerApp?.packageName,
        )
        assertNull(viewModel.uiState.value.pickerError)
    }

    @Test fun laterTapWinsWhenEarlierDecodeFinishesLast() {
        val first = CompletableDeferred<Drawable?>()
        val second = CompletableDeferred<Drawable?>()
        viewModel.decodePickerEntry = { _, entry -> if (entry.resourceName == "alpha") first.await() else second.await() }
        viewModel.installPickerForTest(listOf(pack), appA)
        viewModel.chooseIcon(pack.entries[0])
        viewModel.chooseIcon(pack.entries[1])
        second.complete(ColorDrawable())
        awaitDrainingMain("newer choice saved") { savedFor(appA.packageName) }
        first.complete(ColorDrawable())
        drainMain()
        val saved = savedAssignments().single { it.appIdentifier == appA.packageName }
        assertEquals("beta", saved.resourceName)
        assertEquals(12, saved.resourceIdentifier)
    }

    @Test fun decodeFinishingAfterReopenIsDiscarded() {
        val decode = CompletableDeferred<Drawable?>()
        viewModel.decodePickerEntry = { _, _ -> decode.await() }
        viewModel.installPickerForTest(listOf(pack), appA)
        viewModel.chooseIcon(pack.entries[0])
        viewModel.closeIconPicker()
        viewModel.openIconPicker(appB)
        decode.complete(ColorDrawable())
        drainMain()
        assertEquals(appB.packageName, viewModel.uiState.value.iconPickerApp?.packageName)
        assertFalse(savedFor(appA.packageName))
    }

    @Test fun failedDecodeKeepsPickerOpenWithInlineErrorAndSavesNothing() {
        viewModel.decodePickerEntry = { _, _ -> null }
        viewModel.installPickerForTest(listOf(pack), appA)
        viewModel.chooseIcon(pack.entries[0])
        drainMain()
        assertEquals(appA.packageName, viewModel.uiState.value.iconPickerApp?.packageName)
        assertNotNull(viewModel.uiState.value.pickerError)
        assertFalse(savedFor(appA.packageName))
    }
}
