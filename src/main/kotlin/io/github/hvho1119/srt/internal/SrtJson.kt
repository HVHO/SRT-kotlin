package io.github.hvho1119.srt.internal

import kotlinx.serialization.json.Json

internal object SrtJson {
    internal val instance: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
}
