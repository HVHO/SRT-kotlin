package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.netfunnel.NetFunnelConfig
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelCoordinator
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelTimeoutFailure
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelWaitExhaustedFailure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class NetFunnelWaitTest {
    @Test
    fun `wait polling loops until nwait clears and returns the final key`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-1",
                    nwait = 2,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-2",
                    nwait = 1,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "200",
                    key = "final-key",
                    nwait = 0,
                    ttl = 0,
                ),
                netFunnelTransportResponse(opcode = "5004", nextCode = "5004", status = "200"),
            ),
        )
        val coordinator = NetFunnelCoordinator(
            transportProvider = { transport },
            timeSource = timeSource,
            sleeper = sleeper,
            config = NetFunnelConfig(waitTimeoutMillis = 5_000L, maxPollAttempts = 5),
        )

        val key = coordinator.acquireKey(useCache = false)

        assertEquals("final-key", key)
        assertEquals(listOf(1_000L), sleeper.sleepCalls)
        assertEquals(listOf("5101", "5002", "5002", "5004"), transport.executedRequests.opcodes())
        assertEquals("1", transport.executedRequests[1].queryParameters["ttl"])
        assertEquals("wait-1", transport.executedRequests[1].queryParameters["key"])
        assertEquals("wait-2", transport.executedRequests[2].queryParameters["key"])
    }

    @Test
    fun `wait polling fails with a typed timeout when the deadline is exceeded`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-1",
                    nwait = 3,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-2",
                    nwait = 2,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-3",
                    nwait = 1,
                    ttl = 1,
                ),
            ),
        )
        val coordinator = NetFunnelCoordinator(
            transportProvider = { transport },
            timeSource = timeSource,
            sleeper = sleeper,
            config = NetFunnelConfig(waitTimeoutMillis = 1_500L, maxPollAttempts = 5),
        )

        val failure = assertThrows(NetFunnelTimeoutFailure::class.java) {
            coordinator.acquireKey(useCache = false)
        }

        assertEquals(1_500L, failure.timeoutMillis)
        assertEquals(listOf(1_000L, 1_000L), sleeper.sleepCalls)
        assertEquals(listOf("5101", "5002", "5002"), transport.executedRequests.opcodes())
    }

    @Test
    fun `wait polling fails with a typed exhaustion error when max attempts are reached`() {
        val timeSource = FakeNetFunnelTimeSource()
        val sleeper = RecordingNetFunnelSleeper(timeSource)
        val transport = ScriptedSrtTransport(
            steps = listOf(
                netFunnelTransportResponse(
                    opcode = "5101",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-1",
                    nwait = 9,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-2",
                    nwait = 8,
                    ttl = 1,
                ),
                netFunnelTransportResponse(
                    opcode = "5002",
                    nextCode = "5002",
                    status = "201",
                    key = "wait-3",
                    nwait = 7,
                    ttl = 1,
                ),
            ),
        )
        val coordinator = NetFunnelCoordinator(
            transportProvider = { transport },
            timeSource = timeSource,
            sleeper = sleeper,
            config = NetFunnelConfig(waitTimeoutMillis = 10_000L, maxPollAttempts = 2),
        )

        val failure = assertThrows(NetFunnelWaitExhaustedFailure::class.java) {
            coordinator.acquireKey(useCache = false)
        }

        assertEquals(2, failure.attempts)
        assertEquals(2, failure.maxAttempts)
        assertEquals("wait-3", failure.lastResponse.key)
        assertInstanceOf(NetFunnelWaitExhaustedFailure::class.java, failure)
        assertEquals(listOf(1_000L, 1_000L), sleeper.sleepCalls)
    }

    private fun List<io.github.hvho1119.srt.internal.transport.SrtTransportRequest>.opcodes(): List<String> =
        map { request ->
            request.queryParameters.getValue("opcode")
        }
}
