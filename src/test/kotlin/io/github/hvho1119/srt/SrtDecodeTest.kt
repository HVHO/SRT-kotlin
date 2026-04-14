package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.SrtDecodeFailure
import io.github.hvho1119.srt.internal.SrtProtocolFailure
import io.github.hvho1119.srt.internal.protocol.SrtResponseDecoder
import io.github.hvho1119.srt.internal.protocol.SrtResponseResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class SrtDecodeTest {
    private val decoder = SrtResponseDecoder()

    @Test
    fun `decode maps resultMap success payload to typed status`() {
        val payload = TestResourceLoader.readText("internal/decode/result_map_success.json")

        val envelope = decoder.decode(payload)
        val status = decoder.decodeSuccessStatus(payload)

        assertEquals(SrtResponseResult.SUCCESS, envelope.status.result)
        assertEquals("IRT000000", envelope.status.code)
        assertEquals("정상 처리되었습니다.", envelope.status.message)
        assertEquals("IRT000000", status.code)
        assertEquals("정상 처리되었습니다.", status.message)
    }

    @Test
    fun `decode maps invalid json fixtures to typed decode failures`() {
        val payload = TestResourceLoader.readText("internal/decode/invalid_json.json")

        assertThrows(SrtDecodeFailure::class.java) {
            decoder.decode(payload)
        }
    }

    @Test
    fun `decode maps malformed payload fixtures to typed protocol failures`() {
        val payload = TestResourceLoader.readText("internal/decode/missing_status.json")

        assertThrows(SrtProtocolFailure::class.java) {
            decoder.decode(payload)
        }
    }

    @Test
    fun `decode preserves business failure codes and messages from backend fixtures`() {
        val paymentFailure = TestResourceLoader.readText(
            "fixtures/python/mock_responses/pay_with_card_fail_bad_request.json",
        )
        val loginFailure = TestResourceLoader.readText(
            "fixtures/python/mock_responses/login_fail_password.json",
        )

        val paymentError = assertThrows(SrtBackendFailure::class.java) {
            decoder.requireSuccess(paymentFailure)
        }
        val loginError = assertThrows(SrtBackendFailure::class.java) {
            decoder.requireSuccess(loginFailure)
        }

        assertEquals("WZZ000001", paymentError.code)
        assertEquals("% 입력이 잘못되었습니다.", paymentError.message)
        assertEquals("N", loginError.code)
        assertEquals("비밀번호 오류입니다.", loginError.message)
    }
}
