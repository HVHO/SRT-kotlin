package io.github.hvho1119.srt.internal.transport

internal fun interface SrtTransportFactory {
    fun create(): SrtTransport
}

internal interface SrtTransport {
    fun execute(request: SrtTransportRequest): SrtTransportResponse

    fun close()
}

internal enum class SrtTransportMethod {
    GET,
    POST,
}

internal data class SrtTransportRequest(
    val path: String,
    val method: SrtTransportMethod = SrtTransportMethod.POST,
    val queryParameters: Map<String, String> = emptyMap(),
    val formParameters: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
    val timeoutMillis: Long? = null,
)

internal data class SrtTransportResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, List<String>>,
)
