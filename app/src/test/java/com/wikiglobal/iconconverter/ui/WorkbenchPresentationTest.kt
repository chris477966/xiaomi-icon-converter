package com.wikiglobal.iconconverter.ui

import android.graphics.drawable.Drawable
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconEffects
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.InstalledApp
import com.wikiglobal.iconconverter.model.MatchConfidence
import com.wikiglobal.iconconverter.model.MatchStatus
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.mock

class WorkbenchPresentationTest {
    private val pack = IconPack(
        "Pack", "example.pack", emptyList(), emptyList(), IconEffects(), { null },
        entries = listOf(IconEntry("example.pack", "icon", 1)),
    )

    private fun match(
        label: String = "相机",
        id: String = "example.camera",
        status: MatchStatus = MatchStatus.PACKAGE,
    ) = IconMatch(InstalledApp(id, "Launcher", label, mock(Drawable::class.java)), status, MatchConfidence.HIGH, "icon")

    @Test fun iconPackApplyRequiresAnActivePackAndExistingMatchGate() {
        val state = ConverterUiState(loading = false)
        assertNull(workbenchAction(state))
        val withPack = state.copy(iconPack = pack)
        assertNotNull(workbenchAction(withPack)?.unavailableReason)
        assertNotNull(workbenchAction(withPack.copy(matches = listOf(match(status = MatchStatus.CONFLICT))))?.unavailableReason)
        val matched = withPack.copy(matches = listOf(match()))
        assertEquals(WorkbenchActionKind.CHECK_ROOT, workbenchAction(matched)?.kind)
        assertNull(workbenchAction(matched)?.unavailableReason)
        assertEquals(WorkbenchActionKind.APPLY, workbenchAction(matched.copy(rootAvailable = true))?.kind)
        assertNotNull(workbenchAction(matched.copy(iconPack = pack.copy(entries = emptyList())))?.unavailableReason)
    }

    @Test fun materialGenerationAndApplicationAreMutuallyExclusive() {
        val state = ConverterUiState(loading = false, themeMode = ThemeMode.MATERIAL_YOU, matches = listOf(match()))
        assertEquals(WorkbenchActionKind.GENERATE, workbenchAction(state)?.kind)
        assertNull(workbenchAction(state)?.unavailableReason)
        assertNotNull(workbenchAction(state.copy(matches = emptyList()))?.unavailableReason)
        val ready = state.copy(monet = MonetUiState(generated = mapOf("component" to byteArrayOf(1))))
        assertEquals(WorkbenchActionKind.CHECK_ROOT, workbenchAction(ready)?.kind)
        assertEquals(WorkbenchActionKind.APPLY, workbenchAction(ready.copy(rootAvailable = true))?.kind)
    }

    @Test fun busyUnconfirmedOrLoadingCannotRunThePrimaryAction() {
        val state = ConverterUiState(loading = false, iconPack = pack, matches = listOf(match()), rootAvailable = true)
        assertNotNull(workbenchAction(state.copy(themeOperationRunning = true))?.unavailableReason)
        assertNotNull(workbenchAction(state.copy(rebaseConfirmationRequired = true))?.unavailableReason)
        assertNotNull(workbenchAction(state.copy(loading = true))?.unavailableReason)
    }

    @Test fun statusesUseActualPreviewAvailability() {
        val automatic = match()
        val manual = automatic.copy(assignmentType = IconAssignmentType.MANUAL)
        assertEquals(PackPreviewStatus.AUTOMATIC, packPreviewStatus(automatic, true))
        assertEquals(PackPreviewStatus.MANUAL, packPreviewStatus(manual, true))
        assertEquals(PackPreviewStatus.MISSING_SOURCE, packPreviewStatus(manual, false))
        assertEquals(PackPreviewStatus.MISSING_SOURCE, packPreviewStatus(automatic, false))
        assertEquals(PackPreviewStatus.CONFLICT, packPreviewStatus(automatic.copy(status = MatchStatus.CONFLICT), false))
        assertEquals(PackPreviewStatus.ORIGINAL, packPreviewStatus(automatic.copy(drawableName = null), false))
    }

    @Test fun gridColumnsFollowWidthAndFontScale() {
        assertEquals(4, workbenchColumns(393, 1f))
        assertEquals(4, workbenchColumns(385, 1f))
        assertEquals(3, workbenchColumns(320, 1f))
        assertEquals(3, workbenchColumns(393, 2f))
        assertEquals(2, workbenchColumns(320, 2f))
    }

    @Test fun workbenchSearchOnlyFiltersTheAvailableRows() {
        val rows = listOf(match(), match(label = "Messages", id = "example.messages"))
        assertSame(rows, rows.filterWorkbenchApps("  "))
        assertEquals(listOf(rows[0]), rows.filterWorkbenchApps("相机"))
        assertEquals(listOf(rows[1]), rows.filterWorkbenchApps("EXAMPLE.MESS"))
        assertTrue(rows.filterWorkbenchApps("unexpected").isEmpty())
        assertEquals(2, rows.size)
    }
}
