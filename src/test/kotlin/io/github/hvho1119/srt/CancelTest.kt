package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CancelTest {
    @Test
    fun `cancel by reservation id posts python parity payload`() {
        val cancelFixture = FixtureHarness.loadCancelFixture(
            "fixtures/canonical/cancel/cancel_success_pnr0000001.json",
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            cancelTransportResponse(
                messageCode = cancelFixture.messageCode,
                message = cancelFixture.message,
            ),
        )

        fixture.client.login("010-1234-1234", "password")

        val cancelled = fixture.client.cancel(cancelFixture.reservationId)

        assertTrue(cancelled)

        val request = fixture.transport.executedRequests.single { executed ->
            executed.path == "/ard/selectListArd02045_n.do"
        }
        assertEquals(cancelFixture.reservationId, request.formParameters["pnrNo"])
        assertEquals("1", request.formParameters["jrnyCnt"])
        assertEquals("0", request.formParameters["rsvChgTno"])
    }

    @Test
    fun `cancel by reservation delegates to reservation id overload`() {
        val cancelFixture = FixtureHarness.loadCancelFixture(
            "fixtures/canonical/cancel/cancel_success_pnr0000001.json",
        )
        val reservationFixture = FixtureHarness.loadReservationFixture(cancelFixture.sourceReservationFixture)
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            cancelTransportResponse(
                messageCode = cancelFixture.messageCode,
                message = cancelFixture.message,
            ),
        )

        fixture.client.login("010-1234-1234", "password")

        val cancelled = fixture.client.cancel(reservationFixture.reservation)

        assertTrue(cancelled)

        val request = fixture.transport.executedRequests.single { executed ->
            executed.path == "/ard/selectListArd02045_n.do"
        }
        assertEquals(reservationFixture.reservation.reservationId, request.formParameters["pnrNo"])
    }

    @Test
    fun `cancel rejects logged out calls before network work`() {
        val reservation = FixtureHarness.loadReservationsFixture(
            "fixtures/canonical/reservations/list_reservations_mixed.json",
        ).reservations.first().reservation
        val fixture = reservationClient()

        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.cancel(reservation.reservationId)
        }
        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.cancel(reservation)
        }

        assertTrue(fixture.transport.executedRequests.isEmpty())
    }
}
