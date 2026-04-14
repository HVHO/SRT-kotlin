package io.github.hvho1119.srt

public data class ReservableTrainSnapshot(
    val trainCode: String,
    val departureStationCode: String,
    val arrivalStationCode: String,
    val departureStationRunOrder: String,
    val arrivalStationRunOrder: String,
    val departureStationConstitutionOrder: String,
    val arrivalStationConstitutionOrder: String,
    val generalSeatsAvailable: Boolean,
    val specialSeatsAvailable: Boolean,
    val waitlistAvailable: Boolean,
)
