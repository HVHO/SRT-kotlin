package io.github.hvho1119.srt

import java.time.LocalDateTime

public data class Reservation(
    val reservationId: String,
    val train: Train,
    val passengerCount: Int,
    val totalPrice: Long,
    val paymentDeadline: LocalDateTime?,
    val paid: Boolean,
)
