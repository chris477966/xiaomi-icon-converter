package com.wikiglobal.iconconverter.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerRequestGateTest {
    @Test fun slowerEarlierRequestCannotOverwriteNewerChoice() {
        val gate = PickerRequestGate()
        val first = gate.begin()
        val second = gate.begin()
        val saved = mutableListOf<String>()
        // First request finishes decoding late: its token is stale, so it must not save.
        assertFalse(gate.isCurrent(first))
        assertFalse(gate.commitIfCurrent(first) { saved += "A" })
        assertTrue(gate.isCurrent(second))
        assertTrue(gate.commitIfCurrent(second) { saved += "B" })
        assertEquals(listOf("B"), saved)
    }

    @Test fun cancelSwitchOrReopenInvalidatesPendingRequests() {
        val gate = PickerRequestGate()
        val pending = gate.begin()
        gate.invalidate()
        assertFalse(gate.isCurrent(pending))
        assertFalse(gate.commitIfCurrent(pending) { error("stale request must not save") })
        val reopened = gate.begin()
        gate.invalidate()
        gate.invalidate()
        assertFalse(gate.isCurrent(reopened))
    }

    @Test fun failureIsOnlyReportedForTheCurrentRequest() {
        val gate = PickerRequestGate()
        val stale = gate.begin()
        val current = gate.begin()
        var errorShown = false
        if (gate.isCurrent(stale)) errorShown = true
        assertFalse(errorShown)
        if (gate.isCurrent(current)) errorShown = true
        assertTrue(errorShown)
    }

    @Test fun saveIsSkippedWhenPickerNoLongerValid() {
        val gate = PickerRequestGate()
        val token = gate.begin()
        var saved = false
        assertFalse(gate.commitIfCurrent(token, stillValid = { false }) { saved = true })
        assertFalse(saved)
    }
}
