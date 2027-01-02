package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.automation.AutomationAction
import vad.dashing.tbox.automation.AutomationBuiltinActionType
import vad.dashing.tbox.automation.AutomationDefinition
import vad.dashing.tbox.automation.AutomationSignalId
import vad.dashing.tbox.automation.AutomationSignalSource
import vad.dashing.tbox.automation.AutomationSystemEvent
import vad.dashing.tbox.automation.AutomationTrigger
import vad.dashing.tbox.automation.AutomationValidator
import vad.dashing.tbox.externalapi.ExternalApiActionSafety
import vad.dashing.tbox.externalapi.ExternalApiActionSafetyRules
import vad.dashing.tbox.externalapi.ExternalApiConstants

class ContactsSyncAutomationTest {
    @Test
    fun parseHelperOutput_successAndFailure() {
        val ok = ContactsSyncAutomation.parseHelperOutput(
            "noise\nTBOX_CONTACTS_SYNC ok=1 hu=a9 count=529\n",
            ContactsSyncAutomation.HeadUnitKind.A9,
        )
        assertTrue(ok.success)
        assertTrue(ok.message.contains("529"))

        val fail = ContactsSyncAutomation.parseHelperOutput(
            "TBOX_CONTACTS_SYNC ok=0 reason=a9-timeout",
            ContactsSyncAutomation.HeadUnitKind.A9,
        )
        assertFalse(fail.success)
        assertTrue(fail.message.contains("a9-timeout"))
        assertFalse(fail.message.startsWith("TBOX_CONTACTS_SYNC"))
    }

    @Test
    fun shellCommand_usesAppProcessHelper() {
        val command = ContactsSyncAutomation.shellCommand("/data/app/monitor.apk")
        assertTrue(command.contains("app_process"))
        assertTrue(command.contains(ContactsSyncAutomation.MAIN_CLASS))
        assertFalse(command.contains("startDownload"))
    }

    @Test
    fun a9Sync_doesNotUseLocalAdb() {
        assertFalse(ContactsSyncAutomation.usesLocalAdb(ContactsSyncAutomation.HeadUnitKind.A9))
        assertTrue(ContactsSyncAutomation.usesLocalAdb(ContactsSyncAutomation.HeadUnitKind.A10))
        assertFalse(ContactsSyncAutomation.usesLocalAdb(ContactsSyncAutomation.HeadUnitKind.UNKNOWN))
    }

    @Test
    fun bluetoothActions_requirePairedAddress() {
        val missing = AutomationValidator.validate(
            definition(
                AutomationAction.Builtin(type = AutomationBuiltinActionType.BLUETOOTH_CONNECT),
            ),
        )
        assertTrue(missing.any { it.path.contains("stringValue") })

        val ok = AutomationValidator.validate(
            definition(
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.BLUETOOTH_CONNECT,
                    stringValue = "AA:BB:CC:DD:EE:01",
                ),
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.BLUETOOTH_DISCONNECT,
                    stringValue = "AA:BB:CC:DD:EE:01",
                ),
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.BLUETOOTH_SET_ENABLED,
                    boolValue = true,
                ),
                AutomationAction.Builtin(type = AutomationBuiltinActionType.CONTACTS_SYNC),
            ),
        )
        assertTrue(ok.isEmpty())
    }

    @Test
    fun bluetoothDeviceNone_isAccepted() {
        val definition = AutomationDefinition(
            id = "automation",
            name = "Test",
            enabled = true,
            triggers = listOf(
                AutomationTrigger.StateEquals(
                    id = "bt",
                    signal = AutomationSignalId.BLUETOOTH_DEVICE,
                    source = AutomationSignalSource.APP,
                    expectedState = BluetoothDeviceAddress.NONE,
                    negate = true,
                ),
            ),
            actions = listOf(vad.dashing.tbox.automation.AutomationAction.Delay(0L)),
        )
        assertTrue(AutomationValidator.validate(definition).isEmpty())
    }

    @Test
    fun contactsSync_isDangerousAndCatalogIs24() {
        assertEquals(24, ExternalApiConstants.CATALOG_VERSION)
        assertEquals(
            ExternalApiActionSafety.DANGEROUS,
            ExternalApiActionSafetyRules.builtinSafety(AutomationBuiltinActionType.CONTACTS_SYNC),
        )
        assertEquals(
            ExternalApiActionSafety.CONFIRM,
            ExternalApiActionSafetyRules.builtinSafety(AutomationBuiltinActionType.BLUETOOTH_CONNECT),
        )
        assertEquals(
            ExternalApiActionSafety.CONFIRM,
            ExternalApiActionSafetyRules.builtinSafety(AutomationBuiltinActionType.BLUETOOTH_DISCONNECT),
        )
        assertEquals(
            ExternalApiActionSafety.CONFIRM,
            ExternalApiActionSafetyRules.builtinSafety(AutomationBuiltinActionType.BLUETOOTH_SET_ENABLED),
        )
    }

    private fun definition(vararg actions: AutomationAction.Builtin) = AutomationDefinition(
        id = "automation",
        name = "Test",
        enabled = true,
        triggers = listOf(
            AutomationTrigger.SystemEvent(
                id = "service",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
        ),
        actions = actions.toList(),
    )
}
