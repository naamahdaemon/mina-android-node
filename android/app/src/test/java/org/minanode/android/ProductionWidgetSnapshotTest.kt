package org.minanode.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProductionWidgetSnapshotTest {
    @Test fun publicSnapshotIsBoundedAndDoesNotPersistLogsOrErrorDetails() {
        val now = 1_000_000L
        val samples = (0..1000).map { ResourceSample(now - it * 1000, 100.0, null) }.reversed()
        val state = NodeUiState(run = RunPhase.RUNNING, log = "PRIVATE-LOG-MARKER", message = UiText.raw("PRIVATE-MESSAGE-MARKER"),
            monitor = MonitorState(samples = samples, cpuCapacity = 400.0, producerError = UiText.raw("PRIVATE-ERROR-MARKER")))
        val data = JSONObject()
        ProductionWidgetSnapshot.enrich(data, state, JSONObject(), now)
        assertTrue(data.getJSONArray("resources").length() <= 60)
        assertEquals(25.0, data.getJSONArray("resources").getJSONObject(0).getDouble("cpu"), 0.00001)
        assertTrue(data.getJSONArray("resources").getJSONObject(0).isNull("ram"))
        assertFalse(data.toString().contains("PRIVATE-"))
        assertTrue(data.getBoolean("producerError"))
    }
    @Test fun blockRoundTripPreservesAbsentMeasurementsAndSlotIdentity() {
        val b = ProducedBlock("", null, 123, "Missed", 0, 0, null, null, null, null, null, null)
        val data = JSONObject()
        ProductionWidgetSnapshot.enrich(data, NodeUiState(monitor = MonitorState(blocks = listOf(b))), JSONObject(), 1000)
        val result = ProductionWidgetSnapshot.blocks(data).single()
        assertEquals(123L, result.slot)
        assertEquals("Missed", result.status)
        assertNull(result.height)
        assertNull(result.prepMs)
        assertNull(result.proofSeconds)
        assertNull(result.delaySeconds)
        assertNull(result.snarks)
    }
    @Test fun temperatureHistoryIsNotMixedAcrossNetworks() {
        val previous = JSONObject("""{"network":"mainnet","temperatures":[{"time":999,"value":36}]}""")
        val data = JSONObject()
        ProductionWidgetSnapshot.enrich(data, NodeUiState(network = "devnet", run = RunPhase.STOPPED), previous, 1000)
        assertEquals(0, data.getJSONArray("temperatures").length())
    }
}
