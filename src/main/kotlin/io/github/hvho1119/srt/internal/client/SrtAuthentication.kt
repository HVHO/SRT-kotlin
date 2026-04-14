package io.github.hvho1119.srt.internal.client

import io.github.hvho1119.srt.internal.transport.SrtTransportRequest

internal data class SrtAuthState(
    val isLoggedIn: Boolean = false,
    val membershipNumber: String? = null,
)

internal data class SrtLoginRequest private constructor(
    val mode: SrtLoginMode,
    val submittedIdentifier: String,
    val password: String,
) {
    fun toTransportRequest(): SrtTransportRequest = SrtTransportRequest(
        path = LOGIN_PATH,
        formParameters = mapOf(
            "auto" to "Y",
            "check" to "Y",
            "page" to "menu",
            "deviceKey" to "-",
            "customerYn" to "",
            "login_referer" to MAIN_URL,
            "srchDvCd" to mode.code,
            "srchDvNm" to submittedIdentifier,
            "hmpgPwdCphd" to password,
        ),
    )

    internal companion object {
        private val emailRegex = Regex("[^@]+@[^@]+\\.[^@]+")
        private val phoneNumberRegex = Regex("(\\d{3})-(\\d{3,4})-(\\d{4})")

        fun from(identifier: String, password: String): SrtLoginRequest {
            val loginMode = when {
                emailRegex.matches(identifier) -> SrtLoginMode.EMAIL
                phoneNumberRegex.matches(identifier) -> SrtLoginMode.PHONE_NUMBER
                else -> SrtLoginMode.MEMBERSHIP_ID
            }
            val normalizedIdentifier = when (loginMode) {
                SrtLoginMode.PHONE_NUMBER -> identifier.replace("-", "")
                else -> identifier
            }

            return SrtLoginRequest(
                mode = loginMode,
                submittedIdentifier = normalizedIdentifier,
                password = password,
            )
        }
    }
}

internal enum class SrtLoginMode(val code: String) {
    MEMBERSHIP_ID("1"),
    EMAIL("2"),
    PHONE_NUMBER("3"),
}

internal object SrtAuthEndpoints {
    const val MAIN_URL: String = "https://app.srail.or.kr:443/main/main.do"
    const val LOGIN_PATH: String = "/apb/selectListApb01080_n.do"
    const val LOGOUT_PATH: String = "/login/loginOut.do"
}

private const val MAIN_URL: String = SrtAuthEndpoints.MAIN_URL
private const val LOGIN_PATH: String = SrtAuthEndpoints.LOGIN_PATH
