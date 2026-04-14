package io.github.hvho1119.srt

public data class Ticket(
    val reservationId: String,
    val passenger: Passenger,
    val carNumber: String?,
    val seatNumber: String?,
    val price: Long,
    val discount: Long,
)
