package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.client.SrtClientRuntime
import io.github.hvho1119.srt.internal.transport.HttpClientConfigBlock
import io.github.hvho1119.srt.internal.transport.KtorSrtTransport
import io.github.hvho1119.srt.internal.transport.SrtHttpClientFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportFactory
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SrtSessionIsolationTest {
    @Test
    fun `separate SrtClient instances own isolated cookie sessions`() {
        val transportFactory = SrtTransportFactory {
            KtorSrtTransport(
                baseUrl = "https://example.test",
                clientFactory = mockHttpClientFactory { request ->
                    when (request.url.encodedPath) {
                        "/session/bootstrap/alpha" -> respond(
                            content = "alpha",
                            status = HttpStatusCode.OK,
                            headers = Headers.build {
                                append(HttpHeaders.SetCookie, "SRTSESSID=alpha; Path=/")
                            },
                        )

                        "/session/bootstrap/beta" -> respond(
                            content = "beta",
                            status = HttpStatusCode.OK,
                            headers = Headers.build {
                                append(HttpHeaders.SetCookie, "SRTSESSID=beta; Path=/")
                            },
                        )

                        "/session/echo" -> respond(
                            content = request.headers[HttpHeaders.Cookie] ?: "",
                            status = HttpStatusCode.OK,
                            headers = Headers.Empty,
                        )

                        else -> error("Unexpected path: ${request.url.encodedPath}")
                    }
                },
            )
        }

        val firstClient = SrtClient(SrtClientRuntime(transportFactory))
        val secondClient = SrtClient(SrtClientRuntime(transportFactory))

        firstClient.runtime.transport.execute(SrtTransportRequest(path = "/session/bootstrap/alpha"))
        secondClient.runtime.transport.execute(SrtTransportRequest(path = "/session/bootstrap/beta"))

        val firstEcho = firstClient.runtime.transport.execute(SrtTransportRequest(path = "/session/echo", method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET))
        val secondEcho = secondClient.runtime.transport.execute(SrtTransportRequest(path = "/session/echo", method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET))

        assertEquals("SRTSESSID=alpha", firstEcho.body)
        assertEquals("SRTSESSID=beta", secondEcho.body)

        firstClient.runtime.resetSession()

        val firstAfterLogout = firstClient.runtime.transport.execute(SrtTransportRequest(path = "/session/echo", method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET))
        val secondAfterFirstLogout = secondClient.runtime.transport.execute(SrtTransportRequest(path = "/session/echo", method = io.github.hvho1119.srt.internal.transport.SrtTransportMethod.GET))

        assertEquals("", firstAfterLogout.body)
        assertEquals("SRTSESSID=beta", secondAfterFirstLogout.body)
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
