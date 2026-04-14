package io.github.hvho1119.srt.internal.search

import io.github.hvho1119.srt.SearchRequest
import io.github.hvho1119.srt.Train
import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.SrtProtocolFailure
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelCoordinator
import io.github.hvho1119.srt.internal.protocol.SrtResponseDecoder
import io.github.hvho1119.srt.internal.reservation.SrtResolvedTrain
import io.github.hvho1119.srt.internal.reservation.SrtTrainRegistry
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal class SrtSearchSupport(
    private val transportProvider: () -> SrtTransport,
    private val responseDecoder: SrtResponseDecoder,
    private val netFunnelCoordinator: NetFunnelCoordinator,
    private val trainRegistry: SrtTrainRegistry,
) {
    internal fun search(request: SearchRequest): List<Train> {
        val criteria = ResolvedSearchCriteria.from(request)
        return netFunnelCoordinator.retryWithFreshKeyOnInvalidCached(
            isInvalidCachedKeyFailure = { failure ->
                failure is SrtBackendFailure && failure.code == INVALID_NETFUNNEL_KEY
            },
        ) { netFunnelKey ->
            searchAllPages(criteria = criteria, netFunnelKey = netFunnelKey)
        }
    }

    private fun searchAllPages(
        criteria: ResolvedSearchCriteria,
        netFunnelKey: String,
    ): List<Train> {
        val collected = mutableListOf<SearchTrainRecord>()
        var nextDepartureTime = criteria.departureTime
        var firstPage = true

        while (true) {
            val page = executePage(
                criteria = criteria,
                departureTime = nextDepartureTime,
                netFunnelKey = netFunnelKey,
                failOnBackendFailure = firstPage,
            )
            firstPage = false

            if (page.isEmpty()) {
                break
            }

            collected += page

            val lastDepartureTime = page.last().train.departureDateTime.toLocalTime()
            if (criteria.timeLimit != null && lastDepartureTime > criteria.timeLimit) {
                break
            }

            nextDepartureTime = lastDepartureTime.plusSeconds(1)
        }

        val filteredRecords = collected.asSequence()
            .filter(SearchTrainRecord::isSrt)
            .filter { !criteria.availableOnly || it.hasAvailableSeat() }
            .filter { record ->
                criteria.timeLimit == null || !record.train.departureDateTime.toLocalTime().isAfter(criteria.timeLimit)
            }
            .toList()

        trainRegistry.remember(filteredRecords.map(SearchTrainRecord::resolvedTrain))
        return filteredRecords.map(SearchTrainRecord::train)
    }

    private fun executePage(
        criteria: ResolvedSearchCriteria,
        departureTime: LocalTime,
        netFunnelKey: String,
        failOnBackendFailure: Boolean,
    ): List<SearchTrainRecord> {
        val response = transportProvider().execute(
            SrtTransportRequest(
                path = SEARCH_SCHEDULE_PATH,
                formParameters = mapOf(
                    "chtnDvCd" to "1",
                    "arriveTime" to "N",
                    "seatAttCd" to "015",
                    "psgNum" to "1",
                    "trnGpCd" to "109",
                    "stlbTrnClsfCd" to TRAIN_TYPE_ALL,
                    "dptDt" to criteria.departureDate.format(DATE_FORMATTER),
                    "dptTm" to departureTime.format(TIME_FORMATTER),
                    "arvRsStnCd" to criteria.arrivalStation.code,
                    "dptRsStnCd" to criteria.departureStation.code,
                    "netfunnelKey" to netFunnelKey,
                ),
            ),
        )

        val envelope = if (failOnBackendFailure) {
            responseDecoder.requireSuccess(response.body)
        } else {
            val decoded = responseDecoder.decode(response.body)
            if (!decoded.status.isSuccess) {
                return emptyList()
            }
            decoded
        }

        val rows = envelope.payload.outDataSets?.dsOutput1 ?: throw SrtProtocolFailure(
            "Missing dsOutput1 search results in SRT payload",
        )

        return rows.map(::toSearchTrainRecord)
    }

    private fun toSearchTrainRecord(row: JsonObject): SearchTrainRecord {
        val trainCode = row.string("stlbTrnClsfCd")
        val generalSeatState = row.string("gnrmRsvPsbStr")
        val specialSeatState = row.string("sprmRsvPsbStr")
        val waitlistCode = row.string("rsvWaitPsbCd")
        val departureStationCode = row.string("dptRsStnCd")
        val arrivalStationCode = row.string("arvRsStnCd")

        val train = Train(
            trainNumber = row.string("trnNo"),
            departureStation = StationRegistry.stationForCode(
                code = departureStationCode,
                fallbackName = row.stringOrNull("dptRsStnNm"),
            ),
            arrivalStation = StationRegistry.stationForCode(
                code = arrivalStationCode,
                fallbackName = row.stringOrNull("arvRsStnNm"),
            ),
            departureDateTime = LocalDateTime.of(
                LocalDate.parse(row.string("dptDt"), DATE_FORMATTER),
                LocalTime.parse(row.string("dptTm"), TIME_FORMATTER),
            ),
            arrivalDateTime = LocalDateTime.of(
                LocalDate.parse(row.string("arvDt"), DATE_FORMATTER),
                LocalTime.parse(row.string("arvTm"), TIME_FORMATTER),
            ),
            generalSeatsAvailable = AVAILABLE_SEAT_MARKER in generalSeatState,
            specialSeatsAvailable = AVAILABLE_SEAT_MARKER in specialSeatState,
            waitlistAvailable = WAITLIST_AVAILABLE_MARKER in waitlistCode,
        )
        train.validate()

        return SearchTrainRecord(
            train = train,
            resolvedTrain = SrtResolvedTrain(
                train = train,
                trainCode = trainCode,
                departureStationCode = departureStationCode,
                arrivalStationCode = arrivalStationCode,
                departureStationRunOrder = row.string("dptStnRunOrdr"),
                arrivalStationRunOrder = row.string("arvStnRunOrdr"),
                departureStationConstitutionOrder = row.string("dptStnConsOrdr"),
                arrivalStationConstitutionOrder = row.string("arvStnConsOrdr"),
                generalSeatsAvailable = train.generalSeatsAvailable,
                specialSeatsAvailable = train.specialSeatsAvailable,
                waitlistAvailable = train.waitlistAvailable,
            ),
        )
    }

    private fun JsonObject.string(name: String): String =
        getValue(name).jsonPrimitive.content

    private fun JsonObject.stringOrNull(name: String): String? =
        get(name)?.jsonPrimitive?.contentOrNull

    private companion object {
        private const val SEARCH_SCHEDULE_PATH: String = "/ara/selectListAra10007_n.do"
        private const val INVALID_NETFUNNEL_KEY: String = "NET000001"
        private const val TRAIN_TYPE_SRT: String = "17"
        private const val TRAIN_TYPE_ALL: String = "05"
        private const val AVAILABLE_SEAT_MARKER: String = "예약가능"
        private const val WAITLIST_AVAILABLE_MARKER: String = "9"

        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmmss")
    }

    private data class ResolvedSearchCriteria(
        val departureStation: ResolvedStation,
        val arrivalStation: ResolvedStation,
        val departureDate: LocalDate,
        val departureTime: LocalTime,
        val timeLimit: LocalTime?,
        val availableOnly: Boolean,
    ) {
        companion object {
            fun from(request: SearchRequest): ResolvedSearchCriteria = ResolvedSearchCriteria(
                departureStation = StationRegistry.resolve(request.departureStation, "departureStation"),
                arrivalStation = StationRegistry.resolve(request.arrivalStation, "arrivalStation"),
                departureDate = request.departureDate,
                departureTime = request.departureTime,
                timeLimit = request.timeLimit,
                availableOnly = request.availableOnly,
            )
        }
    }

    private data class SearchTrainRecord(
        val train: Train,
        val resolvedTrain: SrtResolvedTrain,
    ) {
        fun isSrt(): Boolean = resolvedTrain.trainCode == TRAIN_TYPE_SRT

        fun hasAvailableSeat(): Boolean = train.generalSeatsAvailable || train.specialSeatsAvailable
    }
}
