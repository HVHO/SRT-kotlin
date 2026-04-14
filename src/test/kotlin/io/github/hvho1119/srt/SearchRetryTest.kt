package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchRetryTest {
    @Test
    fun `search retries once with a fresh key after invalid cached key failure`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "cached-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "502", msg = "\"Already Completed\""),
            searchFailureTransportResponse(code = INVALID_NETFUNNEL_KEY, message = "cached key rejected by search"),
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "fresh-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                searchRow(
                    train = fixtureData.trains[0].train,
                    generalSeatState = fixtureData.trains[0].generalSeatState,
                    specialSeatState = fixtureData.trains[0].specialSeatState,
                    waitlistCode = fixtureData.trains[0].waitlistCode,
                ),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
        )

        fixture.primeCachedNetFunnelKey()

        val trains = fixture.client.search(fixtureData.request)

        assertEquals(listOf(fixtureData.trains[0].train), trains)
        assertEquals(
            listOf("cached-key", "fresh-key", "fresh-key"),
            fixture.transport.searchRequests().map { request -> request.formParameters.getValue("netfunnelKey") },
        )
        assertEquals(listOf("5101", "5004", "5004", "5101", "5004"), fixture.transport.netFunnelOpcodes())
        assertFalse(fixture.client.isLoggedIn())
    }

    @Test
    fun `search only retries once when the refreshed key also fails`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "cached-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "502", msg = "\"Already Completed\""),
            searchFailureTransportResponse(code = INVALID_NETFUNNEL_KEY, message = "cached key rejected by search"),
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "fresh-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchFailureTransportResponse(code = INVALID_NETFUNNEL_KEY, message = "search still rejects the key"),
        )

        fixture.primeCachedNetFunnelKey()

        val failure = assertThrows(SrtOperationException::class.java) {
            fixture.client.search(fixtureData.request)
        }

        assertEquals("search still rejects the key", failure.message)
        assertEquals(
            listOf("cached-key", "fresh-key"),
            fixture.transport.searchRequests().map { request -> request.formParameters.getValue("netfunnelKey") },
        )
        assertEquals(listOf("5101", "5004", "5004", "5101", "5004"), fixture.transport.netFunnelOpcodes())
    }

    @Test
    fun `search maps internal NetFunnel failures to the public typed exception`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val fixture = searchClient(
            io.github.hvho1119.srt.internal.SrtTimeoutFailure(
                request = io.github.hvho1119.srt.internal.transport.SrtTransportRequest(
                    path = "https://nf.letskorail.com/ts.wseq",
                    method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET,
                ),
                cause = RuntimeException("timed out"),
            ),
        )

        val failure = assertThrows(SrtNetFunnelException::class.java) {
            fixture.client.search(fixtureData.request)
        }

        assertTrue(failure.message!!.contains("NetFunnel request timed out"))
    }

    private companion object {
        private const val INVALID_NETFUNNEL_KEY: String = "NET000001"
    }
}
