package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class ReserveTest {
    @Test
    fun `reserve rejects logged out calls before network work`() {
        val fixture = reservationClient()

        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.reserve(
                ReservationRequest(
                    train = manualTrain(),
                    passengers = listOf(Passenger(PassengerType.ADULT, count = 0)),
                ),
            )
        }

        assertTrue(fixture.transport.executedRequests.isEmpty())
    }

    @Test
    fun `reserve rejects trains without SRT metadata before reserve payload work`() {
        val fixture = reservationClient(loginSuccessTransportResponse())

        fixture.client.login("010-1234-1234", "password")

        val failure = assertThrows(SrtValidationException::class.java) {
            fixture.client.reserve(ReservationRequest(train = manualTrain()))
        }

        assertEquals("Only SRT search results can be reserved", failure.message)
        assertEquals(listOf("/apb/selectListApb01080_n.do"), fixture.transport.executedRequests.map { request -> request.path })
    }

    @Test
    fun `reserve accepts preloaded reservable metadata for a manual train`() {
        val train = manualTrain()
        val reservationId = "R202604120001"
        val expectedReservation = Reservation(
            reservationId = reservationId,
            train = train,
            passengerCount = 1,
            totalPrice = 12000L,
            paymentDeadline = null,
            paid = false,
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "reserve-key",
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            reserveSuccessTransportResponse(reservationId),
            reservationsTransportResponse(expectedReservation),
        )

        fixture.client.login("010-1234-1234", "password")
        fixture.client.preloadReservableMetadata(
            train = train,
            snapshot = ReservableTrainSnapshot(
                trainCode = "17",
                departureStationCode = "0551",
                arrivalStationCode = "0020",
                departureStationRunOrder = "001",
                arrivalStationRunOrder = "002",
                departureStationConstitutionOrder = "001",
                arrivalStationConstitutionOrder = "002",
                generalSeatsAvailable = train.generalSeatsAvailable,
                specialSeatsAvailable = train.specialSeatsAvailable,
                waitlistAvailable = train.waitlistAvailable,
            ),
        )

        val reservation = fixture.client.reserve(ReservationRequest(train = train))

        assertEquals(expectedReservation, reservation)
    }

    @Test
    fun `searched train exports a snapshot and fresh client reserves without a second search`() {
        val reserveFixture = FixtureHarness.loadReservationFixture("fixtures/canonical/reserve/reserve_general_success.json")
        val searchFixture = FixtureHarness.loadSearchFixture(reserveFixture.searchFixturePath)
        val searchClient = reservationClient(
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
                *searchFixture.trains.map { record ->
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

        val searchedTrain = searchClient.client.search(searchFixture.request)
            .first { train -> train.trainNumber == reserveFixture.selectedTrainNumber }
        val snapshot = searchClient.client.extractReservableMetadata(searchedTrain)

        assertEquals("17", snapshot.trainCode)
        assertTrue(searchClient.transport.searchRequests().isNotEmpty())

        val freshClient = reservationClient(
            loginSuccessTransportResponse(),
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "reserve-key",
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            reserveSuccessTransportResponse(reserveFixture.reservation.reservationId),
            reservationsTransportResponse(reserveFixture.reservation),
        )

        freshClient.client.login("010-1234-1234", "password")
        freshClient.client.preloadReservableMetadata(train = searchedTrain, snapshot = snapshot)

        val reservation = freshClient.client.reserve(reserveFixture.request.copy(train = searchedTrain))

        assertEquals(reserveFixture.reservation, reservation)
        assertTrue(freshClient.transport.searchRequests().isEmpty())
        assertTrue(freshClient.transport.executedRequests.none { request -> request.path == SEARCH_SCHEDULE_PATH })
    }

    @Test
    fun `extractReservableMetadata rejects manual trains not present in the registry`() {
        val fixture = reservationClient()

        val failure = assertThrows(SrtValidationException::class.java) {
            fixture.client.extractReservableMetadata(manualTrain())
        }

        assertEquals("Only SRT search results can be converted to a snapshot", failure.message)
        assertTrue(fixture.transport.executedRequests.isEmpty())
    }

    @Test
    fun `reserve hydrates reservation from lookup and preserves python style payload`() {
        val reserveFixture = FixtureHarness.loadReservationFixture("fixtures/canonical/reserve/reserve_general_success.json")
        val searchFixture = FixtureHarness.loadSearchFixture(reserveFixture.searchFixturePath)
        val reservationsFixture = FixtureHarness.loadReservationsFixture(reserveFixture.reservationsFixturePath)
        val fixture = reservationClient(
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
                *searchFixture.trains.map { record ->
                    searchRow(
                        train = record.train,
                        generalSeatState = record.generalSeatState,
                        specialSeatState = record.specialSeatState,
                        waitlistCode = record.waitlistCode,
                    )
                }.toTypedArray(),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
            loginSuccessTransportResponse(),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            reserveSuccessTransportResponse(reserveFixture.reservation.reservationId),
            reservationsTransportResponse(*reservationsFixture.reservations.map { it.reservation }.toTypedArray()),
        )

        val searchedTrain = fixture.client.search(searchFixture.request)
            .first { train -> train.trainNumber == reserveFixture.selectedTrainNumber }
        fixture.client.login("010-1234-1234", "password")

        val reservation = fixture.client.reserve(reserveFixture.request.copy(train = searchedTrain))

        assertEquals(reserveFixture.reservation, reservation)

        val reserveRequest = fixture.transport.executedRequests.first { request -> request.path == "/arc/selectListArc05013_n.do" }
        assertEquals("1101", reserveRequest.formParameters["jobId"])
        assertEquals("11", reserveRequest.formParameters["reserveType"])
        assertEquals("0551", reserveRequest.formParameters["dptRsStnCd1"])
        assertEquals("0020", reserveRequest.formParameters["arvRsStnCd1"])
        assertEquals("00301", reserveRequest.formParameters["trnNo1"])
        assertEquals("search-key", reserveRequest.formParameters["netfunnelKey"])
        assertEquals("1", reserveRequest.formParameters["totPrnb"])
        assertEquals("1", reserveRequest.formParameters["psgGridcnt"])
        assertEquals("1", reserveRequest.formParameters["psgTpCd1"])
        assertEquals("1", reserveRequest.formParameters["psrmClCd1"])
        assertEquals("000", reserveRequest.formParameters["locSeatAttCd1"])
    }

    private fun manualTrain(): Train = Train(
        trainNumber = "00999",
        departureStation = Station("수서"),
        arrivalStation = Station("부산"),
        departureDateTime = LocalDateTime.of(2026, 4, 12, 5, 30),
        arrivalDateTime = LocalDateTime.of(2026, 4, 12, 8, 11),
        generalSeatsAvailable = true,
        specialSeatsAvailable = false,
        waitlistAvailable = false,
    )
}
