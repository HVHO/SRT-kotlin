package io.github.hvho1119.srt.internal

import io.github.hvho1119.srt.internal.transport.SrtTransportRequest

internal abstract class SrtInternalException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

internal class SrtTransportFailure(
    val request: SrtTransportRequest,
    cause: Throwable,
) : SrtInternalException("Transport request failed for ${request.method.name} ${request.path}", cause)

internal class SrtTimeoutFailure(
    val request: SrtTransportRequest,
    cause: Throwable,
) : SrtInternalException("Timed out waiting for ${request.method.name} ${request.path}", cause)

internal open class SrtDecodeFailure(
    message: String,
    cause: Throwable? = null,
) : SrtInternalException(message, cause)

internal class SrtProtocolFailure(message: String) : SrtDecodeFailure(message)

internal class SrtBackendFailure(
    val code: String?,
    message: String,
) : SrtInternalException(message)
