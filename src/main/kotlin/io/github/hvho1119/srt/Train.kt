package io.github.hvho1119.srt

import java.time.LocalDateTime

public data class Train(
    val trainNumber: String,
    val departureStation: Station,
    val arrivalStation: Station,
    val departureDateTime: LocalDateTime,
    val arrivalDateTime: LocalDateTime,
    val generalSeatsAvailable: Boolean,
    val specialSeatsAvailable: Boolean,
    val waitlistAvailable: Boolean,
) {
    internal fun validate() {
        if (trainNumber.isBlank()) {
            throw SrtValidationException("trainNumber must not be blank")
        }
        departureStation.validate("departureStation")
        arrivalStation.validate("arrivalStation")
    }
}
