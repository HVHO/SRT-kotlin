package io.github.hvho1119.srt.internal.transport

import io.github.hvho1119.srt.internal.SrtJson
import io.github.hvho1119.srt.internal.SrtTimeoutFailure
import io.github.hvho1119.srt.internal.SrtTransportFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.SocketTimeoutException

internal fun interface SrtHttpClientFactory {
    fun create(configure: HttpClientConfigBlock): HttpClient
}

internal typealias HttpClientConfigBlock = io.ktor.client.HttpClientConfig<*>.() -> Unit

internal class KtorSrtTransport(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val defaultTimeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val clientFactory: SrtHttpClientFactory = DefaultSrtHttpClientFactory,
) : SrtTransport {
    private val client: HttpClient = clientFactory.create {
        expectSuccess = false

        install(ContentNegotiation) {
            json(SrtJson.instance)
        }

        install(HttpCookies) {
            storage = AcceptAllCookiesStorage()
        }

        install(HttpTimeout) {
            requestTimeoutMillis = defaultTimeoutMillis
            connectTimeoutMillis = defaultTimeoutMillis
            socketTimeoutMillis = defaultTimeoutMillis
        }

        install(DefaultRequest) {
            header(HttpHeaders.UserAgent, DEFAULT_USER_AGENT)
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            header(HttpHeaders.AcceptLanguage, DEFAULT_ACCEPT_LANGUAGE)
        }
    }

    override fun execute(request: SrtTransportRequest): SrtTransportResponse = runBlocking {
        try {
            val response = client.request(resolveUrl(request.path)) {
                method = request.method.toHttpMethod()

                request.timeoutMillis?.let { timeoutMillis ->
                    timeout {
                        requestTimeoutMillis = timeoutMillis
                    }
                }

                url {
                    request.queryParameters.forEach { (name, value) ->
                        parameters.append(name, value)
                    }
                }

                request.headers.forEach { (name, value) ->
                    header(name, value)
                }

                if (request.method == SrtTransportMethod.POST) {
                    setBody(
                        FormDataContent(
                            Parameters.build {
                                request.formParameters.forEach { (name, value) ->
                                    append(name, value)
                                }
                            },
                        ),
                    )
                }
            }

            SrtTransportResponse(
                statusCode = response.status.value,
                body = response.bodyAsText(),
                headers = response.headers.entries().associate { it.key to it.value },
            )
        } catch (cause: HttpRequestTimeoutException) {
            throw SrtTimeoutFailure(request, cause)
        } catch (cause: SocketTimeoutException) {
            throw SrtTimeoutFailure(request, cause)
        } catch (cause: IOException) {
            throw SrtTransportFailure(request, cause)
        }
    }

    override fun close() {
        client.close()
    }

    private fun resolveUrl(path: String): String {
        if (path.startsWith("https://") || path.startsWith("http://")) {
            return path
        }

        return baseUrl.trimEnd('/') + "/" + path.trimStart('/')
    }

    private fun SrtTransportMethod.toHttpMethod(): HttpMethod = when (this) {
        SrtTransportMethod.GET -> HttpMethod.Get
        SrtTransportMethod.POST -> HttpMethod.Post
    }

    private companion object {
        private const val DEFAULT_BASE_URL: String = "https://app.srail.or.kr:443"
        private const val DEFAULT_TIMEOUT_MILLIS: Long = 15_000L
        private const val DEFAULT_ACCEPT_LANGUAGE: String = "ko-KR,ko;q=0.9,en-US;q=0.8,en;q=0.7"
        private const val DEFAULT_USER_AGENT: String =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0_1 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Mobile/15E148 SRT-APP-iOS V.2.0.18"
    }
}

internal object DefaultSrtHttpClientFactory : SrtHttpClientFactory {
    override fun create(configure: HttpClientConfigBlock): HttpClient = HttpClient(Java, configure)
}
