package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.client.SrtClientRuntime
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.github.hvho1119.srt.internal.transport.SrtTransportResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.ArrayDeque

class SrtLoginTest {
    @Test
    fun loginByEmailUsesEmailModeAndCapturesMembershipNumber() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/canonical/auth/login_success_email.json",
            ),
        )

        fixture.client.login("hong@example.com", "password")

        val request = fixture.factory.createdTransports.single().requests.single()
        assertTrue(fixture.client.isLoggedIn())
        assertEquals("1234123412", fixture.client.runtime.membershipNumber)
        assertEquals("2", request.formParameters["srchDvCd"])
        assertEquals("hong@example.com", request.formParameters["srchDvNm"])
        assertEquals("password", request.formParameters["hmpgPwdCphd"])
        assertEquals("https://app.srail.or.kr:443/main/main.do", request.formParameters["login_referer"])
    }

    @Test
    fun loginByPhoneStripsHyphensBeforeSubmittingRequest() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/python/mock_responses/login_success.json",
            ),
        )

        fixture.client.login("010-1234-1234", "password")

        val request = fixture.factory.createdTransports.single().requests.single()
        assertTrue(fixture.client.isLoggedIn())
        assertEquals("1234123412", fixture.client.runtime.membershipNumber)
        assertEquals("/apb/selectListApb01080_n.do", request.path)
        assertEquals("3", request.formParameters["srchDvCd"])
        assertEquals("01012341234", request.formParameters["srchDvNm"])
        assertEquals("password", request.formParameters["hmpgPwdCphd"])
    }

    @Test
    fun loginByMembershipIdUsesMembershipMode() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/canonical/auth/login_success_membership_id.json",
            ),
        )

        fixture.client.login("MEMBER00001", "password")

        val request = fixture.factory.createdTransports.single().requests.single()
        assertTrue(fixture.client.isLoggedIn())
        assertEquals("1234123412", fixture.client.runtime.membershipNumber)
        assertEquals("1", request.formParameters["srchDvCd"])
        assertEquals("MEMBER00001", request.formParameters["srchDvNm"])
    }

    @Test
    fun loginFailureOnBadPasswordClearsState() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/python/mock_responses/login_fail_password.json",
            ),
        )

        val failure = assertThrows(SrtAuthenticationException::class.java) {
            fixture.client.login("010-1234-1234", "password")
        }

        assertEquals("비밀번호 오류입니다.", failure.message)
        assertFalse(fixture.client.isLoggedIn())
        assertNull(fixture.client.runtime.membershipNumber)
    }

    @Test
    fun loginFailureOnMissingUserClearsState() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/python/mock_responses/login_fail_no_user.json",
            ),
        )

        val failure = assertThrows(SrtAuthenticationException::class.java) {
            fixture.client.login("010-1234-1234", "password")
        }

        assertEquals("존재하지않는 회원입니다.", failure.message)
        assertFalse(fixture.client.isLoggedIn())
        assertNull(fixture.client.runtime.membershipNumber)
    }
}

class SrtLogoutTest {
    @Test
    fun logoutIsIdempotentAndClearsMembershipNumber() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/python/mock_responses/login_success.json",
            ),
            response(
                path = "/login/loginOut.do",
                resourcePath = "fixtures/python/mock_responses/logout_success.json",
            ),
        )

        fixture.client.login("010-1234-1234", "password")
        fixture.client.logout()
        fixture.client.logout()

        assertFalse(fixture.client.isLoggedIn())
        assertNull(fixture.client.runtime.membershipNumber)
        assertEquals(2, fixture.factory.createdTransports.size)
        assertEquals(
            listOf("/apb/selectListApb01080_n.do", "/login/loginOut.do"),
            fixture.factory.createdTransports.first().requests.map { it.path },
        )
        assertTrue(fixture.factory.createdTransports.first().closed)
        assertTrue(fixture.factory.createdTransports[1].requests.isEmpty())
    }

    @Test
    fun logoutDoesNotClearSessionWhenBackendBodyReportsFailure() {
        val fixture = authClient(
            response(
                path = "/apb/selectListApb01080_n.do",
                resourcePath = "fixtures/python/mock_responses/login_success.json",
            ),
            ScriptedResponse(
                path = "/login/loginOut.do",
                statusCode = 200,
                body = """{"RTNCD":"N","MSG":"로그아웃 실패"}""",
            ),
        )

        fixture.client.login("010-1234-1234", "password")

        val failure = assertThrows(SrtAuthenticationException::class.java) {
            fixture.client.logout()
        }

        assertEquals("로그아웃 실패", failure.message)
        assertTrue(fixture.client.isLoggedIn())
        assertEquals("1234123412", fixture.client.runtime.membershipNumber)
        assertEquals(1, fixture.factory.createdTransports.size)
        assertFalse(fixture.factory.createdTransports.single().closed)
    }
}

