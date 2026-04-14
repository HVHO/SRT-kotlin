package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.reservation.PassengerPayloadSerializer
import io.github.hvho1119.srt.internal.reservation.ReservedSeatClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class PassengerCombineTest {
    @Test
    fun `combine merges same passenger types and drops zero counts before serialization`() {
        val payload = PassengerPayloadSerializer.serialize(
            passengers = listOf(
                Passenger(type = PassengerType.ADULT, count = 1),
                Passenger(type = PassengerType.CHILD, count = 0),
                Passenger(type = PassengerType.ADULT, count = 2),
                Passenger(type = PassengerType.SENIOR, count = 1),
                Passenger(type = PassengerType.SENIOR, count = 0),
            ),
            reservedSeatClass = ReservedSeatClass.GENERAL,
            windowSeat = null,
        )

        assertEquals("4", payload["totPrnb"])
        assertEquals("2", payload["psgGridcnt"])
        assertEquals("1", payload["psgTpCd1"])
        assertEquals("3", payload["psgInfoPerPrnb1"])
        assertEquals("4", payload["psgTpCd2"])
        assertEquals("1", payload["psgInfoPerPrnb2"])
        assertEquals("000", payload["locSeatAttCd1"])
        assertEquals("1", payload["psrmClCd1"])
        assertFalse(payload.containsKey("psgTpCd3"))
    }
}
