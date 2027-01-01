package com.wikiglobal.iconconverter.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerRequestGateTest {
    @Test fun slowerEarlierRequestIsStaleAfterANewerTap() {
        val gate = PickerRequestGate()
        val first = gate.begin()
        val second = gate.begin()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test fun cancelSwitchOrReopenInvalidatesPendingRequests() {
        val gate = PickerRequestGate()
        val pending = gate.begin()
        gate.invalidate()
        assertFalse(gate.isCurrent(pending))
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
}
