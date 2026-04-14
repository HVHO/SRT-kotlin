package io.github.hvho1119.srt.internal.reservation

import io.github.hvho1119.srt.Train
import io.github.hvho1119.srt.ReservableTrainSnapshot

internal data class SrtResolvedTrain(
    val train: Train,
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

internal class SrtTrainRegistry {
    private val resolvedTrains: MutableMap<Train, SrtResolvedTrain> = linkedMapOf()

    internal fun remember(trains: List<SrtResolvedTrain>) {
        trains.forEach { train ->
            resolvedTrains[train.train] = train
        }
    }

    internal fun remember(train: Train, snapshot: ReservableTrainSnapshot) {
        resolvedTrains[train] = SrtResolvedTrain(
            train = train,
            trainCode = snapshot.trainCode,
            departureStationCode = snapshot.departureStationCode,
            arrivalStationCode = snapshot.arrivalStationCode,
            departureStationRunOrder = snapshot.departureStationRunOrder,
            arrivalStationRunOrder = snapshot.arrivalStationRunOrder,
            departureStationConstitutionOrder = snapshot.departureStationConstitutionOrder,
            arrivalStationConstitutionOrder = snapshot.arrivalStationConstitutionOrder,
            generalSeatsAvailable = snapshot.generalSeatsAvailable,
            specialSeatsAvailable = snapshot.specialSeatsAvailable,
            waitlistAvailable = snapshot.waitlistAvailable,
        )
    }

    internal fun extractReservableMetadata(train: Train): ReservableTrainSnapshot {
        val resolvedTrain = resolvedTrains[train]
            ?: throw io.github.hvho1119.srt.SrtValidationException("Only SRT search results can be converted to a snapshot")

        return ReservableTrainSnapshot(
            trainCode = resolvedTrain.trainCode,
            departureStationCode = resolvedTrain.departureStationCode,
            arrivalStationCode = resolvedTrain.arrivalStationCode,
            departureStationRunOrder = resolvedTrain.departureStationRunOrder,
            arrivalStationRunOrder = resolvedTrain.arrivalStationRunOrder,
            departureStationConstitutionOrder = resolvedTrain.departureStationConstitutionOrder,
            arrivalStationConstitutionOrder = resolvedTrain.arrivalStationConstitutionOrder,
            generalSeatsAvailable = resolvedTrain.generalSeatsAvailable,
            specialSeatsAvailable = resolvedTrain.specialSeatsAvailable,
            waitlistAvailable = resolvedTrain.waitlistAvailable,
        )
    }

    internal fun resolve(train: Train): SrtResolvedTrain? = resolvedTrains[train]
}
