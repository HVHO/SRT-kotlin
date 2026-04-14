package io.github.hvho1119.srt.internal.payment

import io.github.hvho1119.srt.CardPaymentRequest
import io.github.hvho1119.srt.ExperimentalSrtPaymentApi
import io.github.hvho1119.srt.Reservation
import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.protocol.SrtResponseDecoder
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalSrtPaymentApi::class)
internal class SrtPaymentSupport(
    private val transportProvider: () -> SrtTransport,
    private val responseDecoder: SrtResponseDecoder,
    private val settlementDateProvider: () -> LocalDate,
) {
    internal fun payWithCard(
        reservation: Reservation,
        payment: CardPaymentRequest,
        membershipNumber: String?,
    ): Boolean {
        val request = SrtPaymentTransportRequest.from(
            reservation = reservation,
            payment = payment,
            membershipNumber = membershipNumber?.takeUnless(String::isBlank)
                ?: throw SrtBackendFailure(
                    code = null,
                    message = "Card payment requires a stored membership number from login",
                ),
            settlementDate = settlementDateProvider(),
        )
        val response = transportProvider().execute(request.toTransportRequest())
        responseDecoder.requireSuccess(response.body)
        return true
    }
}

@OptIn(ExperimentalSrtPaymentApi::class)
internal class SrtPaymentTransportRequest private constructor(
    private val formParameters: Map<String, String>,
) {
    internal fun toTransportRequest(): SrtTransportRequest = SrtTransportRequest(
        path = PAYMENT_PATH,
        formParameters = formParameters,
    )

    internal fun redactedFormParameters(): Map<String, String> =
        SrtPaymentRedaction.redactFormParameters(formParameters)

    override fun toString(): String =
        "SrtPaymentTransportRequest(path=$PAYMENT_PATH, formParameters=${redactedFormParameters()})"

    internal companion object {
        fun from(
            reservation: Reservation,
            payment: CardPaymentRequest,
            membershipNumber: String,
            settlementDate: LocalDate,
        ): SrtPaymentTransportRequest = SrtPaymentTransportRequest(
            formParameters = buildMap {
                put("stlDmnDt", settlementDate.format(DATE_FORMATTER))
                put("mbCrdNo", membershipNumber)
                put("stlMnsSqno1", "1")
                put("ststlGridcnt", "1")
                put("totNewStlAmt", reservation.totalPrice.toString())
                put("athnDvCd1", payment.cardType)
                put("vanPwd1", payment.passwordFragment)
                put("crdVlidTrm1", payment.expiry)
                put("stlMnsCd1", "02")
                put("rsvChgTno", "0")
                put("chgMcs", "0")
                put("ismtMnthNum1", payment.installment.toString())
                put("ctlDvCd", "3102")
                put("cgPsId", "korail")
                put("pnrNo", reservation.reservationId)
                put("totPrnb", reservation.passengerCount.toString())
                put("mnsStlAmt1", reservation.totalPrice.toString())
                put("crdInpWayCd1", "@")
                put("athnVal1", payment.validationNumber)
                put("stlCrCrdNo1", payment.cardNumber)
                put("jrnyCnt", "1")
                put("strJobId", "3102")
                put("inrecmnsGridcnt", "1")
                put("dptTm", reservation.train.departureDateTime.toLocalTime().format(TIME_FORMATTER))
                put("arvTm", reservation.train.arrivalDateTime.toLocalTime().format(TIME_FORMATTER))
                put("dptStnConsOrdr2", "000000")
                put("arvStnConsOrdr2", "000000")
                put("trnGpCd", "300")
                put("pageNo", "-")
                put("rowCnt", "-")
                put("pageUrl", "")
            },
        )
    }
}

internal object SrtPaymentRedaction {
    internal fun redactFormParameters(formParameters: Map<String, String>): Map<String, String> =
        formParameters.mapValues { (key, value) -> redactDebugValue(key, value) }

    internal fun redactDebugValue(key: String, value: String): String = when (key) {
        "mbCrdNo", "membershipNumber" -> "<redacted-membership-number>"
        "stlCrCrdNo1", "cardNumber" -> "<redacted-card-number>"
        "vanPwd1", "passwordFragment" -> "<redacted-card-password>"
        "athnVal1", "validationNumber" -> "<redacted-validation-number>"
        "crdVlidTrm1", "expiry" -> "<redacted-expiry>"
        else -> value
    }
}

private const val PAYMENT_PATH: String = "/ata/selectListAta09036_n.do"

private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmmss")
