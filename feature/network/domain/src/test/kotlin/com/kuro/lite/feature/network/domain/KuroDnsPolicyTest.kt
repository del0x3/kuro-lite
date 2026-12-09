package com.kuro.lite.feature.network.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KuroDnsPolicyTest {

    private fun baseSnapshot(
        networkId: Long = 100L,
        transport: NetworkTransport = NetworkTransport.WIFI,
        hasInternet: Boolean = true,
        isValidated: Boolean = true,
        hasCaptivePortal: Boolean = false,
        isPrivateDnsBroken: Boolean = false,
        currentMode: DnsMode = DnsMode.HOSTNAME,
        currentSpecifier: String? = "adult-filter-dns.cleanbrowsing.org"
    ) = NetworkSnapshot(
        networkId = networkId,
        transport = transport,
        hasInternet = hasInternet,
        isValidated = isValidated,
        hasCaptivePortal = hasCaptivePortal,
        isPrivateDnsBroken = isPrivateDnsBroken,
        currentMode = currentMode,
        currentSpecifier = currentSpecifier
    )

    @Test
    fun `falls back to opportunistic on captive portal`() {
        val decision = KuroDnsPolicy.evaluate(
            baseSnapshot(isValidated = false, hasCaptivePortal = true),
            fallbackNetworkId = null
        )
        assertEquals(DnsDecision.FallbackToOpportunistic("captive_portal"), decision)
    }

    @Test
    fun `falls back to opportunistic when private dns is broken`() {
        val decision = KuroDnsPolicy.evaluate(
            baseSnapshot(isValidated = false, isPrivateDnsBroken = true),
            fallbackNetworkId = null
        )
        assertEquals(DnsDecision.FallbackToOpportunistic("private_dns_broken"), decision)
    }

    @Test
    fun `probes and restores when switching to a new validated network`() {
        val decision = KuroDnsPolicy.evaluate(
            baseSnapshot(
                networkId = 102L,
                isValidated = true,
                currentMode = DnsMode.OPPORTUNISTIC
            ),
            fallbackNetworkId = 101L
        )
        assertEquals(DnsDecision.ProbeAndEnforceStrict("network_changed_or_validated"), decision)
    }

    @Test
    fun `keeps opportunistic on same port-853-blocked wifi without loop`() {
        val decision = KuroDnsPolicy.evaluate(
            baseSnapshot(
                networkId = 101L,
                transport = NetworkTransport.WIFI,
                isValidated = true,
                currentMode = DnsMode.OPPORTUNISTIC
            ),
            fallbackNetworkId = 101L
        )
        assertEquals(DnsDecision.KeepCurrent, decision)
    }

    @Test
    fun `probes and restores on cellular even if fallbackNetworkId was set`() {
        val decision = KuroDnsPolicy.evaluate(
            baseSnapshot(
                networkId = 101L,
                transport = NetworkTransport.CELLULAR,
                isValidated = true,
                currentMode = DnsMode.OPPORTUNISTIC
            ),
            fallbackNetworkId = 101L
        )
        assertEquals(DnsDecision.ProbeAndEnforceStrict("cellular_recovery"), decision)
    }

    @Test
    fun `probes and enforces strict when dns is off or untrusted`() {
        assertEquals(
            DnsDecision.ProbeAndEnforceStrict("manual_off_detected"),
            KuroDnsPolicy.evaluate(baseSnapshot(currentMode = DnsMode.OFF), null)
        )
        assertEquals(
            DnsDecision.ProbeAndEnforceStrict("untrusted_dns_host"),
            KuroDnsPolicy.evaluate(
                baseSnapshot(currentMode = DnsMode.HOSTNAME, currentSpecifier = "dns.google"),
                null
            )
        )
    }

    @Test
    fun `selectProvider follows cleanbrowsing then cloudflare then adguard`() {
        assertEquals(
            "adult-filter-dns.cleanbrowsing.org",
            KuroDnsPolicy.selectProvider(
                mapOf(
                    "adult-filter-dns.cleanbrowsing.org" to true,
                    "family.cloudflare-dns.com" to true
                )
            )
        )
        assertEquals(
            "family.cloudflare-dns.com",
            KuroDnsPolicy.selectProvider(
                mapOf(
                    "adult-filter-dns.cleanbrowsing.org" to false,
                    "family.cloudflare-dns.com" to true,
                    "family.adguard-dns.com" to true
                )
            )
        )
        assertEquals(
            "family.adguard-dns.com",
            KuroDnsPolicy.selectProvider(
                mapOf(
                    "adult-filter-dns.cleanbrowsing.org" to false,
                    "family.cloudflare-dns.com" to false,
                    "family.adguard-dns.com" to true
                )
            )
        )
        assertNull(
            KuroDnsPolicy.selectProvider(
                mapOf(
                    "adult-filter-dns.cleanbrowsing.org" to false,
                    "family.cloudflare-dns.com" to false,
                    "family.adguard-dns.com" to false
                )
            )
        )
    }
}
