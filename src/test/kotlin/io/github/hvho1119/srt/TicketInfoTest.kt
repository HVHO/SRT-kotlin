package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TicketInfoTest {
    @Test
    fun `getTickets by reservation id maps public ticket values`() {
        val ticketFixture = FixtureHarness.loadTicketFixture(
            "fixtures/canonical/tickets/ticket_detail_pnr0000002.json",
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            ticketInfoTransportResponse(ticketFixture.reservationId, *ticketFixture.tickets.toTypedArray()),
        )

        fixture.client.login("010-1234-1234", "password")

        val tickets = fixture.client.getTickets(ticketFixture.reservationId)

        assertEquals(ticketFixture.tickets, tickets)

        val request = fixture.transport.executedRequests.single { executed ->
            executed.path == "/ard/selectListArd02017_n.do"
        }
        assertEquals(ticketFixture.reservationId, request.formParameters["pnrNo"])
        assertEquals("1", request.formParameters["jrnySqno"])
    }

    @Test
    fun `getTickets by reservation delegates to reservation id lookup`() {
        val reservationsFixture = FixtureHarness.loadReservationsFixture(
            "fixtures/canonical/reservations/list_reservations_mixed.json",
        )
        val reservationRecord = reservationsFixture.reservations.first()
        val ticketFixture = FixtureHarness.loadTicketFixture(reservationRecord.ticketFixturePath)
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            ticketInfoTransportResponse(ticketFixture.reservationId, *ticketFixture.tickets.toTypedArray()),
        )

        fixture.client.login("010-1234-1234", "password")

        val tickets = fixture.client.getTickets(reservationRecord.reservation)

        assertEquals(ticketFixture.tickets, tickets)

        val request = fixture.transport.executedRequests.single { executed ->
            executed.path == "/ard/selectListArd02017_n.do"
        }
        assertEquals(reservationRecord.reservation.reservationId, request.formParameters["pnrNo"])
    }

    @Test
    fun `getTickets rejects logged out calls before network work`() {
        val reservation = FixtureHarness.loadReservationsFixture(
            "fixtures/canonical/reservations/list_reservations_mixed.json",
        ).reservations.first().reservation
        val fixture = reservationClient()

        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.getTickets(reservation.reservationId)
        }
        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.getTickets(reservation)
        }

        assertTrue(fixture.transport.executedRequests.isEmpty())
    }
}
