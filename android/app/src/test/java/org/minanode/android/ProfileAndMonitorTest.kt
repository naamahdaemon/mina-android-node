package org.minanode.android

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProfileAndMonitorTest {
    private val publicKey = "B62" + "a".repeat(52)

    @Test fun peerSettingsRoundTripAndReachTheNode() {
        val url = "https://bootnodes.minaprotocol.com/networks/mainnet.txt"
        val profile = NodeProfile(MinaNetwork.MAINNET, peerListUrl = url, peersDiscovery = false)
        val loaded = NodeProfile.fromJson(profile.network, JSONObject(profile.toJson().toString()))
        assertEquals(profile, loaded)
        loaded.validate(false)
        val args = loaded.arguments(File("work"), null)
        assertEquals(url, args[args.indexOf("--peer-list-url") + 1])
        assertTrue(args.contains("--no-peers-discovery"))
        val defaults = NodeProfile.fromJson(MinaNetwork.DEVNET, JSONObject("{}"))
        assertEquals("", defaults.peerListUrl)
        assertTrue(defaults.peersDiscovery)
        assertFalse(defaults.arguments(File("work"), null).contains("--peer-list-url"))
        assertFalse(defaults.arguments(File("work"), null).contains("--no-peers-discovery"))
    }

    @Test fun validatesPeerListUrlsBeforeLaunch() {
        for (url in listOf("", "  ", "https://example.org/peers.txt", "http://127.0.0.1:8080/peers")) {
            NodeProfile(peerListUrl = url).validate(false)
        }
        for (url in listOf("file:///tmp/peers", "https://", "https://user:password@example.org/", "https://example.org/#fragment", "https://example.org:70000/", "https://bad host/", "--help")) {
            assertTrue(url, runCatching { NodeProfile(peerListUrl = url).validate(false) }.isFailure)
        }
    }

    @Test fun oldProfilesKeepTheirValuesAndAcquireCompatibleDefaults() {
        val loaded = NodeProfile.fromJson(MinaNetwork.MAINNET, JSONObject("""{"producer":true,"checkpointSeconds":600,"slowNetwork":true}"""))
        assertTrue(loaded.producer)
        assertEquals(600, loaded.checkpointSeconds)
        assertEquals("", loaded.coinbaseReceiver)
        assertEquals(8303, loaded.libp2pPort)
        assertTrue(loaded.persistence)
        assertTrue(loaded.restore)
        assertEquals(1000L, loaded.blockInjectDelayMs)
    }

    @Test fun savesAndAppliesProductionNetworkStorageAndLoggingSettings() {
        val profile = NodeProfile(producer = true, coinbaseReceiver = publicKey, blockInjectDelayMs = 1500,
            snarkerBlockFirstLead = 600, maxPeers = 24, libp2pPort = 8400, logLevel = "debug",
            restore = false, restoreTimeoutSeconds = 120, allowWorkerControl = true)
        val loaded = NodeProfile.fromJson(profile.network, JSONObject(profile.toJson().toString()))
        assertEquals(profile, loaded)
        loaded.validate(true)
        val args = loaded.arguments(File("work"), File("key.json"))
        for ((name, value) in listOf("--coinbase-receiver" to publicKey, "--block-inject-delay-ms" to "1500",
            "--max-peers" to "24", "--libp2p-port" to "8400", "--log-level" to "debug",
            "--snarker-block-first-lead" to "600", "--frontier-store-load-timeout" to "120")) {
            assertEquals(name, value, args[args.indexOf(name) + 1])
        }
        assertTrue(args.contains("--frontier-store-no-restore"))
        assertTrue(args.contains("--allow-worker-control"))
    }

    @Test fun omitsCoinbaseOptionsWhenProductionIsOffOrReceiverIsEmpty() {
        assertFalse(NodeProfile(coinbaseReceiver = publicKey).arguments(File("work"), null).contains("--coinbase-receiver"))
        assertFalse(NodeProfile(producer = true).arguments(File("work"), File("key.json")).contains("--coinbase-receiver"))
        val args = NodeProfile(persistence = false, restore = false).arguments(File("work"), null)
        assertTrue(args.contains("--no-frontier-store"))
        assertFalse(args.contains("--frontier-store-no-restore"))
    }

    @Test fun rejectsInvalidReceiverAndConflictingPortsBeforeLaunch() {
        for (profile in listOf(NodeProfile(producer = true, coinbaseReceiver = "invalid"),
            NodeProfile(producer = true, blockInjectDelayMs = 999), NodeProfile(libp2pPort = NodeApi.PORT),
            NodeProfile(maxPeers = 0), NodeProfile(restoreTimeoutSeconds = 301), NodeProfile(snarkerBlockFirstLead = 4201))) {
            assertTrue(runCatching { profile.validate(true) }.isFailure)
        }
    }

    @Test fun separatesNetworksAndKeepsCredentialsOutOfArguments() {
        val args = NodeProfile(MinaNetwork.MAINNET, producer = true)
            .arguments(File("mainnet"), File("encrypted.json"))
        assertEquals("mainnet", args[1])
        assertTrue(args.contains("--android-credentials-stdin"))
        assertTrue(args.contains("--producer-key"))
        assertFalse(args.any { it.contains("password") || it.contains("MINA_PRIVKEY_PASS") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun producerRequiresImportedKey() { NodeProfile(producer = true).validate(false) }

    @Test fun rejectsFeeSyntaxUnsupportedByNode() {
        val profile = NodeProfile(snarker = true, snarkerPublicKey = "B62" + "a".repeat(52))
        profile.validate(false)
        for (fee in listOf("1e2", "-1", "0.0000000001", "1000000000")) {
            assertTrue(runCatching { profile.copy(snarkerFee = fee).validate(false) }.isFailure)
        }
    }

    @Test fun readsNanosecondProductionTimesAndTransactionCounts() {
        val raw = """{"attempts":[{"status":"Canonical","won_slot":{"global_slot":42,"slot_time":1000000000},
          "times":{"staged_ledger_diff_create_start":1000000000,"staged_ledger_diff_create_end":1040000000,
          "proof_create_start":2000000000,"proof_create_end":5000000000,"committed":6000000000},
          "block":{"hash":"example","height":90,"transactions":{"payments":2,"delegations":1,"zkapps":3}}}]}"""
        val block = ProductionParser.parse(raw).first.single()
        assertEquals(6, block.tx)
        assertEquals(3, block.zkapps)
        assertEquals(40.0, block.prepMs!!, 0.001)
        assertEquals(3.0, block.proofSeconds!!, 0.001)
        assertEquals(1.0, block.delaySeconds!!, 0.001)
        assertEquals(2000L, block.proofStartMs)
    }
    @Test fun recognizesMatchingChainObservationWithoutClaimingLocalProduction() {
        fun parse(extra: String) = ProductionParser.parse("""{"attempts":[{"status":"Discarded",$extra
          "won_slot":{"global_slot":42,"slot_time":1000000000},"times":{},
          "block":{"hash":"example","height":90}}]}""").first.single()
        for (confirmations in listOf(0, 15)) {
            val block = parse("\"matching_block_confirmations\":$confirmations,")
            assertEquals("MatchingInChain", block.status)
            assertEquals(ProductionOutcome.MATCHING_IN_CHAIN, ProductionOutcomePolicy.outcome(block))
            assertFalse(ProducerPowerPolicy.unfinished(block))
            assertEquals(1, ProductionWidgetPolicy.summary(listOf(block)).matching)
            assertEquals(0, ProductionWidgetPolicy.summary(listOf(block)).canonical)
            val reduced = ProductionOutcomePolicy.reduce(OutcomeState(initialized = true), emptyList(),
                listOf(block), 600_000L, true, 600_000L, 0)
            assertEquals(ProductionOutcome.MATCHING_IN_CHAIN, reduced.events.single().outcome)
        }
        assertEquals("Discarded", parse("").status)
        assertEquals("Discarded", parse("\"matching_block_confirmations\":null,").status)
    }

}
