package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.payment.SrtPaymentRedaction

@ExperimentalSrtPaymentApi
public data class CardPaymentRequest(
    val cardNumber: String,
    val passwordFragment: String,
    val validationNumber: String,
    val expiry: String,
    val installment: Int = 0,
    val cardType: String = PERSONAL_CARD_TYPE,
) {
    internal fun validate() {
        if (cardNumber.isBlank()) {
            throw SrtValidationException("cardNumber must not be blank")
        }
        if (passwordFragment.isBlank()) {
            throw SrtValidationException("passwordFragment must not be blank")
        }
        if (validationNumber.isBlank()) {
            throw SrtValidationException("validationNumber must not be blank")
        }
        if (expiry.isBlank()) {
            throw SrtValidationException("expiry must not be blank")
        }
        if (installment < 0) {
            throw SrtValidationException("installment must not be negative")
        }
        if (cardType.isBlank()) {
            throw SrtValidationException("cardType must not be blank")
        }
    }

    public override fun toString(): String = buildString {
        append("CardPaymentRequest(")
        append("cardNumber=")
        append(SrtPaymentRedaction.redactDebugValue("cardNumber", cardNumber))
        append(", passwordFragment=")
        append(SrtPaymentRedaction.redactDebugValue("passwordFragment", passwordFragment))
        append(", validationNumber=")
        append(SrtPaymentRedaction.redactDebugValue("validationNumber", validationNumber))
        append(", expiry=")
        append(SrtPaymentRedaction.redactDebugValue("expiry", expiry))
        append(", installment=")
        append(installment)
        append(", cardType=")
        append(cardType)
        append(')')
    }

    public companion object {
        public const val PERSONAL_CARD_TYPE: String = "J"
        public const val BUSINESS_CARD_TYPE: String = "S"
    }
}
