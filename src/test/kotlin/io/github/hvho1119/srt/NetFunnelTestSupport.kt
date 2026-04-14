package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.netfunnel.NetFunnelSleeper
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelTimeSource
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.github.hvho1119.srt.internal.transport.SrtTransportResponse
import java.util.ArrayDeque

internal class FakeNetFunnelTimeSource(
    private var currentMillis: Long = 0L,
) : NetFunnelTimeSource {
    override fun nowMillis(): Long = currentMillis

    fun advance(millis: Long) {
        currentMillis += millis
    }
}

internal class RecordingNetFunnelSleeper(
    private val timeSource: FakeNetFunnelTimeSource,
) : NetFunnelSleeper {
    internal val sleepCalls: MutableList<Long> = mutableListOf()

    override fun sleep(millis: Long) {
        sleepCalls += millis
        timeSource.advance(millis)
    }
}

internal class ScriptedSrtTransport(
    steps: List<Any>,
) : SrtTransport {
    private val queue: ArrayDeque<Any> = ArrayDeque(steps)

    internal val executedRequests: MutableList<SrtTransportRequest> = mutableListOf()

    override fun execute(request: SrtTransportRequest): SrtTransportResponse {
        executedRequests += request
        val next = queue.pollFirst() ?: error("Unexpected transport request: ${request.path}")
        return when (next) {
            is Throwable -> throw next
            is SrtTransportResponse -> next
            else -> error("Unsupported scripted transport step: ${next::class.qualifiedName}")
        }
    }

    override fun close() = Unit
}

internal fun netFunnelTransportResponse(
    opcode: String,
    nextCode: String,
    status: String,
    key: String? = null,
    nwait: Int? = null,
    nnext: Int? = null,
    tps: Double? = null,
    ttl: Int? = null,
    ip: String? = null,
    port: Int? = null,
    msg: String? = null,
): SrtTransportResponse {
    val fields = buildList {
        if (key != null) add("key=${key}")
        if (nwait != null) add("nwait=${nwait}")
        if (nnext != null) add("nnext=${nnext}")
        if (tps != null) add("tps=${tps}")
        if (ttl != null) add("ttl=${ttl}")
        if (ip != null) add("ip=${ip}")
        if (port != null) add("port=${port}")
        if (msg != null) add("msg=${msg}")
    }

    val body = buildString {
        append("NetFunnel.gRtype=")
        append(opcode)
        append(';')
        append("NetFunnel.gControl.result='")
        append(nextCode)
        append(':')
        append(status)
        append(':')
        append(fields.joinToString("&"))
        append("';")
        append("NetFunnel.gControl._showResult();")
    }

    return SrtTransportResponse(
        statusCode = 200,
        body = body,
        headers = emptyMap(),
    )
}
