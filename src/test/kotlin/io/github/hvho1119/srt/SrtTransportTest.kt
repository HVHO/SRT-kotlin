package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.SrtTimeoutFailure
import io.github.hvho1119.srt.internal.SrtTransportFailure
import io.github.hvho1119.srt.internal.transport.DefaultSrtHttpClientFactory
import io.github.hvho1119.srt.internal.transport.HttpClientConfigBlock
import io.github.hvho1119.srt.internal.transport.KtorSrtTransport
import io.github.hvho1119.srt.internal.transport.SrtHttpClientFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class SrtTransportTest {
    @Test
    fun `transport applies default headers with isolated ktor client wiring`() {
        val transport = KtorSrtTransport(
            baseUrl = "https://example.test",
            clientFactory = mockHttpClientFactory { request ->
                assertTrue(request.headers[HttpHeaders.UserAgent]?.contains("SRT-APP-iOS") == true)
                assertEquals(ContentType.Application.Json.toString(), request.headers[HttpHeaders.Accept])
                assertTrue(request.headers[HttpHeaders.AcceptLanguage]?.contains("ko-KR") == true)

                respond(
                    content = "{\"resultMap\":[{\"strResult\":\"SUCC\",\"msgCd\":\"OK\",\"msgTxt\":\"ok\"}]}",
                    status = HttpStatusCode.OK,
                    headers = Headers.Empty,
                )
            },
        )

        val response = transport.execute(SrtTransportRequest(path = "/transport/default-headers", formParameters = mapOf("a" to "b")))

        assertEquals(200, response.statusCode)
        assertTrue(response.body.contains("\"strResult\":\"SUCC\""))
    }

    @Test
    fun `transport maps io failures to typed transport failures`() {
        val transport = KtorSrtTransport(
            baseUrl = "https://example.test",
            clientFactory = mockHttpClientFactory {
                throw IOException("boom")
            },
        )

        val failure = assertThrows(SrtTransportFailure::class.java) {
            transport.execute(SrtTransportRequest(path = "/transport/io-failure"))
        }

        assertEquals("/transport/io-failure", failure.request.path)
    }

    @Test
    fun `transport maps timeout failures to typed timeout failures`() {
        val transport = KtorSrtTransport(
            baseUrl = "https://example.test",
            clientFactory = mockHttpClientFactory { request ->
                throw HttpRequestTimeoutException(request)
            },
        )

        val failure = assertThrows(SrtTimeoutFailure::class.java) {
            transport.execute(SrtTransportRequest(path = "/transport/timeout", timeoutMillis = 10))
        }

        assertEquals("/transport/timeout", failure.request.path)
    }

    @Test
    fun `transport applies request timeout millis to the underlying ktor request`() {
        val transport = KtorSrtTransport(
            baseUrl = "https://example.test",
            clientFactory = mockHttpClientFactory {
                delay(100)
                respond(
                    content = "{\"resultMap\":[{\"strResult\":\"SUCC\",\"msgCd\":\"OK\",\"msgTxt\":\"ok\"}]}",
                    status = HttpStatusCode.OK,
                    headers = Headers.Empty,
                )
            },
        )

        val failure = assertThrows(SrtTimeoutFailure::class.java) {
            transport.execute(SrtTransportRequest(path = "/transport/request-timeout", timeoutMillis = 10L))
        }

        assertEquals(10L, failure.request.timeoutMillis)
    }

    private fun mockHttpClientFactory(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> io.ktor.client.request.HttpResponseData,
    ): SrtHttpClientFactory = SrtHttpClientFactory { configure: HttpClientConfigBlock ->
        HttpClient(MockEngine) {
            engine {
                addHandler(handler)
            }
            configure.invoke(this)
        }
    }
}
