package io.github.hvho1119.srt.internal.reservation

import io.github.hvho1119.srt.SeatPreference
import io.github.hvho1119.srt.Train

internal enum class ReservedSeatClass(val backendCode: String) {
    GENERAL("1"),
    SPECIAL("2"),
}

internal object SeatSelectionPolicy {
    internal fun resolve(preference: SeatPreference, train: Train): ReservedSeatClass = when (preference) {
        SeatPreference.GENERAL_ONLY -> ReservedSeatClass.GENERAL
        SeatPreference.SPECIAL_ONLY -> ReservedSeatClass.SPECIAL
        SeatPreference.GENERAL_FIRST -> {
            if (train.generalSeatsAvailable) {
                ReservedSeatClass.GENERAL
            } else {
                ReservedSeatClass.SPECIAL
            }
        }

        SeatPreference.SPECIAL_FIRST -> {
            if (train.specialSeatsAvailable) {
                ReservedSeatClass.SPECIAL
            } else {
                ReservedSeatClass.GENERAL
            }
        }
    }
}
