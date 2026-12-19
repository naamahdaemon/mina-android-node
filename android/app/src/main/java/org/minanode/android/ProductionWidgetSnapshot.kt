package org.minanode.android

import org.json.JSONArray
import org.json.JSONObject

/** Bounded public measurements only, shared by every widget; no extra node requests. */
object ProductionWidgetSnapshot {
    fun enrich(data: JSONObject, state: NodeUiState, previous: JSONObject, now: Long) {
        val monitor = state.monitor
        data.put("blocks", JSONArray().also { a -> ProductionWidgetPolicy.recent(monitor.blocks, 500).forEach { b ->
            a.put(JSONObject().put("hash", b.hash).put("height", b.height).put("slot", b.slot).put("status", b.status)
                .put("tx", b.tx).put("zkapps", b.zkapps).put("snarks", b.snarks).put("prep", b.prepMs)
                .put("proof", b.proofSeconds).put("delay", b.delaySeconds).put("time", b.slotTimeMs ?: b.producedMs))
        } })
        val samples = monitor.samples.filter { it.timeMs in (now - 300_000)..now }
        val step = (samples.size / 60).coerceAtLeast(1)
        val selected = (samples.filterIndexed { index, _ -> index % step == 0 }.takeLast(59) + listOfNotNull(samples.lastOrNull())).distinctBy { it.timeMs }
        data.put("resources", JSONArray().also { a -> selected.forEach { s ->
            a.put(JSONObject().put("time", s.timeMs).put("ram", s.ramMiB)
                .put("cpu", s.cpu?.let { it / monitor.cpuCapacity * 100 }?.takeIf { it.isFinite() && it >= 0 }))
        } })
        data.put("temperature", monitor.temperature).put("freeGiB", monitor.freeGiB)
            .put("tipAge", state.status.ageSeconds).put("tipTime", state.status.bestTipTimestampMs)
            .put("producerError", monitor.producerError != null)
        val history = if (previous.optString("network") == state.network) previous.optJSONArray("temperatures") else null
        data.put("temperatures", JSONArray().also { a ->
            if (history != null) for (i in 0 until history.length()) history.optJSONObject(i)?.let {
                if (it.optLong("time") in (now - 300_000)..now) a.put(it)
            }
            if (state.run == RunPhase.RUNNING) a.put(JSONObject().put("time", now).put("value", monitor.temperature))
        }.let { array -> JSONArray().also { result ->
            for (i in (array.length() - 24).coerceAtLeast(0) until array.length()) result.put(array.getJSONObject(i))
        } })
    }
    fun blocks(data: JSONObject): List<ProducedBlock> {
        val a = data.optJSONArray("blocks") ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { b ->
            val slot = b.optLong("slot", -1).takeIf { it >= 0 } ?: return@let null
            fun number(key: String) = if (b.isNull(key)) null else b.optDouble(key).takeIf { it.isFinite() && it >= 0 }
            ProducedBlock(b.optString("hash"), b.optLong("height", -1).takeIf { it >= 0 }, slot, b.optString("status"),
                b.optInt("tx"), b.optInt("zkapps"), number("prep"), number("proof"), number("delay"),
                b.optLong("time", -1).takeIf { it > 0 }, null, null,
                snarks = b.optInt("snarks", -1).takeIf { it >= 0 }, slotTimeMs = b.optLong("time", -1).takeIf { it > 0 })
        } }
    }
}
