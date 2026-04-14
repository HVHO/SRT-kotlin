package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.reservation.ReservedSeatClass
import io.github.hvho1119.srt.internal.reservation.SeatSelectionPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class SeatPreferenceTest {
    @Test
    fun `seat preference policy falls back with python parity`() {
        val generalOnlyTrain = train(generalSeatsAvailable = true, specialSeatsAvailable = true)
        val specialOnlyTrain = train(generalSeatsAvailable = true, specialSeatsAvailable = true)
        val generalFirstFallbackTrain = train(generalSeatsAvailable = false, specialSeatsAvailable = false)
        val specialFirstFallbackTrain = train(generalSeatsAvailable = false, specialSeatsAvailable = false)

        assertEquals(ReservedSeatClass.GENERAL, SeatSelectionPolicy.resolve(SeatPreference.GENERAL_ONLY, generalOnlyTrain))
        assertEquals(ReservedSeatClass.SPECIAL, SeatSelectionPolicy.resolve(SeatPreference.SPECIAL_ONLY, specialOnlyTrain))
        assertEquals(
            ReservedSeatClass.SPECIAL,
            SeatSelectionPolicy.resolve(SeatPreference.GENERAL_FIRST, generalFirstFallbackTrain),
        )
        assertEquals(
            ReservedSeatClass.GENERAL,
            SeatSelectionPolicy.resolve(SeatPreference.SPECIAL_FIRST, specialFirstFallbackTrain),
        )
    }

    private fun train(generalSeatsAvailable: Boolean, specialSeatsAvailable: Boolean): Train = Train(
        trainNumber = "00301",
        departureStation = Station("수서"),
        arrivalStation = Station("부산"),
        departureDateTime = LocalDateTime.of(2026, 4, 12, 5, 30),
        arrivalDateTime = LocalDateTime.of(2026, 4, 12, 8, 11),
        generalSeatsAvailable = generalSeatsAvailable,
        specialSeatsAvailable = specialSeatsAvailable,
        waitlistAvailable = true,
    )
}
