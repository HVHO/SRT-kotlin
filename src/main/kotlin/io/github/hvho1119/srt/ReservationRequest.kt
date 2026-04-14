package io.github.hvho1119.srt

public data class ReservationRequest(
    val train: Train,
    val passengers: List<Passenger> = listOf(Passenger(PassengerType.ADULT)),
    val seatPreference: SeatPreference = SeatPreference.GENERAL_FIRST,
) {
    internal fun validate() {
        train.validate()
        if (passengers.isEmpty()) {
            throw SrtValidationException("passengers must not be empty")
        }
        if (passengers.any { it.count < 0 }) {
            throw SrtValidationException("passenger counts must not be negative")
        }
    }
}
