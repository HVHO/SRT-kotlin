package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReservationListTest {
    @Test
    fun `listReservations maps reservation rows from the listing endpoint`() {
        val reservationsFixture = FixtureHarness.loadReservationsFixture(
            "fixtures/canonical/reservations/list_reservations_mixed.json",
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            reservationsTransportResponse(*reservationsFixture.reservations.map { it.reservation }.toTypedArray()),
        )

        fixture.client.login("010-1234-1234", "password")

        val reservations = fixture.client.listReservations()

        assertEquals(reservationsFixture.reservations.map { it.reservation }, reservations)

        val request = fixture.transport.executedRequests.single { executed ->
            executed.path == "/atc/selectListAtc14016_n.do"
        }
        assertEquals("0", request.formParameters["pageNo"])
    }

    @Test
    fun `listReservations filters unpaid rows when paidOnly is true`() {
        val reservationsFixture = FixtureHarness.loadReservationsFixture(
            "fixtures/canonical/reservations/list_reservations_mixed.json",
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            reservationsTransportResponse(*reservationsFixture.reservations.map { it.reservation }.toTypedArray()),
        )

        fixture.client.login("010-1234-1234", "password")

        val reservations = fixture.client.listReservations(paidOnly = true)

        assertEquals(
            reservationsFixture.reservations.map { it.reservation }.filter(Reservation::paid),
            reservations,
        )
    }

    @Test
    fun `listReservations rejects logged out calls before network work`() {
        val fixture = reservationClient()

        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.listReservations(paidOnly = true)
        }

        assertTrue(fixture.transport.executedRequests.isEmpty())
    }
}
