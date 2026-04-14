package io.github.hvho1119.srt

public data class Passenger(
    val type: PassengerType,
    val count: Int = 1,
)

public enum class PassengerType {
    ADULT,
    CHILD,
    SENIOR,
    DISABILITY_1_TO_3,
    DISABILITY_4_TO_6,
}

internal val PassengerType.backendCode: String
    get() = when (this) {
        PassengerType.ADULT -> "1"
        PassengerType.DISABILITY_1_TO_3 -> "2"
        PassengerType.DISABILITY_4_TO_6 -> "3"
        PassengerType.SENIOR -> "4"
        PassengerType.CHILD -> "5"
    }
