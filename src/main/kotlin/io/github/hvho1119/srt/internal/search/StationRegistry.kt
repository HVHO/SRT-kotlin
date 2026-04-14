package io.github.hvho1119.srt.internal.search

import io.github.hvho1119.srt.Station
import io.github.hvho1119.srt.SrtValidationException

internal object StationRegistry {
    private val stationCodes: Map<String, String> = linkedMapOf(
        "수서" to "0551",
        "동탄" to "0552",
        "평택지제" to "0553",
        "곡성" to "0049",
        "공주" to "0514",
        "광주송정" to "0036",
        "구례구" to "0050",
        "김천(구미)" to "0507",
        "나주" to "0037",
        "남원" to "0048",
        "대전" to "0010",
        "동대구" to "0015",
        "마산" to "0059",
        "목포" to "0041",
        "밀양" to "0017",
        "부산" to "0020",
        "서대구" to "0506",
        "순천" to "0051",
        "신경주" to "0508",
        "경주" to "0508",
        "여수EXPO" to "0053",
        "여천" to "0139",
        "오송" to "0297",
        "울산(통도사)" to "0509",
        "익산" to "0030",
        "전주" to "0045",
        "정읍" to "0033",
        "진영" to "0056",
        "진주" to "0063",
        "창원" to "0057",
        "창원중앙" to "0512",
        "천안아산" to "0502",
        "포항" to "0515",
    )

    private val stationNamesByCode: Map<String, String> = stationCodes.entries.associate { (name, code) ->
        code to name
    }

    internal fun resolve(station: Station, argumentName: String): ResolvedStation {
        station.validate(argumentName)
        val code = stationCodes[station.name] ?: throw SrtValidationException(
            "Unknown station \"${station.name}\" for ${argumentName}.name",
        )
        return ResolvedStation(
            station = station,
            code = code,
        )
    }

    internal fun stationForCode(code: String, fallbackName: String? = null): Station = Station(
        stationNamesByCode[code] ?: fallbackName ?: code,
    )
}

internal data class ResolvedStation(
    val station: Station,
    val code: String,
)
