package io.github.hvho1119.srt

public open class SrtException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

public open class SrtAuthenticationException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)

public class SrtNotLoggedInException(
    message: String,
    cause: Throwable? = null,
) : SrtAuthenticationException(message, cause)

public class SrtValidationException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)

public class SrtOperationException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)

public class SrtNetworkException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)

public class SrtNetFunnelException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)

public class SrtProtocolException(
    message: String,
    cause: Throwable? = null,
) : SrtException(message, cause)
