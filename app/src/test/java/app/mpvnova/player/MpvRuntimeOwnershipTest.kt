package app.mpvnova.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvRuntimeOwnershipTest {
    @Test
    fun onlyOneOwnerCanAcquireRuntime() {
        try {
            assertTrue(MpvRuntimeOwnership.tryAcquire())
            assertFalse(MpvRuntimeOwnership.tryAcquire())
        } finally {
            MpvRuntimeOwnership.destroyAndRelease {}
        }
    }
}
