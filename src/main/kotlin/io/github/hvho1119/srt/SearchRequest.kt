package io.github.hvho1119.srt

import java.time.LocalDate
import java.time.LocalTime

public data class SearchRequest(
    val departureStation: Station,
    val arrivalStation: Station,
    val departureDate: LocalDate,
    val departureTime: LocalTime = LocalTime.MIDNIGHT,
    val timeLimit: LocalTime? = null,
    val availableOnly: Boolean = true,
) {
    internal fun validate() {
        departureStation.validate("departureStation")
        arrivalStation.validate("arrivalStation")
        if (departureStation == arrivalStation) {
            throw SrtValidationException("departureStation and arrivalStation must differ")
        }
        if (timeLimit != null && timeLimit < departureTime) {
            throw SrtValidationException("timeLimit must be at or after departureTime")
        }
    }
}
