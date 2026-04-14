package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

class SrtMockFixtureTest {
    @Test
    fun phoneLoginFixtureUsesPythonMode3AndHyphenStripping() {
        val success = FixtureHarness.loadLoginFixture("fixtures/python/mock_responses/login_success.json")
        val wrongPassword = FixtureHarness.loadLoginFixture("fixtures/python/mock_responses/login_fail_password.json")
        val unknownUser = FixtureHarness.loadLoginFixture("fixtures/python/mock_responses/login_fail_no_user.json")

        assertEquals(LoginMode.PHONE_NUMBER, FixtureHarness.classifyLoginIdentifier("010-1234-1234"))
        assertEquals("3", success.loginModeCode)
        assertEquals("3", success.loginIdIndex)
        assertEquals("01012341234", success.searchValue)
        assertEquals("01012341234", success.loginIdValue)
        assertEquals("1234123412", success.membershipNumber)
        assertEquals("정상적으로 로그인되었습니다.", success.message)

        assertEquals("N", wrongPassword.returnCode)
        assertEquals("비밀번호 오류입니다.", wrongPassword.message)
        assertEquals("존재하지않는 회원입니다.", unknownUser.message)
    }

    @Test
    fun syntheticLoginFixturesCoverEmailAndMembershipModes() {
        val email = FixtureHarness.loadLoginFixture("fixtures/canonical/auth/login_success_email.json")
        val membership = FixtureHarness.loadLoginFixture("fixtures/canonical/auth/login_success_membership_id.json")

        assertEquals(LoginMode.EMAIL, FixtureHarness.classifyLoginIdentifier("hong@example.com"))
        assertEquals(LoginMode.MEMBERSHIP_ID, FixtureHarness.classifyLoginIdentifier("MEMBER00001"))

        assertEquals("2", email.loginModeCode)
        assertEquals("2", email.loginIdIndex)
        assertEquals("hong@example.com", email.searchValue)
        assertEquals("hong@example.com", email.loginIdValue)

        assertEquals("1", membership.loginModeCode)
        assertEquals("1", membership.loginIdIndex)
        assertEquals("MEMBER00001", membership.searchValue)
        assertEquals("MEMBER00001", membership.customerNumber)
    }

    @Test
    fun logoutFixtureClearsIdentityFields() {
        val logout = FixtureHarness.loadLoginFixture("fixtures/python/mock_responses/logout_success.json")

        assertEquals(null, logout.mobilePhone)
        assertEquals(null, logout.message)
        assertEquals(null, logout.loginModeCode)
    }

    @Test
    fun paymentFixturesPreservePythonCodesAndMessages() {
        val success = FixtureHarness.loadPaymentResult("fixtures/python/mock_responses/pay_with_card_success.json")
        val failures = mapOf(
            "fixtures/python/mock_responses/pay_with_card_fail_bad_request.json" to ("WZZ000001" to "% 입력이 잘못되었습니다."),
            "fixtures/python/mock_responses/pay_with_card_fail_cant_installment.json" to ("WRTV07574" to "할부불가카드"),
            "fixtures/python/mock_responses/pay_with_card_fail_card_password.json" to ("WRTV06003" to "비밀번호오류<br><br>사용하신 각 신용카드사의 고객센터로 문의 바랍니다."),
            "fixtures/python/mock_responses/pay_with_card_fail_expired_card.json" to ("WRTV08314" to "유효기간경과카드"),
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_auth_number.json" to ("WRTV06006" to "주민번호 또는 사업자번호 오류입니다."),
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_card_number.json" to ("WRTV08037" to "카드번호오류"),
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_expiration_date.json" to ("WRTV08315" to "유효기간을 잘못입력하셨습니다."),
            "fixtures/python/mock_responses/pay_with_card_fail_invalid_reservation.json" to ("WRT200178" to "취소된 여정이므로 발매할 수 없습니다.<br>비회원은 다시 예약하셔야합니다."),
            "fixtures/python/mock_responses/pay_with_card_fail_over_limit.json" to ("WRTV08326" to "사용한도초과"),
            "fixtures/python/mock_responses/pay_with_card_fail_suspension_card.json" to ("WRTV08324" to "거래정지카드"),
        )

        assertTrue(success.success)
        assertEquals("IRT000000", success.messageCode)
        assertEquals("정상발매처리,정상발권처리", success.message)
        assertEquals(36_900L, success.totalPrice)
        assertEquals("10A", success.ticketSeatNumber)
        assertEquals("일반실", success.seatClassName)
        assertEquals("어른", success.passengerTypeName)

        failures.forEach { (path, expected) ->
            val result = FixtureHarness.loadPaymentResult(path)
            assertFalse(result.success)
            assertEquals(expected.first, result.messageCode)
            assertEquals(expected.second, result.message)
        }
    }

