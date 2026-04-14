package io.github.hvho1119.srt.internal.reservation

import io.github.hvho1119.srt.Passenger
import io.github.hvho1119.srt.SrtValidationException
import io.github.hvho1119.srt.backendCode

internal object PassengerPayloadSerializer {
    internal fun combine(passengers: List<Passenger>): List<Passenger> {
        val countsByType = linkedMapOf<io.github.hvho1119.srt.PassengerType, Int>()
        passengers.forEach { passenger ->
            if (passenger.count < 0) {
                throw SrtValidationException("passenger counts must not be negative")
            }
            countsByType[passenger.type] = (countsByType[passenger.type] ?: 0) + passenger.count
        }

        return countsByType.entries.mapNotNull { (type, count) ->
            if (count <= 0) {
                null
            } else {
                Passenger(type = type, count = count)
            }
        }
    }

    internal fun serialize(
        passengers: List<Passenger>,
        reservedSeatClass: ReservedSeatClass,
        windowSeat: Boolean?,
    ): Map<String, String> {
        val combinedPassengers = combine(passengers)
        return buildMap {
            put("totPrnb", combinedPassengers.sumOf(Passenger::count).toString())
            put("psgGridcnt", combinedPassengers.size.toString())
            combinedPassengers.forEachIndexed { index, passenger ->
                val passengerIndex = index + 1
                put("psgTpCd$passengerIndex", passenger.type.backendCode)
                put("psgInfoPerPrnb$passengerIndex", passenger.count.toString())
                put("locSeatAttCd$passengerIndex", windowSeatCode(windowSeat))
                put("rqSeatAttCd$passengerIndex", DEFAULT_SEAT_ATTRIBUTE_CODE)
                put("dirSeatAttCd$passengerIndex", DEFAULT_DIRECTION_ATTRIBUTE_CODE)
                put("smkSeatAttCd$passengerIndex", DEFAULT_EMPTY_ATTRIBUTE_CODE)
                put("etcSeatAttCd$passengerIndex", DEFAULT_EMPTY_ATTRIBUTE_CODE)
                put("psrmClCd$passengerIndex", reservedSeatClass.backendCode)
            }
        }
    }

    private fun windowSeatCode(windowSeat: Boolean?): String = when (windowSeat) {
        null -> DEFAULT_ANY_SEAT_CODE
        true -> WINDOW_SEAT_CODE
        false -> AISLE_SEAT_CODE
    }

    private const val DEFAULT_ANY_SEAT_CODE: String = "000"
    private const val WINDOW_SEAT_CODE: String = "012"
    private const val AISLE_SEAT_CODE: String = "013"
    private const val DEFAULT_SEAT_ATTRIBUTE_CODE: String = "015"
    private const val DEFAULT_DIRECTION_ATTRIBUTE_CODE: String = "009"
    private const val DEFAULT_EMPTY_ATTRIBUTE_CODE: String = "000"
}
