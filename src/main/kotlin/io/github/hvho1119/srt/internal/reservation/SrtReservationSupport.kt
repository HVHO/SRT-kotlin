package io.github.hvho1119.srt.internal.reservation

import io.github.hvho1119.srt.Passenger
import io.github.hvho1119.srt.PassengerType
import io.github.hvho1119.srt.Reservation
import io.github.hvho1119.srt.ReservationRequest
import io.github.hvho1119.srt.Station
import io.github.hvho1119.srt.SrtValidationException
import io.github.hvho1119.srt.Ticket
import io.github.hvho1119.srt.Train
import io.github.hvho1119.srt.backendCode
import io.github.hvho1119.srt.internal.SrtJson
import io.github.hvho1119.srt.internal.SrtProtocolFailure
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelCoordinator
import io.github.hvho1119.srt.internal.protocol.SrtResponseDecoder
import io.github.hvho1119.srt.internal.search.StationRegistry
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class SrtReservationSupport(
    private val transportProvider: () -> SrtTransport,
    private val responseDecoder: SrtResponseDecoder,
    private val netFunnelCoordinator: NetFunnelCoordinator,
    private val trainRegistry: SrtTrainRegistry,
) {
    internal fun listReservations(paidOnly: Boolean): List<Reservation> =
        lookupReservations(
            paidOnly = paidOnly,
            fallbackTrain = null,
        )

    internal fun getTickets(reservationId: String): List<Ticket> {
        val response = transportProvider().execute(TicketInfoRequest(reservationId = reservationId).toTransportRequest())
        responseDecoder.requireSuccess(response.body)
        val root = parseJsonObject(response.body)
        return root.objectArray("trainListMap").map { row ->
            Ticket(
                reservationId = reservationId,
                passenger = Passenger(type = passengerTypeForCode(row.requiredString("psgTpCd"))),
                carNumber = row.stringOrNull("scarNo").blankAsNull(),
                seatNumber = row.stringOrNull("seatNo").blankAsNull(),
                price = row.requiredLong("rcvdAmt"),
                discount = row.requiredLong("dcntPrc"),
            )
        }
    }

    internal fun cancel(reservationId: String): Boolean {
        val response = transportProvider().execute(CancelRequest(reservationId = reservationId).toTransportRequest())
        responseDecoder.requireSuccess(response.body)
        return true
    }

    internal fun reserve(request: ReservationRequest): Reservation = reserve(
        job = ReservationJob.PERSONAL,
        request = request,
        mobilePhone = null,
        windowSeat = null,
    )

    internal fun reserveStandby(request: ReservationRequest, mobilePhone: String): Reservation = reserve(
        job = ReservationJob.STANDBY,
        request = request,
        mobilePhone = mobilePhone,
        windowSeat = null,
    )

    internal fun updateStandbyOptions(
        reservationId: String,
        agreeSms: Boolean,
        agreeClassChange: Boolean,
        telNo: String?,
    ): Boolean {
        val response = transportProvider().execute(
            StandbyOptionSettingsRequest(
                reservationId = reservationId,
                agreeSms = agreeSms,
                agreeClassChange = agreeClassChange,
                telNo = telNo,
            ).toTransportRequest(),
        )
        return response.statusCode in 200..299
    }

    private fun reserve(
        job: ReservationJob,
        request: ReservationRequest,
        mobilePhone: String?,
        windowSeat: Boolean?,
    ): Reservation {
        val resolvedTrain = requireReservableTrain(request.train)
        val combinedPassengers = PassengerPayloadSerializer.combine(request.passengers)
        if (combinedPassengers.isEmpty()) {
            throw SrtValidationException("passengers must include at least one traveler with a positive count")
        }
        val reservedSeatClass = SeatSelectionPolicy.resolve(request.seatPreference, request.train)

        return netFunnelCoordinator.retryWithFreshKeyOnInvalidCached(
            isInvalidCachedKeyFailure = { failure ->
                failure is io.github.hvho1119.srt.internal.SrtBackendFailure && failure.code == INVALID_NETFUNNEL_KEY
            },
        ) { netFunnelKey ->
            val response = transportProvider().execute(
                SrtTransportRequest(
                    path = RESERVE_PATH,
                    formParameters = buildReservePayload(
                        job = job,
                        resolvedTrain = resolvedTrain,
                        request = request,
                        combinedPassengers = combinedPassengers,
                        reservedSeatClass = reservedSeatClass,
                        mobilePhone = mobilePhone,
                        windowSeat = windowSeat,
                        netFunnelKey = netFunnelKey,
                    ),
                ),
            )

            responseDecoder.requireSuccess(response.body)
            val reservationId = extractReservationId(response.body)
            hydrateReservation(
                reservationId = reservationId,
                fallbackTrain = request.train,
            )
        }
    }

    private fun requireReservableTrain(train: Train): SrtResolvedTrain {
        val resolvedTrain = trainRegistry.resolve(train) ?: throw SrtValidationException(
            "Only SRT search results can be reserved",
        )
        if (resolvedTrain.trainCode != SRT_TRAIN_CODE) {
            throw SrtValidationException("Only SRT trains can be reserved")
        }
        return resolvedTrain
    }

    private fun buildReservePayload(
        job: ReservationJob,
        resolvedTrain: SrtResolvedTrain,
        request: ReservationRequest,
        combinedPassengers: List<io.github.hvho1119.srt.Passenger>,
        reservedSeatClass: ReservedSeatClass,
        mobilePhone: String?,
        windowSeat: Boolean?,
        netFunnelKey: String,
    ): Map<String, String> = buildMap {
        put("jobId", job.code)
        put("jrnyCnt", "1")
        put("jrnyTpCd", "11")
        put("jrnySqno1", "001")
        put("stndFlg", "N")
        put("trnGpCd1", SRT_GROUP_CODE)
        put("trnGpCd", TRAIN_GROUP_CODE)
        put("grpDv", "0")
        put("rtnDv", "0")
        put("stlbTrnClsfCd1", resolvedTrain.trainCode)
        put("dptRsStnCd1", resolvedTrain.departureStationCode)
        put("dptRsStnCdNm1", request.train.departureStation.name)
        put("arvRsStnCd1", resolvedTrain.arrivalStationCode)
        put("arvRsStnCdNm1", request.train.arrivalStation.name)
        put("dptDt1", request.train.departureDateTime.toLocalDate().format(DATE_FORMATTER))
        put("dptTm1", request.train.departureDateTime.toLocalTime().format(TIME_FORMATTER))
        put("arvTm1", request.train.arrivalDateTime.toLocalTime().format(TIME_FORMATTER))
        put("trnNo1", formatTrainNumber(request.train.trainNumber))
        put("runDt1", request.train.departureDateTime.toLocalDate().format(DATE_FORMATTER))
        put("dptStnConsOrdr1", resolvedTrain.departureStationConstitutionOrder)
        put("arvStnConsOrdr1", resolvedTrain.arrivalStationConstitutionOrder)
        put("dptStnRunOrdr1", resolvedTrain.departureStationRunOrder)
        put("arvStnRunOrdr1", resolvedTrain.arrivalStationRunOrder)
        put("mblPhone", mobilePhone.orEmpty())
        put("netfunnelKey", netFunnelKey)
        if (job == ReservationJob.PERSONAL) {
            put("reserveType", PERSONAL_RESERVE_TYPE)
        }
        putAll(
            PassengerPayloadSerializer.serialize(
                passengers = combinedPassengers,
                reservedSeatClass = reservedSeatClass,
                windowSeat = if (job == ReservationJob.PERSONAL) windowSeat else null,
            ),
        )
    }

    private fun extractReservationId(responseBody: String): String {
        val root = parseJsonObject(responseBody)
        return root.objectArray("reservListMap")
            .firstOrNull()
            ?.stringOrNull("pnrNo")
            ?: throw SrtProtocolFailure("Reserve response did not include a reservation identifier")
    }

    private fun hydrateReservation(reservationId: String, fallbackTrain: Train): Reservation {
        val reservations = lookupReservations(
            paidOnly = false,
            fallbackTrain = fallbackTrain,
        )
        return reservations.firstOrNull { reservation -> reservation.reservationId == reservationId }
            ?: throw SrtProtocolFailure("Reservation $reservationId was not present in reservation lookup results")
    }

    private fun lookupReservations(
        paidOnly: Boolean,
        fallbackTrain: Train?,
    ): List<Reservation> {
        val response = transportProvider().execute(
            SrtTransportRequest(
                path = RESERVATIONS_PATH,
                formParameters = mapOf("pageNo" to "0"),
            ),
        )
        responseDecoder.requireSuccess(response.body)
        return parseReservations(
            responseBody = response.body,
            fallbackTrain = fallbackTrain,
            paidOnly = paidOnly,
        )
    }

    private fun parseReservations(
        responseBody: String,
        fallbackTrain: Train?,
        paidOnly: Boolean,
    ): List<Reservation> {
        val root = parseJsonObject(responseBody)
        val trainRows = root.objectArray("trainListMap")
        val payRows = root.objectArray("payListMap")
        if (trainRows.size != payRows.size) {
            throw SrtProtocolFailure("Reservation lookup returned mismatched train and payment datasets")
        }

        val fallbackResolvedTrain = fallbackTrain?.let(trainRegistry::resolve)
        return trainRows.zip(payRows).mapNotNull { (trainRow, payRow) ->
            val paid = payRow.stringOrNull("stlFlg") == PAID_FLAG
            if (paidOnly && !paid) {
                return@mapNotNull null
            }
            val departureDate = payRow.stringOrNull("dptDt")
                ?: fallbackTrain?.departureDateTime?.toLocalDate()?.format(DATE_FORMATTER)
                ?: throw SrtProtocolFailure("Reservation lookup row is missing departure date")
            val departureTime = payRow.stringOrNull("dptTm")
                ?: fallbackTrain?.departureDateTime?.toLocalTime()?.format(TIME_FORMATTER)
                ?: throw SrtProtocolFailure("Reservation lookup row is missing departure time")
            val arrivalDate = payRow.stringOrNull("arvDt")
                ?: fallbackTrain?.arrivalDateTime?.toLocalDate()?.format(DATE_FORMATTER)
                ?: throw SrtProtocolFailure("Reservation lookup row is missing arrival date")
            val arrivalTime = payRow.stringOrNull("arvTm")
                ?: fallbackTrain?.arrivalDateTime?.toLocalTime()?.format(TIME_FORMATTER)
                ?: throw SrtProtocolFailure("Reservation lookup row is missing arrival time")
            val departureStationCode = payRow.stringOrNull("dptRsStnCd")
                ?: fallbackResolvedTrain?.departureStationCode
                ?: throw SrtProtocolFailure("Reservation lookup row is missing departure station code")
            val arrivalStationCode = payRow.stringOrNull("arvRsStnCd")
                ?: fallbackResolvedTrain?.arrivalStationCode
                ?: throw SrtProtocolFailure("Reservation lookup row is missing arrival station code")

            Reservation(
                reservationId = trainRow.requiredString("pnrNo"),
                train = Train(
                    trainNumber = payRow.stringOrNull("trnNo")
                        ?: fallbackTrain?.trainNumber
                        ?: throw SrtProtocolFailure("Reservation lookup row is missing train number"),
                    departureStation = StationRegistry.stationForCode(
                        code = departureStationCode,
                        fallbackName = payRow.stringOrNull("dptRsStnCdNm") ?: fallbackTrain?.departureStation?.name,
                    ),
                    arrivalStation = StationRegistry.stationForCode(
                        code = arrivalStationCode,
                        fallbackName = payRow.stringOrNull("arvRsStnCdNm") ?: fallbackTrain?.arrivalStation?.name,
                    ),
                    departureDateTime = LocalDateTime.of(
                        LocalDate.parse(departureDate, DATE_FORMATTER),
                        LocalTime.parse(departureTime, TIME_FORMATTER),
                    ),
                    arrivalDateTime = LocalDateTime.of(
                        LocalDate.parse(arrivalDate, DATE_FORMATTER),
                        LocalTime.parse(arrivalTime, TIME_FORMATTER),
                    ),
                    generalSeatsAvailable = payRow.stringOrNull("gnrmRsvPsbStr")?.let { AVAILABLE_SEAT_MARKER in it }
                        ?: fallbackTrain?.generalSeatsAvailable
                        ?: false,
                    specialSeatsAvailable = payRow.stringOrNull("sprmRsvPsbStr")?.let { AVAILABLE_SEAT_MARKER in it }
                        ?: fallbackTrain?.specialSeatsAvailable
                        ?: false,
                    waitlistAvailable = payRow.stringOrNull("rsvWaitPsbCd")?.let { WAITLIST_AVAILABLE_MARKER in it }
                        ?: fallbackTrain?.waitlistAvailable
                        ?: false,
                ),
                passengerCount = trainRow.requiredInt("tkSpecNum"),
                totalPrice = trainRow.requiredLong("rcvdAmt"),
                paymentDeadline = if (paid) {
                    null
                } else {
                    paymentDeadline(
                        date = payRow.stringOrNull("iseLmtDt"),
                        time = payRow.stringOrNull("iseLmtTm"),
                    )
                },
                paid = paid,
            )
        }
    }

    private fun paymentDeadline(date: String?, time: String?): LocalDateTime? {
        if (date.isNullOrBlank() || time.isNullOrBlank()) {
            return null
        }
        return LocalDateTime.of(
            LocalDate.parse(date, DATE_FORMATTER),
            LocalTime.parse(time, TIME_FORMATTER),
        )
    }

    private fun parseJsonObject(payload: String): JsonObject = SrtJson.instance.parseToJsonElement(payload).jsonObject

    private fun formatTrainNumber(trainNumber: String): String = trainNumber.toIntOrNull()?.let { numericTrainNumber ->
        "%05d".format(numericTrainNumber)
    } ?: trainNumber.padStart(5, '0')

    private fun JsonObject.objectArray(name: String): List<JsonObject> =
        get(name)?.jsonArray?.map { element -> element.jsonObject }
            ?: throw SrtProtocolFailure("Missing $name in SRT response payload")

    private fun JsonObject.requiredString(name: String): String =
        stringOrNull(name) ?: throw SrtProtocolFailure("Missing $name in SRT response payload")

    private fun JsonObject.requiredInt(name: String): Int =
        requiredString(name).toIntOrNull()
            ?: throw SrtProtocolFailure("Invalid $name in SRT response payload")

    private fun JsonObject.requiredLong(name: String): Long =
        requiredString(name).toLongOrNull()
            ?: throw SrtProtocolFailure("Invalid $name in SRT response payload")

    private fun JsonObject.stringOrNull(name: String): String? = get(name)?.jsonPrimitive?.contentOrNull

    private fun String?.blankAsNull(): String? = this?.takeUnless(String::isBlank)

    private fun passengerTypeForCode(code: String): PassengerType =
        PassengerType.entries.firstOrNull { passengerType -> passengerType.backendCode == code }
            ?: throw SrtProtocolFailure("Unsupported passenger type code $code in SRT response payload")

    private companion object {
        private const val RESERVE_PATH: String = "/arc/selectListArc05013_n.do"
        private const val RESERVATIONS_PATH: String = "/atc/selectListAtc14016_n.do"
        private const val TICKET_INFO_PATH: String = "/ard/selectListArd02017_n.do"
        private const val CANCEL_PATH: String = "/ard/selectListArd02045_n.do"
        private const val STANDBY_OPTION_PATH: String = "/ata/selectListAta01135_n.do"
        private const val INVALID_NETFUNNEL_KEY: String = "NET000001"
        private const val SRT_TRAIN_CODE: String = "17"
        private const val SRT_GROUP_CODE: String = "300"
        private const val TRAIN_GROUP_CODE: String = "109"
        private const val PERSONAL_RESERVE_TYPE: String = "11"
        private const val PAID_FLAG: String = "Y"
        private const val AVAILABLE_SEAT_MARKER: String = "예약가능"
        private const val WAITLIST_AVAILABLE_MARKER: String = "9"

        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmmss")
    }

    internal enum class ReservationJob(val code: String) {
        PERSONAL("1101"),
        STANDBY("1102"),
    }

    internal data class StandbyOptionSettingsRequest(
        val reservationId: String,
        val agreeSms: Boolean,
        val agreeClassChange: Boolean,
        val telNo: String?,
    ) {
        fun toTransportRequest(): SrtTransportRequest = SrtTransportRequest(
            path = STANDBY_OPTION_PATH,
            formParameters = mapOf(
                "pnrNo" to reservationId,
                "psrmClChgFlg" to if (agreeClassChange) "Y" else "N",
                "smsSndFlg" to if (agreeSms) "Y" else "N",
                "telNo" to if (agreeSms) telNo.orEmpty() else "",
            ),
        )
    }

    internal data class TicketInfoRequest(
        val reservationId: String,
    ) {
        fun toTransportRequest(): SrtTransportRequest = SrtTransportRequest(
            path = TICKET_INFO_PATH,
            formParameters = mapOf(
                "pnrNo" to reservationId,
                "jrnySqno" to "1",
            ),
        )
    }

    internal data class CancelRequest(
        val reservationId: String,
    ) {
        fun toTransportRequest(): SrtTransportRequest = SrtTransportRequest(
            path = CANCEL_PATH,
            formParameters = mapOf(
                "pnrNo" to reservationId,
                "jrnyCnt" to "1",
                "rsvChgTno" to "0",
            ),
        )
    }
}
