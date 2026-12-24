package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsSyncLogicTest {
    @Test
    fun a10_requiresPhoneAndObservedChangeBeforeSaved() {
        assertFalse(ContactsSyncLogic.a10PhoneConnected(0))
        assertTrue(ContactsSyncLogic.a10PhoneConnected(2))
        assertFalse(ContactsSyncLogic.a10SawChange(4, 457, 4, 457))
        assertTrue(ContactsSyncLogic.a10SawChange(4, 457, 1, 0))
        assertFalse(ContactsSyncLogic.a10AcceptSaved(sawChange = false, state = 4))
        assertTrue(ContactsSyncLogic.a10AcceptSaved(sawChange = true, state = 4))
        assertFalse(ContactsSyncLogic.a10AcceptSaved(sawChange = true, state = 1))
    }

    @Test
    fun a9_requiresReloadBeforeAcceptingDownloaded() {
        assertFalse(ContactsSyncLogic.a9SawReload(529, 529, downloaded = true, syncState = 2))
        assertTrue(ContactsSyncLogic.a9SawReload(529, 529, downloaded = false, syncState = 2))
        assertTrue(ContactsSyncLogic.a9SawReload(529, 0, downloaded = true, syncState = 1))
        assertFalse(ContactsSyncLogic.a9Accept(sawReload = false, downloaded = true, syncState = 2))
        assertTrue(ContactsSyncLogic.a9Accept(sawReload = true, downloaded = true, syncState = 2))
    }
}
