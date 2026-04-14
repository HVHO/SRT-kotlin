package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelConfig
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelCoordinator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class NetFunnelCacheTest {
    @Test
    fun `reuses cached key within ttl without requesting a new key`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "cached-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(
                    opcode = "5004",
                    nextCode = "5004",
                    status = "200",
                ),
                netFunnelTransportResponse(
                    opcode = "5004",
                    nextCode = "5004",
                    status = "502",
                    msg = "\"Already Completed\"",
                ),
            ),
        )
        val coordinator = coordinator(transport, timeSource, sleeper)

        val firstKey = coordinator.acquireKey()
        timeSource.advance(49_000L)
        val secondKey = coordinator.acquireKey()

        assertEquals("cached-key", firstKey)
        assertEquals("cached-key", secondKey)
        assertEquals(listOf("5101", "5004", "5004"), transport.executedRequests.opcodes())
        assertEquals(emptyList<Long>(), sleeper.sleepCalls)
    }

    @Test
    fun `refreshes expired key after ttl elapses`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "stale-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "fresh-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            ),
        )
        val coordinator = coordinator(transport, timeSource, sleeper)

        val firstKey = coordinator.acquireKey()
        timeSource.advance(50_000L)
        val secondKey = coordinator.acquireKey()

        assertEquals("stale-key", firstKey)
        assertEquals("fresh-key", secondKey)
        assertEquals(listOf("5101", "5004", "5101", "5004"), transport.executedRequests.opcodes())
    }

    @Test
    fun `invalidates cached key and retries once with a fresh key`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "cached-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "502", msg = "\"Already Completed\""),
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "fresh-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            ),
        )
        val coordinator = coordinator(transport, timeSource, sleeper)

        coordinator.acquireKey()

        val observedKeys = mutableListOf<String>()
        val result = coordinator.retryWithFreshKeyOnInvalidCached(
            isInvalidCachedKeyFailure = { failure ->
                failure is SrtBackendFailure && failure.code == INVALID_NETFUNNEL_KEY
            },
        ) { key ->
            observedKeys += key
            if (observedKeys.size == 1) {
                throw SrtBackendFailure(INVALID_NETFUNNEL_KEY, "invalid cached key")
            }
            "ok"
        }

        assertEquals("ok", result)
        assertEquals(listOf("cached-key", "fresh-key"), observedKeys)
        assertEquals(listOf("5101", "5004", "5004", "5101", "5004"), transport.executedRequests.opcodes())
    }

    @Test
    fun `does not retry invalid key failures after a fresh acquisition`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "200",
                    key = "fresh-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            ),
        )
        val coordinator = coordinator(transport, timeSource, sleeper)

        val failure = assertThrows(SrtBackendFailure::class.java) {
            coordinator.retryWithFreshKeyOnInvalidCached(
                isInvalidCachedKeyFailure = { throwable ->
                    throwable is SrtBackendFailure && throwable.code == INVALID_NETFUNNEL_KEY
                },
            ) {
                throw SrtBackendFailure(INVALID_NETFUNNEL_KEY, "still invalid")
            }
        }

        assertEquals(INVALID_NETFUNNEL_KEY, failure.code)
        assertEquals(listOf("5101", "5004"), transport.executedRequests.opcodes())
    }

    private fun coordinator(
        transport: ScriptedSrtTransport,
        timeSource: FakeNetFunnelTimeSource,
        sleeper: RecordingNetFunnelSleeper,
    ): NetFunnelCoordinator = NetFunnelCoordinator(
        transportProvider = { transport },
        timeSource = timeSource,
        sleeper = sleeper,
        config = NetFunnelConfig(cacheTtlMillis = 50_000L, waitTimeoutMillis = 5_000L, maxPollAttempts = 5),
    )

    private fun List<io.github.hvho1119.srt.internal.transport.SrtTransportRequest>.opcodes(): List<String> =
        map { request ->
            request.queryParameters.getValue("opcode")
        }

    private companion object {
        private const val INVALID_NETFUNNEL_KEY: String = "NET000001"
    }
}