    @Test
    fun searchAndReservationFixturesStayCrossLinked() {
        val search = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_busan.json")
        val reservation = FixtureHarness.loadReservationFixture("fixtures/canonical/reserve/reserve_general_success.json")
        val cancel = FixtureHarness.loadCancelFixture(reservation.cancelFixturePath)

        assertEquals(Station("수서"), search.request.departureStation)
        assertEquals(Station("부산"), search.request.arrivalStation)
        assertEquals(LocalDate.of(2026, 4, 12), search.request.departureDate)
        assertEquals(LocalTime.MIDNIGHT, search.request.departureTime)
        assertEquals(LocalTime.NOON, search.request.timeLimit)
        assertFalse(search.request.availableOnly)
        assertEquals(2, search.trains.size)

        val selected = search.trains.first { it.train.trainNumber == search.selectedTrainNumber }
        assertTrue(selected.train.generalSeatsAvailable)
        assertFalse(selected.train.specialSeatsAvailable)
        assertTrue(selected.train.waitlistAvailable)
        assertTrue(selected.generalSeatState.contains("예약가능"))
        assertEquals("9", selected.waitlistCode)

        assertEquals(search.selectedTrainNumber, reservation.selectedTrainNumber)
        assertEquals(selected.train, reservation.request.train)
        assertEquals(SeatPreference.GENERAL_FIRST, reservation.request.seatPreference)
        assertEquals(1, reservation.request.passengers.single().count)
        assertEquals(PassengerType.ADULT, reservation.request.passengers.single().type)
        assertEquals("PNR0000001", reservation.reservation.reservationId)
        assertEquals(52_300L, reservation.reservation.totalPrice)
        assertFalse(reservation.reservation.paid)

        assertTrue(cancel.cancelled)
        assertEquals(reservation.reservation.reservationId, cancel.reservationId)
        assertEquals("fixtures/canonical/reserve/reserve_general_success.json", cancel.sourceReservationFixture)
    }

    @Test
    fun reservationsAndTicketFixturesStayLinked() {
        val reservations = FixtureHarness.loadReservationsFixture("fixtures/canonical/reservations/list_reservations_mixed.json")
        val firstTickets = FixtureHarness.loadTicketFixture("fixtures/canonical/tickets/ticket_detail_pnr0000001.json")
        val secondTickets = FixtureHarness.loadTicketFixture("fixtures/canonical/tickets/ticket_detail_pnr0000002.json")

        assertEquals(2, reservations.reservations.size)
        assertEquals(listOf(false, true), reservations.reservations.map { it.reservation.paid })
        assertEquals(
            setOf("fixtures/canonical/tickets/ticket_detail_pnr0000001.json", "fixtures/canonical/tickets/ticket_detail_pnr0000002.json"),
            reservations.reservations.map { it.ticketFixturePath }.toSet(),
        )

        assertEquals("PNR0000001", firstTickets.reservationId)
        assertEquals(1, firstTickets.tickets.size)
        assertEquals("10A", firstTickets.tickets.single().seatNumber)
        assertEquals(52_300L, firstTickets.tickets.single().price)
        assertEquals(600L, firstTickets.tickets.single().discount)

        assertEquals("PNR0000002", secondTickets.reservationId)
        assertEquals(2, secondTickets.tickets.size)
        assertEquals(setOf("8A", "8B"), secondTickets.tickets.mapNotNull { it.seatNumber }.toSet())
        assertTrue(secondTickets.tickets.any { it.passenger.type == PassengerType.SENIOR })
    }

    @Test
    fun standbyFixturesPreserveWaitlistAndOptionFlags() {
        val standbySearch = FixtureHarness.loadSearchFixture("fixtures/canonical/search/search_suseo_daejeon_waitlist.json")
        val standby = FixtureHarness.loadStandbyFixture("fixtures/canonical/standby/standby_reserve_success.json")
        val options = FixtureHarness.loadStandbyOptionFixture(standby.standbyOptionFixturePath)

        val selected = standbySearch.trains.first { it.train.trainNumber == standbySearch.selectedTrainNumber }
        assertFalse(selected.train.generalSeatsAvailable)
        assertFalse(selected.train.specialSeatsAvailable)
        assertTrue(selected.train.waitlistAvailable)
        assertEquals("9", selected.waitlistCode)

        assertEquals("1102", standby.jobId)
        assertEquals(selected.train, standby.request.train)
        assertEquals(SeatPreference.GENERAL_FIRST, standby.request.seatPreference)
        assertEquals("010-1234-5678", standby.mobilePhone)
        assertEquals("WAIT0000001", standby.reservation.reservationId)
        assertEquals(0L, standby.reservation.totalPrice)
        assertFalse(standby.reservation.paid)

        assertEquals(standby.reservation.reservationId, options.reservationId)
        assertTrue(options.agreeSms)
        assertTrue(options.agreeClassChange)
        assertEquals("010-1234-5678", options.telNo)
        assertEquals(200, options.httpStatus)
        assertNotNull(options)
    }
}
