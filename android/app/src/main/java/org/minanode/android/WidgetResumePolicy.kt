package org.minanode.android

object WidgetResumePolicy {
    fun allowed(run: RunPhase, liveNetwork: String, requestedNetwork: String?) =
        run == RunPhase.SUSPENDED && requestedNetwork in setOf("mainnet", "devnet") && liveNetwork == requestedNetwork
}
