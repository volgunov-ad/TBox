package vad.dashing.tbox.obd

import org.junit.Assert.assertEquals
import org.junit.Test

class ObdInterestAggregatorTest {
    @Test
    fun unionOfSources_andRemovingASource() {
        val withBoth = sourcesAfterUpdate(emptyMap(), "dash", setOf("rpm", "speed"))
            .let { sourcesAfterUpdate(it, "float", setOf("RPM", "coolant_temp")) }
        assertEquals(setOf("rpm", "speed", "coolant_temp"), unionPids(withBoth))
        val dashOnly = sourcesAfterUpdate(withBoth, "float", emptySet())
        assertEquals(setOf("rpm", "speed"), unionPids(dashOnly))
    }

    @Test
    fun jetourUdsIds_arePreservedNotMappedToRpm() {
        ElmMetricCatalog.resetForTests()
        val udsId = "uds:7E0:220108"
        val sources = sourcesAfterUpdate(
            emptyMap(),
            "dash",
            setOf(udsId, "coolant_temp"),
        )
        assertEquals(setOf(udsId, "coolant_temp"), unionPids(sources))
        ElmMetricCatalog.resetForTests()
    }

    @Test
    fun requestsAreNoOpWithoutManager() {
        ObdInterestAggregator.resetForTests()
        ObdInterestAggregator.requestStoredDtcs()
        ObdInterestAggregator.requestPendingDtcs()
        ObdInterestAggregator.requestPermanentDtcs()
        ObdInterestAggregator.requestClearDtcs()
        ObdInterestAggregator.requestPidDiscovery()
        ObdInterestAggregator.requestFreezeFrame()
        ObdInterestAggregator.requestMonitorStatus()
        ObdInterestAggregator.requestVin()
        ObdInterestAggregator.requestDiagPack()
        ObdInterestAggregator.requestMcuConfig()
        ObdInterestAggregator.requestAdapterReset()
        ObdInterestAggregator.enqueueRawCommand("ATI")
        ObdInterestAggregator.resetForTests()
    }
}
