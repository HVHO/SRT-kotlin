package io.github.hvho1119.srt.internal.netfunnel

internal class NetFunnelResponseParser {
    internal fun parse(payload: String): NetFunnelResponse {
        val opcode = OPCODE_REGEX.find(payload)?.groupValues?.get(1)?.trim()
            ?: throw NetFunnelProtocolFailure("Missing NetFunnel opcode in response: $payload")
        val resultText = RESULT_REGEX.find(payload)?.groupValues?.get(1)?.trim()
            ?: throw NetFunnelProtocolFailure("Missing NetFunnel result in response: $payload")

        val resultParts = resultText.split(RESULT_SEPARATOR, limit = 3)
        if (resultParts.size != 3) {
            throw NetFunnelProtocolFailure("Invalid NetFunnel result format: $payload")
        }

        val values = parseValues(resultParts[2])
        return NetFunnelResponse(
            raw = payload,
            opcode = opcode,
            nextCode = resultParts[0],
            status = resultParts[1],
            key = values[KEY],
            nwait = values["nwait"].toIntField("nwait", payload),
            nnext = values["nnext"].toIntField("nnext", payload),
            tps = values["tps"].toDoubleField("tps", payload),
            ttl = values["ttl"].toIntField("ttl", payload),
            ip = values["ip"],
            port = values["port"].toIntField("port", payload),
            msg = values["msg"],
        )
    }

    private fun parseValues(segment: String): Map<String, String> {
        if (segment.isBlank()) {
            return emptyMap()
        }

        return segment.split(FIELD_SEPARATOR)
            .mapNotNull { entry ->
                val separatorIndex = entry.indexOf(KEY_VALUE_SEPARATOR)
                if (separatorIndex <= 0) {
                    null
                } else {
                    val key = entry.substring(0, separatorIndex).trim()
                    val value = entry.substring(separatorIndex + 1).trim()
                    key to value
                }
            }
            .toMap()
    }

    private fun String?.toIntField(name: String, payload: String): Int? {
        if (this == null) {
            return null
        }

        return toIntOrNull() ?: throw NetFunnelProtocolFailure(
            "Invalid NetFunnel ${name} value \"${this}\" in response: $payload",
        )
    }

    private fun String?.toDoubleField(name: String, payload: String): Double? {
        if (this == null) {
            return null
        }

        return toDoubleOrNull() ?: throw NetFunnelProtocolFailure(
            "Invalid NetFunnel ${name} value \"${this}\" in response: $payload",
        )
    }

    private companion object {
        private val OPCODE_REGEX = Regex("""NetFunnel\.gRtype=([^;]+);""")
        private val RESULT_REGEX = Regex("""NetFunnel\.gControl\.result='([^']*)';""")
        private const val RESULT_SEPARATOR: String = ":"
        private const val FIELD_SEPARATOR: String = "&"
        private const val KEY_VALUE_SEPARATOR: Char = '='
        private const val KEY: String = "key"
    }
}
