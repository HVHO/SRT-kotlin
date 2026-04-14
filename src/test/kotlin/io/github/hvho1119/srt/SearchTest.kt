package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.LocalTime

class SearchTest {
    @Test
    fun `search works while logged out and maps station names to backend codes internally`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                *fixtureData.trains.map { record ->
                    searchRow(
                        train = record.train,
                        generalSeatState = record.generalSeatState,
                        specialSeatState = record.specialSeatState,
                        waitlistCode = record.waitlistCode,
                    )
                }.toTypedArray(),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
        )

        assertFalse(fixture.client.isLoggedIn())

        val trains = fixture.client.search(fixtureData.request)

        assertEquals(fixtureData.trains.map { it.train }, trains)
        assertFalse(fixture.client.isLoggedIn())

        val firstRequest = fixture.transport.searchRequests().first()
        assertEquals("0551", firstRequest.formParameters["dptRsStnCd"])
        assertEquals("0020", firstRequest.formParameters["arvRsStnCd"])
        assertEquals("20260412", firstRequest.formParameters["dptDt"])
        assertEquals("000000", firstRequest.formParameters["dptTm"])
        assertEquals("search-key", firstRequest.formParameters["netfunnelKey"])
    }

    @Test
    fun `search paginates until exhaustion and filters returned trains to SRT only`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val ktxTrain = fixtureData.trains.first().train.copy(
            trainNumber = "00101",
            departureDateTime = LocalDateTime.of(2026, 4, 12, 5, 0),
            arrivalDateTime = LocalDateTime.of(2026, 4, 12, 7, 30),
        )
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                searchRow(
                    train = ktxTrain,
                    generalSeatState = "예약가능",
                    specialSeatState = "예약가능",
                    waitlistCode = "0",
                    trainCode = "00",
                ),
                searchRow(
                    train = fixtureData.trains[0].train,
                    generalSeatState = fixtureData.trains[0].generalSeatState,
                    specialSeatState = fixtureData.trains[0].specialSeatState,
                    waitlistCode = fixtureData.trains[0].waitlistCode,
                ),
            ),
            searchTransportResponse(
                searchRow(
                    train = fixtureData.trains[1].train,
                    generalSeatState = fixtureData.trains[1].generalSeatState,
                    specialSeatState = fixtureData.trains[1].specialSeatState,
                    waitlistCode = fixtureData.trains[1].waitlistCode,
                ),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
        )

        val trains = fixture.client.search(fixtureData.request)

        assertEquals(fixtureData.trains.map { it.train }, trains)
        assertEquals(
            listOf("000000", "053001", "060001"),
            fixture.transport.searchRequests().map { request -> request.formParameters.getValue("dptTm") },
        )
    }

    @Test
    fun `availableOnly filters out trains without available seats`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val soldOutTrain = fixtureData.trains.first().train.copy(
            trainNumber = "00999",
            departureDateTime = LocalDateTime.of(2026, 4, 12, 6, 30),
            arrivalDateTime = LocalDateTime.of(2026, 4, 12, 9, 10),
        )
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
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
                searchRow(
                    train = soldOutTrain,
                    generalSeatState = "매진",
                    specialSeatState = "매진",
                    waitlistCode = "9",
                ),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
        )

        val trains = fixture.client.search(fixtureData.request.copy(availableOnly = true))

        assertEquals(listOf(fixtureData.trains[0].train), trains)
    }

    @Test
    fun `timeLimit stops pagination and filters returned results`() {
        val fixtureData = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val request = fixtureData.request.copy(
            departureTime = LocalTime.of(5, 0),
            timeLimit = LocalTime.of(5, 45),
            availableOnly = false,
        )
        val firstTrain = fixtureData.trains[0].train
        val secondTrain = fixtureData.trains[1].train
        val fixture = searchClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                searchRow(
                    train = firstTrain,
                    generalSeatState = fixtureData.trains[0].generalSeatState,
                    specialSeatState = fixtureData.trains[0].specialSeatState,
                    waitlistCode = fixtureData.trains[0].waitlistCode,
                ),
                searchRow(
                    train = secondTrain,
                    generalSeatState = fixtureData.trains[1].generalSeatState,
                    specialSeatState = fixtureData.trains[1].specialSeatState,
                    waitlistCode = fixtureData.trains[1].waitlistCode,
                ),
            ),
        )

        val trains = fixture.client.search(request)

        assertEquals(listOf(firstTrain), trains)
        assertEquals(1, fixture.transport.searchRequests().size)
        assertEquals("050000", fixture.transport.searchRequests().single().formParameters["dptTm"])
        assertTrue(trains.all { train -> !train.departureDateTime.toLocalTime().isAfter(LocalTime.of(5, 45)) })
    }
}
