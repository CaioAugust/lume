package br.com.lume

import android.app.ApplicationExitInfo
import org.junit.Assert.*
import org.junit.Test

class StartupGuardTest {
    @Test fun earlyCrashUsesRecovery() {
        val start = "lume-start:10000"
        assertTrue(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_CRASH_NATIVE, 13500L, start))
        assertTrue(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_CRASH, 13000L, start))
        assertTrue(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_LOW_MEMORY, 12000L, start))
        assertFalse(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_USER_REQUESTED, 13000L, start))
        assertFalse(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_CRASH, 41500L, start))
        assertFalse(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_CRASH, 13000L, null))
        assertFalse(StartupGuard.needsRecovery(ApplicationExitInfo.REASON_CRASH, 13000L, "other:10000"))
    }
}
