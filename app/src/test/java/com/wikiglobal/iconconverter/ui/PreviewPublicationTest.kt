package com.wikiglobal.iconconverter.ui

import com.wikiglobal.iconconverter.hyperos.ThemeOperations
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PreviewPublicationTest {
    @Test fun previewCompletionPreservesCurrentUiState() {
        val current = ConverterUiState(themeMode = ThemeMode.MATERIAL_YOU, loading = true,
            autoAdaptEnabled = true, themeOperationRunning = true, message = "new",
            iconSearchQuery = "latest", rootAvailable = true)
        val merged = current.withMatchPreview(null, emptyList(), emptyList(), current.iconPreviews, 3, 2)
        assertEquals(current.copy(iconPackMappedMatchCount = 3, iconPackResolvedMatchCount = 2), merged)
    }

    @Test fun concurrentThemeOperationsAreRejectedAndFailureReleasesLock() = runBlocking {
        val failure = runCatching {
            ThemeOperations.tryRun {
                assertFalse(ThemeOperations.tryRun { fail("nested install") })
                error("stop")
            }
        }
        assertEquals("stop", failure.exceptionOrNull()?.message)
        assertTrue(ThemeOperations.tryRun {})
    }
}
