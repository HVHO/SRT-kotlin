package io.github.hvho1119.srt.internal.netfunnel

import io.github.hvho1119.srt.internal.SrtInternalException
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest

internal data class NetFunnelConfig(
    val endpoint: String = DEFAULT_ENDPOINT,
    val cacheTtlMillis: Long = DEFAULT_CACHE_TTL_MILLIS,
    val waitIntervalMillis: Long = DEFAULT_WAIT_INTERVAL_MILLIS,
    val waitTimeoutMillis: Long = DEFAULT_WAIT_TIMEOUT_MILLIS,
    val maxPollAttempts: Int = DEFAULT_MAX_POLL_ATTEMPTS,
    val serviceId: String = DEFAULT_SERVICE_ID,
    val actionId: String = DEFAULT_ACTION_ID,
) {
    init {
        require(cacheTtlMillis > 0L) { "cacheTtlMillis must be positive" }
        require(waitIntervalMillis >= 0L) { "waitIntervalMillis must be zero or positive" }
        require(waitTimeoutMillis > 0L) { "waitTimeoutMillis must be positive" }
        require(maxPollAttempts > 0) { "maxPollAttempts must be positive" }
    }

    private companion object {
        private const val DEFAULT_ENDPOINT: String = "http://nf.letskorail.com/ts.wseq"
        private const val DEFAULT_CACHE_TTL_MILLIS: Long = 50_000L
        private const val DEFAULT_WAIT_INTERVAL_MILLIS: Long = 1_000L
        private const val DEFAULT_WAIT_TIMEOUT_MILLIS: Long = 15_000L
        private const val DEFAULT_MAX_POLL_ATTEMPTS: Int = 60
        private const val DEFAULT_SERVICE_ID: String = "service_1"
        private const val DEFAULT_ACTION_ID: String = "act_10"
    }
}

internal fun interface NetFunnelTimeSource {
    fun nowMillis(): Long
}

internal object SystemNetFunnelTimeSource : NetFunnelTimeSource {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

internal fun interface NetFunnelSleeper {
    fun sleep(millis: Long)
}

internal object ThreadSleepNetFunnelSleeper : NetFunnelSleeper {
    override fun sleep(millis: Long) {
        Thread.sleep(millis)
    }
}

internal enum class NetFunnelOperation(
    val opcode: String,
) {
    GET_TIDCHK_ENTER("5101"),
    CHECK_ENTER("5002"),
    SET_COMPLETE("5004"),
}

internal data class NetFunnelResponse(
    val raw: String,
    val opcode: String,
    val nextCode: String,
    val status: String,
    val key: String? = null,
    val nwait: Int? = null,
    val nnext: Int? = null,
    val tps: Double? = null,
    val ttl: Int? = null,
    val ip: String? = null,
    val port: Int? = null,
    val msg: String? = null,
) {
    internal fun requiresWait(): Boolean = status == STATUS_WAIT || (nwait ?: 0) > 0

    internal companion object {
        internal const val STATUS_PASS: String = "200"
        internal const val STATUS_WAIT: String = "201"
        internal const val STATUS_ALREADY_COMPLETED: String = "502"
    }
}

internal sealed class NetFunnelFailure(
    message: String,
    cause: Throwable? = null,
) : SrtInternalException(message, cause)

internal class NetFunnelProtocolFailure(message: String) : NetFunnelFailure(message)

internal class NetFunnelTransportFailure(
    val request: SrtTransportRequest,
    cause: Throwable,
) : NetFunnelFailure("NetFunnel transport failed for ${request.method.name} ${request.path}", cause)

internal class NetFunnelTimeoutFailure(
    message: String,
    val timeoutMillis: Long,
    cause: Throwable? = null,
) : NetFunnelFailure(message, cause)

internal class NetFunnelWaitExhaustedFailure(
    val attempts: Int,
    val maxAttempts: Int,
    val lastResponse: NetFunnelResponse,
) : NetFunnelFailure(
    message = "NetFunnel wait polling exhausted after ${attempts} attempts (max ${maxAttempts})",
)

internal data class NetFunnelKeyAcquisition(
    val key: String,
    val fromCache: Boolean,
)

internal data class CachedNetFunnelKey(
    val value: String,
    val expiresAtMillis: Long,
)
