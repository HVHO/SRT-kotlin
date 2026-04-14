package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.payment.SrtPaymentTransportRequest
import io.github.hvho1119.srt.internal.transport.SrtTransportResponse
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalSrtPaymentApi::class)
class PaymentTest {
    @Test
    fun `payWithCard preserves python style payload and returns true on success`() {
        val reservation = sampleReservation()
        val payment = samplePaymentRequest()
        val fixture = reservationClientOnDate(
            LocalDate.of(2026, 4, 9),
            loginSuccessTransportResponse(),
            paymentTransportResponse("fixtures/python/mock_responses/pay_with_card_success.json"),
        )

        fixture.client.login("010-1234-1234", "password")

        assertTrue(fixture.client.payWithCard(reservation, payment))

        val request = fixture.transport.executedRequests.last()
        assertEquals("/ata/selectListAta09036_n.do", request.path)
        assertEquals("20260409", request.formParameters["stlDmnDt"])
        assertTrue(request.formParameters["mbCrdNo"] == "1234123412")
        assertEquals("1", request.formParameters["stlMnsSqno1"])
        assertEquals("1", request.formParameters["ststlGridcnt"])
        assertEquals(reservation.totalPrice.toString(), request.formParameters["totNewStlAmt"])
        assertEquals(payment.cardType, request.formParameters["athnDvCd1"])
        assertTrue(request.formParameters["vanPwd1"] == payment.passwordFragment)
        assertTrue(request.formParameters["crdVlidTrm1"] == payment.expiry)
        assertEquals("02", request.formParameters["stlMnsCd1"])
        assertEquals("0", request.formParameters["rsvChgTno"])
        assertEquals("0", request.formParameters["chgMcs"])
        assertEquals(payment.installment.toString(), request.formParameters["ismtMnthNum1"])
        assertEquals("3102", request.formParameters["ctlDvCd"])
        assertEquals("korail", request.formParameters["cgPsId"])
        assertEquals(reservation.reservationId, request.formParameters["pnrNo"])
        assertEquals(reservation.passengerCount.toString(), request.formParameters["totPrnb"])
        assertEquals(reservation.totalPrice.toString(), request.formParameters["mnsStlAmt1"])
        assertEquals("@", request.formParameters["crdInpWayCd1"])
        assertTrue(request.formParameters["athnVal1"] == payment.validationNumber)
        assertTrue(request.formParameters["stlCrCrdNo1"] == payment.cardNumber)
        assertEquals("1", request.formParameters["jrnyCnt"])
        assertEquals("3102", request.formParameters["strJobId"])
        assertEquals("1", request.formParameters["inrecmnsGridcnt"])
        assertEquals(reservation.train.departureDateTime.toLocalTime().format(TIME_FORMATTER), request.formParameters["dptTm"])
        assertEquals(reservation.train.arrivalDateTime.toLocalTime().format(TIME_FORMATTER), request.formParameters["arvTm"])
        assertEquals("000000", request.formParameters["dptStnConsOrdr2"])
        assertEquals("000000", request.formParameters["arvStnConsOrdr2"])
        assertEquals("300", request.formParameters["trnGpCd"])
        assertEquals("-", request.formParameters["pageNo"])
        assertEquals("-", request.formParameters["rowCnt"])
        assertEquals("", request.formParameters["pageUrl"])
    }

    @Test
    fun `payWithCard maps backend payment failures into operation exceptions with preserved messages`() {
        val failureCases = listOf(
            "fixtures/python/mock_responses/pay_with_card_fail_bad_request.json" to "% 입력이 잘못되었습니다.",
            "fixtures/python/mock_responses/pay_with_card_fail_over_limit.json" to "사용한도초과",
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_card_number.json" to "카드번호오류",
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_auth_number.json" to "주민번호 또는 사업자번호 오류입니다.",
            "fixtures/python/mock_responses/pay_with_card_fail_card_password.json" to "비밀번호오류<br><br>사용하신 각 신용카드사의 고객센터로 문의 바랍니다.",
        )

        failureCases.forEach { (fixturePath, expectedMessage) ->
            val fixture = reservationClient(
                loginSuccessTransportResponse(),
                paymentTransportResponse(fixturePath),
            )

            fixture.client.login("010-1234-1234", "password")

            val failure = assertThrows(SrtOperationException::class.java) {
                fixture.client.payWithCard(sampleReservation(), samplePaymentRequest())
            }

            assertEquals(expectedMessage, failure.message)
            assertTrue(failure.cause is SrtBackendFailure)
        }
    }

