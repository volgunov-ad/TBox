package vad.dashing.store.dexopt

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreAdbAvailabilityTest {
    @Test
    fun quietCheckRequiresAuthorizedKeyAndOpenPort() {
        assertTrue(StoreAdbAvailability.isQuietlyAvailable(authorized = true, portOpen = true))
        assertFalse(StoreAdbAvailability.isQuietlyAvailable(authorized = false, portOpen = true))
        assertFalse(StoreAdbAvailability.isQuietlyAvailable(authorized = true, portOpen = false))
        assertFalse(StoreAdbAvailability.isQuietlyAvailable(authorized = false, portOpen = false))
    }
}
