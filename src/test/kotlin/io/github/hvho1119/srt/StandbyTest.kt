package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StandbyTest {
    @Test
    fun `standby reserve hydrates reservation and serializes standby payload`() {
        val standbyFixture = FixtureHarness.loadStandbyFixture("fixtures/canonical/standby/standby_reserve_success.json")
        val searchFixture = FixtureHarness.loadSearchFixture(standbyFixture.searchFixturePath)
        val fixture = reservationClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                *searchFixture.trains.map { record ->
                    searchRow(
                        train = record.train,
                        generalSeatState = record.generalSeatState,
                        specialSeatState = record.specialSeatState,
                        waitlistCode = record.waitlistCode,
                    )
                }.toTypedArray(),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
            loginSuccessTransportResponse(),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            reserveSuccessTransportResponse(standbyFixture.reservation.reservationId),
            reservationsTransportResponse(standbyFixture.reservation),
        )

        val searchedTrain = fixture.client.search(searchFixture.request).single()
        fixture.client.login("010-1234-1234", "password")

        val reservation = fixture.client.reserveStandby(
            request = standbyFixture.request.copy(train = searchedTrain),
            mobilePhone = standbyFixture.mobilePhone,
        )

        assertEquals(standbyFixture.reservation, reservation)

        val reserveRequest = fixture.transport.executedRequests.first { request -> request.path == "/arc/selectListArc05013_n.do" }
        assertEquals("1102", reserveRequest.formParameters["jobId"])
        assertEquals(standbyFixture.mobilePhone, reserveRequest.formParameters["mblPhone"])
        assertEquals("0551", reserveRequest.formParameters["dptRsStnCd1"])
        assertEquals("0010", reserveRequest.formParameters["arvRsStnCd1"])
        assertEquals("2", reserveRequest.formParameters["psrmClCd1"])
        assertFalse(reserveRequest.formParameters.containsKey("reserveType"))
    }

    @Test
    fun `standby option settings serialize sms and class change flags`() {
        val standbyOption = FixtureHarness.loadStandbyOptionFixture(
            "fixtures/canonical/standby/standby_option_success_wait0000001.json",
        )
        val fixture = reservationClient(
            loginSuccessTransportResponse(),
            emptySuccessTransportResponse(),
            emptySuccessTransportResponse(),
        )

        fixture.client.login("010-1234-1234", "password")

        val accepted = fixture.client.updateStandbyOptions(
            reservationId = standbyOption.reservationId,
            agreeSms = standbyOption.agreeSms,
            agreeClassChange = standbyOption.agreeClassChange,
            telNo = standbyOption.telNo,
        )
        val declined = fixture.client.updateStandbyOptions(
            reservationId = standbyOption.reservationId,
            agreeSms = false,
            agreeClassChange = false,
            telNo = standbyOption.telNo,
        )

        assertTrue(accepted)
        assertTrue(declined)

        val optionRequests = fixture.transport.executedRequests.filter { request ->
            request.path == "/ata/selectListAta01135_n.do"
        }
        assertEquals("Y", optionRequests[0].formParameters["smsSndFlg"])
        assertEquals("Y", optionRequests[0].formParameters["psrmClChgFlg"])
        assertEquals(standbyOption.telNo, optionRequests[0].formParameters["telNo"])
        assertEquals("N", optionRequests[1].formParameters["smsSndFlg"])
        assertEquals("N", optionRequests[1].formParameters["psrmClChgFlg"])
        assertEquals("", optionRequests[1].formParameters["telNo"])
    }

    @Test
    fun `standby reserve maps internal NetFunnel failures to the public typed exception`() {
        val standbyFixture = FixtureHarness.loadStandbyFixture("fixtures/canonical/standby/standby_reserve_success.json")
        val searchFixture = FixtureHarness.loadSearchFixture(standbyFixture.searchFixturePath)
        val fixture = reservationClient(
            netFunnelTransportResponse(
                opcode = "5101",
                nextCode = "5002",
                status = "200",
                key = "search-key",
                nwait = 0,
                ttl = 0,
            ),
            netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            searchTransportResponse(
                *searchFixture.trains.map { record ->
                    searchRow(
                        train = record.train,
                        generalSeatState = record.generalSeatState,
                        specialSeatState = record.specialSeatState,
                        waitlistCode = record.waitlistCode,
                    )
                }.toTypedArray(),
            ),
            searchFailureTransportResponse(code = "NODATA", message = "조회 결과가 없습니다."),
            loginSuccessTransportResponse(),
            io.github.hvho1119.srt.internal.SrtTimeoutFailure(
                request = io.github.hvho1119.srt.internal.transport.SrtTransportRequest(
                    path = "https://nf.letskorail.com/ts.wseq",
                    method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET,
                ),
                cause = RuntimeException("timed out"),
            ),
        )

        val searchedTrain = fixture.client.search(searchFixture.request).single()
        fixture.client.login("010-1234-1234", "password")

        val failure = assertThrows(SrtNetFunnelException::class.java) {
            fixture.client.reserveStandby(
                request = standbyFixture.request.copy(train = searchedTrain),
                mobilePhone = standbyFixture.mobilePhone,
            )
        }

        assertTrue(failure.message!!.contains("NetFunnel"))
    }

    private fun emptySuccessTransportResponse(): io.github.hvho1119.srt.internal.transport.SrtTransportResponse =
        io.github.hvho1119.srt.internal.transport.SrtTransportResponse(
            statusCode = 200,
            body = "",
            headers = emptyMap(),
        )
}