    @Test
    fun `payWithCard rejects logged out calls before network work`() {
        val fixture = reservationClient()

        assertThrows(SrtNotLoggedInException::class.java) {
            fixture.client.payWithCard(sampleReservation(), samplePaymentRequest())
        }

        assertTrue(fixture.transport.executedRequests.isEmpty())
    }

    @Test
    fun `payWithCard fails clearly when login state has no membership number`() {
        val fixture = reservationClient(
            loginSuccessWithoutMembershipTransportResponse(),
            paymentTransportResponse("fixtures/python/mock_responses/pay_with_card_success.json"),
        )

        fixture.client.login("010-1234-1234", "password")

        val failure = assertThrows(SrtOperationException::class.java) {
            fixture.client.payWithCard(sampleReservation(), samplePaymentRequest())
        }

        assertEquals("Card payment requires a stored membership number from login", failure.message)
        assertEquals(listOf("/apb/selectListApb01080_n.do"), fixture.transport.executedRequests.map { request -> request.path })
    }

    @Test
    fun `payment debug output redacts all sensitive values`() {
        val payment = samplePaymentRequest()
        val transportRequest = SrtPaymentTransportRequest.from(
            reservation = sampleReservation(),
            payment = payment,
            membershipNumber = "9988776655",
            settlementDate = LocalDate.of(2026, 4, 9),
        )

        val redactedPayload = transportRequest.redactedFormParameters()
        val renderedOutputs = listOf(
            payment.toString(),
            transportRequest.toString(),
            redactedPayload.toString(),
        )

        renderedOutputs.forEach { output ->
            assertFalse(output.contains("9988776655"))
            assertFalse(output.contains(payment.cardNumber))
            assertFalse(output.contains(payment.passwordFragment))
            assertFalse(output.contains(payment.validationNumber))
            assertFalse(output.contains(payment.expiry))
        }

        assertEquals("<redacted-membership-number>", redactedPayload["mbCrdNo"])
        assertEquals("<redacted-card-number>", redactedPayload["stlCrCrdNo1"])
        assertEquals("<redacted-card-password>", redactedPayload["vanPwd1"])
        assertEquals("<redacted-validation-number>", redactedPayload["athnVal1"])
        assertEquals("<redacted-expiry>", redactedPayload["crdVlidTrm1"])
    }
}

private fun sampleReservation(): Reservation = Reservation(
    reservationId = "000000000000000",
    train = Train(
        trainNumber = "00301",
        departureStation = Station("수서"),
        arrivalStation = Station("동대구"),
        departureDateTime = LocalDateTime.of(2026, 4, 12, 5, 30),
        arrivalDateTime = LocalDateTime.of(2026, 4, 12, 7, 11),
        generalSeatsAvailable = true,
        specialSeatsAvailable = false,
        waitlistAvailable = false,
    ),
    passengerCount = 1,
    totalPrice = 36_900,
    paymentDeadline = null,
    paid = false,
)

@OptIn(ExperimentalSrtPaymentApi::class)
private fun samplePaymentRequest(): CardPaymentRequest = CardPaymentRequest(
    cardNumber = "9876543210987654",
    passwordFragment = "88",
    validationNumber = "761231",
    expiry = "3512",
    installment = 0,
    cardType = CardPaymentRequest.PERSONAL_CARD_TYPE,
)

private fun paymentTransportResponse(resourcePath: String): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = TestResourceLoader.readText(resourcePath),
    headers = emptyMap(),
)

private fun loginSuccessWithoutMembershipTransportResponse(): SrtTransportResponse = SrtTransportResponse(
    statusCode = 200,
    body = """
        {
          "RTNCD": "Y",
          "MSG": "정상적으로 로그인되었습니다.",
          "userMap": {
            "RTNCD": "Y",
            "MSG": "정상적으로 로그인되었습니다."
          }
        }
    """.trimIndent(),
    headers = emptyMap(),
)

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HHmmss")
