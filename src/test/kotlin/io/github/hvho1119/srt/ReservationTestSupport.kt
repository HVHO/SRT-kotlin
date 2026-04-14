package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.client.SrtClientRuntime
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelConfig
import io.github.hvho1119.srt.internal.search.StationRegistry
import io.github.hvho1119.srt.internal.transport.SrtTransportFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportResponse
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class ReservationClientFixture(
    val client: SrtClient,
    val runtime: SrtClientRuntime,
    val transport: ScriptedSrtTransport,
)

internal fun reservationClient(vararg steps: Any): ReservationClientFixture {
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
    return ReservationClientFixture(
        client = SrtClient(runtime),
        runtime = runtime,
        transport = transport,
    )
}

internal fun reservationClientOnDate(paymentDate: LocalDate, vararg steps: Any): ReservationClientFixture {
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
        paymentDateProvider = { paymentDate },
    )
    return ReservationClientFixture(
        client = SrtClient(runtime),
        runtime = runtime,
        transport = transport,
    )
}

internal fun loginSuccessTransportResponse(): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = TestResourceLoader.readText("fixtures/python/mock_responses/login_success.json"),
    headers = emptyMap(),
)

internal fun reserveSuccessTransportResponse(reservationId: String): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = buildString {
        append("{")
        append("\"resultMap\":[{")
        append("\"strResult\":\"SUCC\",")
        append("\"msgCd\":\"IRS000000\",")
        append("\"msgTxt\":\"정상 처리되었습니다.\"")
        append("}],")
        append("\"reservListMap\":[{")
        append("\"pnrNo\":${jsonString(reservationId)}")
        append("}]")
        append("}")
    },
    headers = emptyMap(),
)

internal fun reservationsTransportResponse(vararg reservations: Reservation): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = buildString {
        append("{")
        append("\"resultMap\":[{")
        append("\"strResult\":\"SUCC\",")
        append("\"msgCd\":\"IRT000000\",")
        append("\"msgTxt\":\"정상 처리되었습니다.\"")
        append("}],")
        append("\"trainListMap\":[")
        append(reservations.joinToString(separator = ",") { reservation -> trainRowJson(reservation) })
        append("],")
        append("\"payListMap\":[")
        append(reservations.joinToString(separator = ",") { reservation -> payRowJson(reservation) })
        append("]")
        append("}")
    },
    headers = emptyMap(),
)

private fun trainRowJson(reservation: Reservation): String = buildString {
    append("{")
    append("\"pnrNo\":${jsonString(reservation.reservationId)},")
    append("\"rcvdAmt\":${jsonString(reservation.totalPrice.toString())},")
    append("\"tkSpecNum\":${jsonString(reservation.passengerCount.toString())}")
    append("}")
}

private fun payRowJson(reservation: Reservation): String {
    val departureStationCode = StationRegistry.resolve(reservation.train.departureStation, "departureStation").code
    val arrivalStationCode = StationRegistry.resolve(reservation.train.arrivalStation, "arrivalStation").code
    val paymentDeadline = reservation.paymentDeadline
    return buildString {
        append("{")
        append("\"stlbTrnClsfCd\":\"17\",")
        append("\"trnNo\":${jsonString(reservation.train.trainNumber)},")
        append("\"dptDt\":${jsonString(reservation.train.departureDateTime.toLocalDate().format(DATE_FORMATTER))},")
        append("\"dptTm\":${jsonString(reservation.train.departureDateTime.toLocalTime().format(TIME_FORMATTER))},")
        append("\"arvDt\":${jsonString(reservation.train.arrivalDateTime.toLocalDate().format(DATE_FORMATTER))},")
        append("\"arvTm\":${jsonString(reservation.train.arrivalDateTime.toLocalTime().format(TIME_FORMATTER))},")
        append("\"dptRsStnCd\":${jsonString(departureStationCode)},")
        append("\"dptRsStnCdNm\":${jsonString(reservation.train.departureStation.name)},")
        append("\"arvRsStnCd\":${jsonString(arrivalStationCode)},")
        append("\"arvRsStnCdNm\":${jsonString(reservation.train.arrivalStation.name)},")
        append("\"gnrmRsvPsbStr\":${jsonString(if (reservation.train.generalSeatsAvailable) "예약가능" else "매진")},")
        append("\"sprmRsvPsbStr\":${jsonString(if (reservation.train.specialSeatsAvailable) "예약가능" else "매진")},")
        append("\"rsvWaitPsbCd\":${jsonString(if (reservation.train.waitlistAvailable) "9" else "0")},")
        if (paymentDeadline != null) {
            append("\"iseLmtDt\":${jsonString(paymentDeadline.toLocalDate().format(DATE_FORMATTER))},")
            append("\"iseLmtTm\":${jsonString(paymentDeadline.toLocalTime().format(TIME_FORMATTER))},")
        }
        append("\"stlFlg\":${jsonString(if (reservation.paid) "Y" else "N")}")
        append("}")
    }
}

internal fun ticketInfoTransportResponse(reservationId: String, vararg tickets: Ticket): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = buildString {
        append("{")
        append("\"resultMap\":[{")
        append("\"strResult\":\"SUCC\",")
        append("\"msgCd\":\"IRT000000\",")
        append("\"msgTxt\":\"정상 처리되었습니다.\"")
        append("}],")
        append("\"trainListMap\":[")
        append(tickets.joinToString(separator = ",") { ticket -> ticketRowJson(reservationId, ticket) })
        append("]")
        append("}")
    },
    headers = emptyMap(),
)

internal fun cancelTransportResponse(
    messageCode: String,
    message: String,
): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = buildString {
        append("{")
        append("\"resultMap\":[{")
        append("\"strResult\":\"SUCC\",")
        append("\"msgCd\":${jsonString(messageCode)},")
        append("\"msgTxt\":${jsonString(message)}")
        append("}]")
        append("}")
    },
    headers = emptyMap(),
)

private fun ticketRowJson(reservationId: String, ticket: Ticket): String = buildString {
    append("{")
    append("\"pnrNo\":${jsonString(reservationId)},")
    append("\"scarNo\":${jsonString(ticket.carNumber.orEmpty())},")
    append("\"seatNo\":${jsonString(ticket.seatNumber.orEmpty())},")
    append("\"psrmClCd\":\"1\",")
    append("\"psgTpCd\":${jsonString(ticket.passenger.type.backendCode)},")
    append("\"rcvdAmt\":${jsonString(ticket.price.toString())},")
    append("\"stdrPrc\":${jsonString(ticket.price.toString())},")
    append("\"dcntPrc\":${jsonString(ticket.discount.toString())}")
    append("}")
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
