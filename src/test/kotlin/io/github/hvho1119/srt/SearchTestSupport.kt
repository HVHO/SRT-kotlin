package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.client.SrtClientRuntime
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelConfig
import io.github.hvho1119.srt.internal.search.StationRegistry
import io.github.hvho1119.srt.internal.transport.SrtTransportFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.github.hvho1119.srt.internal.transport.SrtTransportResponse
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal data class SearchClientFixture(
    val client: SrtClient,
    val runtime: SrtClientRuntime,
    val transport: ScriptedSrtTransport,
)

internal fun searchClient(vararg steps: Any): SearchClientFixture {
    val timeSource = FakeNetFunnelTimeSource()
    val sleeper = RecordingNetFunnelSleeper(timeSource)
    val transport = ScriptedSrtTransport(steps = steps.toList())
    val runtime = SrtClientRuntime(
        transportFactory = SrtTransportFactory { transport },
        timeSource = timeSource,
        sleeper = sleeper,
        netFunnelConfig = NetFunnelConfig(
            cacheTtlMillis = 50_000L,
            waitTimeoutMillis = 5_000L,
            maxPollAttempts = 5,
        ),
    )
    return SearchClientFixture(
        client = SrtClient(runtime),
        runtime = runtime,
        transport = transport,
    )
}

internal fun SearchClientFixture.primeCachedNetFunnelKey() {
    runtime.netFunnelCoordinator.acquireKey()
}

internal fun searchRow(
    train: Train,
    generalSeatState: String,
    specialSeatState: String,
    waitlistCode: String,
    trainCode: String = SRT_TRAIN_CODE,
): SearchResponseTrainRow = SearchResponseTrainRow(
    trainCode = trainCode,
    trainNumber = train.trainNumber,
    departureDateTime = train.departureDateTime,
    arrivalDateTime = train.arrivalDateTime,
    departureStationCode = StationRegistry.resolve(train.departureStation, "departureStation").code,
    arrivalStationCode = StationRegistry.resolve(train.arrivalStation, "arrivalStation").code,
    generalSeatState = generalSeatState,
    specialSeatState = specialSeatState,
    waitlistCode = waitlistCode,
)

internal fun searchTransportResponse(vararg rows: SearchResponseTrainRow): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = buildString {
        append("{" )
        append("\"outDataSets\":{")
        append("\"dsOutput0\":[{")
        append("\"strResult\":\"SUCC\",")
        append("\"msgCd\":\"IRT000000\",")
        append("\"msgTxt\":\"정상 처리되었습니다.\"")
        append("}],")
        append("\"dsOutput1\":[")
        append(rows.joinToString(separator = ",") { row -> row.toJson() })
        append("]}")
        append("}")
    },
    headers = emptyMap(),
)

internal fun searchFailureTransportResponse(
    code: String,
    message: String,
): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = """{"resultMap":[{"strResult":"FAIL","msgCd":${jsonString(code)},"msgTxt":${jsonString(message)}}]}""",
    headers = emptyMap(),
)

internal fun ScriptedSrtTransport.searchRequests(): List<SrtTransportRequest> =
    executedRequests.filter { request ->
        request.path == SEARCH_SCHEDULE_PATH
    }

internal fun ScriptedSrtTransport.netFunnelOpcodes(): List<String> =
    executedRequests.mapNotNull { request ->
        request.queryParameters["opcode"]
    }

internal data class SearchResponseTrainRow(
    val trainCode: String,
    val trainNumber: String,
    val departureDateTime: LocalDateTime,
    val arrivalDateTime: LocalDateTime,
    val departureStationCode: String,
    val arrivalStationCode: String,
    val generalSeatState: String,
    val specialSeatState: String,
    val waitlistCode: String,
) {
    fun toJson(): String = buildString {
        append("{")
        append("\"stlbTrnClsfCd\":${jsonString(trainCode)},")
        append("\"trnNo\":${jsonString(trainNumber)},")
        append("\"dptDt\":${jsonString(departureDateTime.toLocalDate().format(DATE_FORMATTER))},")
        append("\"dptTm\":${jsonString(departureDateTime.toLocalTime().format(TIME_FORMATTER))},")
        append("\"dptRsStnCd\":${jsonString(departureStationCode)},")
        append("\"arvDt\":${jsonString(arrivalDateTime.toLocalDate().format(DATE_FORMATTER))},")
        append("\"arvTm\":${jsonString(arrivalDateTime.toLocalTime().format(TIME_FORMATTER))},")
        append("\"arvRsStnCd\":${jsonString(arrivalStationCode)},")
        append("\"gnrmRsvPsbStr\":${jsonString(generalSeatState)},")
        append("\"sprmRsvPsbStr\":${jsonString(specialSeatState)},")
        append("\"rsvWaitPsbCd\":${jsonString(waitlistCode)},")
        append("\"arvStnRunOrdr\":\"000000\",")
        append("\"arvStnConsOrdr\":\"000000\",")
        append("\"dptStnRunOrdr\":\"000000\",")
        append("\"dptStnConsOrdr\":\"000000\"")
        append("}")
    }
}

private fun jsonString(value: String): String = buildString {
    append('"')
    value.forEach { character ->
        when (character) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            else -> append(character)
        }
    }
    append('"')
}

private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmmss")

internal const val SEARCH_SCHEDULE_PATH: String = "/ara/selectListAra10007_n.do"
internal const val SRT_TRAIN_CODE: String = "17"
