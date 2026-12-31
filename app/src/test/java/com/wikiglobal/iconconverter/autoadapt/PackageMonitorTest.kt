package com.wikiglobal.iconconverter.autoadapt

import org.junit.Assert.*
import org.junit.Test

class PackageMonitorTest {
    @Test fun missedInstallIsDetected() {
        assertEquals(AutoAdaptEventType.NEW_INSTALL, PackageStamp(10, 10).changeSince(null, null))
    }
    @Test fun reinstallAfterMissedRemovalIsNew() {
        assertEquals(AutoAdaptEventType.NEW_INSTALL, PackageStamp(20, 20).changeSince("10:10", null))
    }
    @Test fun updateDetectedAndDuplicateSourcesCoalesced() {
        val stamp = PackageStamp(10, 20)
        assertEquals(AutoAdaptEventType.REPLACED, stamp.changeSince("10:10", null))
        assertNull(stamp.changeSince(stamp.encode(), true))
        assertNull(stamp.changeSince(stamp.encode(), null))
    }
    @Test fun explicitReplacementWithoutBaselineStillReported() {
        assertEquals(AutoAdaptEventType.REPLACED, PackageStamp(10, 20).changeSince(null, true))
    }
}
