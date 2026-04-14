package io.github.hvho1119.srt

public data class Station(
    val name: String,
) {
    internal fun validate(argumentName: String) {
        if (name.isBlank()) {
            throw SrtValidationException("$argumentName.name must not be blank")
        }
    }
}
