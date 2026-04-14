package io.github.hvho1119.srt.internal.netfunnel

import io.github.hvho1119.srt.internal.SrtTimeoutFailure
import io.github.hvho1119.srt.internal.SrtTransportFailure
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportMethod
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest

internal class NetFunnelCoordinator(
    private val transportProvider: () -> SrtTransport,
    private val parser: NetFunnelResponseParser = NetFunnelResponseParser(),
    private val timeSource: NetFunnelTimeSource = SystemNetFunnelTimeSource,
    private val sleeper: NetFunnelSleeper = ThreadSleepNetFunnelSleeper,
    private val config: NetFunnelConfig = NetFunnelConfig(),
) {
    private var cachedKey: CachedNetFunnelKey? = null

    internal fun acquireKey(useCache: Boolean = true): String = acquireKeyAcquisition(useCache).key

    internal fun invalidateCachedKey() {
        cachedKey = null
    }

    internal fun <T> retryWithFreshKeyOnInvalidCached(
        useCache: Boolean = true,
        isInvalidCachedKeyFailure: (Throwable) -> Boolean,
        action: (String) -> T,
    ): T {
        val acquisition = acquireKeyAcquisition(useCache)

        return try {
            action(acquisition.key)
        } catch (failure: Throwable) {
            if (useCache && acquisition.fromCache && isInvalidCachedKeyFailure(failure)) {
                invalidateCachedKey()
                action(acquireKey(useCache = false))
            } else {
                throw failure
            }
        }
    }

    private fun acquireKeyAcquisition(useCache: Boolean): NetFunnelKeyAcquisition {
        validCachedKeyOrNull(takeFromCache = useCache)?.let { cached ->
            signalComplete(cached.value)
            return NetFunnelKeyAcquisition(key = cached.value, fromCache = true)
        }

        val initialResponse = execute(
            operation = NetFunnelOperation.GET_TIDCHK_ENTER,
            queryParameters = mapOf(
                PARAM_NFID to VALUE_NFID,
                PARAM_SID to config.serviceId,
                PARAM_AID to config.actionId,
                PARAM_JS to VALUE_TRUE,
            ),
        )

        var key = requireKey(initialResponse, NetFunnelOperation.GET_TIDCHK_ENTER)
        if (initialResponse.requiresWait()) {
            key = waitForTurn(key)
        }

        signalComplete(key)
        cachedKey = CachedNetFunnelKey(
            value = key,
            expiresAtMillis = timeSource.nowMillis() + config.cacheTtlMillis,
        )
        return NetFunnelKeyAcquisition(key = key, fromCache = false)
    }

    private fun waitForTurn(initialKey: String): String {
        val startedAt = timeSource.nowMillis()
        var currentKey = initialKey
        var attempts = 0
        var lastResponse: NetFunnelResponse? = null

        while (attempts < config.maxPollAttempts) {
            val elapsedMillis = timeSource.nowMillis() - startedAt
            if (elapsedMillis > config.waitTimeoutMillis) {
                throw NetFunnelTimeoutFailure(
                    message = "NetFunnel wait timed out after ${elapsedMillis}ms",
                    timeoutMillis = config.waitTimeoutMillis,
                )
            }

            val response = execute(
                operation = NetFunnelOperation.CHECK_ENTER,
                queryParameters = mapOf(
                    PARAM_KEY to currentKey,
                    PARAM_NFID to VALUE_NFID,
                    PARAM_TTL to WAIT_TTL.toString(),
                    PARAM_SID to config.serviceId,
                    PARAM_AID to config.actionId,
                    PARAM_JS to VALUE_TRUE,
                ),
            )

            attempts += 1
            lastResponse = response
            currentKey = requireKey(response, NetFunnelOperation.CHECK_ENTER)

            if (!response.requiresWait()) {
                return currentKey
            }

            sleeper.sleep(config.waitIntervalMillis)
        }

        throw NetFunnelWaitExhaustedFailure(
            attempts = attempts,
            maxAttempts = config.maxPollAttempts,
            lastResponse = lastResponse ?: throw NetFunnelProtocolFailure("NetFunnel wait exhausted without a response"),
        )
    }

    private fun signalComplete(key: String) {
        val response = execute(
            operation = NetFunnelOperation.SET_COMPLETE,
            queryParameters = mapOf(
                PARAM_KEY to key,
                PARAM_NFID to VALUE_NFID,
                PARAM_JS to VALUE_TRUE,
            ),
        )

        if (response.status != NetFunnelResponse.STATUS_PASS &&
            response.status != NetFunnelResponse.STATUS_ALREADY_COMPLETED
        ) {
            throw NetFunnelProtocolFailure(
                "Unexpected NetFunnel completion status ${response.status} for key ${key}",
            )
        }
    }

    private fun execute(
        operation: NetFunnelOperation,
        queryParameters: Map<String, String>,
    ): NetFunnelResponse {
        val request = SrtTransportRequest(
            path = config.endpoint,
            method = SrtTransportMethod.GET,
            queryParameters = buildMap {
                put(PARAM_OPCODE, operation.opcode)
                put(PARAM_PREFIX, "NetFunnel.gRtype=${operation.opcode};")
                putAll(queryParameters)
                put(timeSource.nowMillis().toString(), "")
            },
            headers = DEFAULT_HEADERS,
        )

        val responseBody = try {
            transportProvider().execute(request).body
        } catch (failure: SrtTimeoutFailure) {
            throw NetFunnelTimeoutFailure(
                message = "NetFunnel request timed out for ${request.method.name} ${request.path}",
                timeoutMillis = request.timeoutMillis ?: config.waitTimeoutMillis,
                cause = failure,
            )
        } catch (failure: SrtTransportFailure) {
            throw NetFunnelTransportFailure(request = request, cause = failure)
        }

        return parser.parse(responseBody)
    }

    private fun requireKey(response: NetFunnelResponse, operation: NetFunnelOperation): String {
        return response.key ?: throw NetFunnelProtocolFailure(
            "NetFunnel ${operation.opcode} response did not include a key",
        )
    }

    private fun validCachedKeyOrNull(takeFromCache: Boolean): CachedNetFunnelKey? {
        if (!takeFromCache) {
            return null
        }

        val cached = cachedKey ?: return null
        if (timeSource.nowMillis() >= cached.expiresAtMillis) {
            cachedKey = null
            return null
        }

        return cached
    }

    private companion object {
        private const val WAIT_TTL: Int = 1
        private const val PARAM_OPCODE: String = "opcode"
        private const val PARAM_PREFIX: String = "prefix"
        private const val PARAM_KEY: String = "key"
        private const val PARAM_NFID: String = "nfid"
        private const val PARAM_TTL: String = "ttl"
        private const val PARAM_SID: String = "sid"
        private const val PARAM_AID: String = "aid"
        private const val PARAM_JS: String = "js"
        private const val VALUE_NFID: String = "0"
        private const val VALUE_TRUE: String = "true"

        private val DEFAULT_HEADERS: Map<String, String> = mapOf(
            "User-Agent" to
                "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0_1 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Mobile/15E148 SRT-APP-iOS V.2.0.18",
            "Accept" to "*/*",
            "Accept-Language" to "ko,en;q=0.9,en-US;q=0.8",
            "Cache-Control" to "no-cache",
            "Connection" to "keep-alive",
            "Pragma" to "no-cache",
            "Referer" to "https://app.srail.or.kr:443",
            "Sec-Fetch-Dest" to "script",
            "Sec-Fetch-Mode" to "no-cors",
            "Sec-Fetch-Site" to "cross-site",
        )
    }
}