class SrtNotLoggedInTest {
    @Test
    fun protectedOperationsThrowNotLoggedInBeforeOtherValidation() {
        val client = SrtClient()
        val train = Train(
            trainNumber = "00123",
            departureStation = Station("수서"),
            arrivalStation = Station("부산"),
            departureDateTime = LocalDateTime.of(2026, 4, 9, 14, 0),
            arrivalDateTime = LocalDateTime.of(2026, 4, 9, 16, 30),
            generalSeatsAvailable = true,
            specialSeatsAvailable = false,
            waitlistAvailable = false,
        )
        val invalidReservationRequest = ReservationRequest(
            train = train,
            passengers = emptyList(),
        )
        val reservation = Reservation(
            reservationId = "RSV-1",
            train = train,
            passengerCount = 1,
            totalPrice = 52_300,
            paymentDeadline = null,
            paid = false,
        )

        assertThrows(SrtNotLoggedInException::class.java) { client.listReservations() }
        assertThrows(SrtNotLoggedInException::class.java) { client.reserve(invalidReservationRequest) }
        assertThrows(SrtNotLoggedInException::class.java) { client.reserveStandby(invalidReservationRequest, "01012341234") }
        assertThrows(SrtNotLoggedInException::class.java) { client.cancel("") }
        assertThrows(SrtNotLoggedInException::class.java) { client.cancel(reservation) }
        assertThrows(SrtNotLoggedInException::class.java) {
            client.updateStandbyOptions(reservation, agreeSms = true, agreeClassChange = true, telNo = "01012341234")
        }
        assertThrows(SrtNotLoggedInException::class.java) {
            client.updateStandbyOptions(
                reservationId = "RSV-1",
                agreeSms = true,
                agreeClassChange = true,
                telNo = "01012341234",
            )
        }
        assertThrows(SrtNotLoggedInException::class.java) { client.getTickets("") }
        assertThrows(SrtNotLoggedInException::class.java) { client.getTickets(reservation) }
    }
}

private data class ScriptedResponse(
    val path: String,
    val statusCode: Int,
    val body: String,
)

private data class AuthClientFixture(
    val client: SrtClient,
    val factory: RecordingTransportFactory,
)

private fun authClient(vararg responses: ScriptedResponse): AuthClientFixture {
    val factory = RecordingTransportFactory(responses.toList())
    val runtime = SrtClientRuntime(transportFactory = factory)
    return AuthClientFixture(
        client = SrtClient(runtime),
        factory = factory,
    )
}

private fun response(path: String, resourcePath: String, statusCode: Int = 200): ScriptedResponse = ScriptedResponse(
    path = path,
    statusCode = statusCode,
    body = TestResourceLoader.readText(resourcePath),
)

private class RecordingTransportFactory(responses: List<ScriptedResponse>) : SrtTransportFactory {
    private val scriptedResponses: Map<String, ArrayDeque<ScriptedResponse>> = responses
        .groupBy { it.path }
        .mapValues { (_, values) -> ArrayDeque(values) }

    val createdTransports: MutableList<RecordingTransport> = mutableListOf()

    override fun create(): SrtTransport {
        return RecordingTransport(scriptedResponses).also(createdTransports::add)
    }
}

private class RecordingTransport(
    private val scriptedResponses: Map<String, ArrayDeque<ScriptedResponse>>,
) : SrtTransport {
    val requests: MutableList<SrtTransportRequest> = mutableListOf()
    var closed: Boolean = false

    override fun execute(request: SrtTransportRequest): SrtTransportResponse {
        requests += request
        val queue = scriptedResponses[request.path] ?: error("Unexpected request path: ${request.path}")
        val response = if (queue.isEmpty()) {
            error("No scripted response remaining for path: ${request.path}")
        } else {
            queue.removeFirst()
        }
        return SrtTransportResponse(
            statusCode = response.statusCode,
            body = response.body,
            headers = emptyMap(),
        )
    }

    override fun close() {
        closed = true
    }
}
