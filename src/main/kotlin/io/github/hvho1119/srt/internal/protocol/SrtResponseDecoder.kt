package io.github.hvho1119.srt.internal.protocol

import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.SrtDecodeFailure
import io.github.hvho1119.srt.internal.SrtJson
import io.github.hvho1119.srt.internal.SrtProtocolFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject

internal class SrtResponseDecoder {
    internal fun decode(payload: String): SrtResponseEnvelope {
        val response = decodePayload(payload)

        val status = response.toStatus()
        return SrtResponseEnvelope(payload = response, status = status)
    }

    internal fun requireSuccess(payload: String): SrtResponseEnvelope {
        val envelope = decode(payload)
        if (!envelope.status.isSuccess) {
            throw SrtBackendFailure(
                code = envelope.status.code,
                message = envelope.status.message ?: "SRT backend reported a failure",
            )
        }
        return envelope
    }

    internal fun decodeSuccessStatus(payload: String): SrtOperationStatus {
        val envelope = requireSuccess(payload)
        return SrtOperationStatus(
            code = envelope.status.code,
            message = envelope.status.message.orEmpty(),
        )
    }

    internal fun requireLogoutSuccess(payload: String) {
        val response = decodePayload(payload)
        if (response.hasExplicitStatus()) {
            requireSuccess(payload)
            return
        }

        val errorCode = response.errorCode()
        val errorMessage = response.errorMessage()
        if (errorCode != null || errorMessage != null) {
            val codeText = errorCode ?: "unknown"
            val messageText = errorMessage ?: "Unknown backend error"
            throw SrtProtocolFailure("Undefined result status [${codeText}]: ${messageText}")
        }

        if (response.commandMap == null || response.userMap == null) {
            throw SrtProtocolFailure("Missing logout response markers in SRT payload")
        }
    }

    private fun decodePayload(payload: String): SrtResponsePayload = try {
        SrtJson.instance.decodeFromString<SrtResponsePayload>(payload)
    } catch (cause: SerializationException) {
        throw SrtDecodeFailure("Failed to decode SRT response payload", cause)
    } catch (cause: IllegalArgumentException) {
        throw SrtDecodeFailure("Failed to decode SRT response payload", cause)
    }

    private fun SrtResponsePayload.hasExplicitStatus(): Boolean =
        resultMap?.isNotEmpty() == true ||
            outDataSets?.dsOutput0?.isNotEmpty() == true ||
            dsResultMap?.dsOutput0?.isNotEmpty() == true ||
            userMap?.RTNCD != null ||
            userMap?.MSG != null ||
            RTNCD != null ||
            MSG != null ||
            strResult != null ||
            msgTxt != null ||
            msgCd != null

    private fun SrtResponsePayload.toStatus(): SrtResponseStatus {
        resultMap?.firstOrNull()?.let { return it.toStatus() }
        outDataSets?.dsOutput0?.firstOrNull()?.let { return it.toStatus() }
        dsResultMap?.dsOutput0?.firstOrNull()?.let { return it.toStatus() }
        userMap?.let { userStatus ->
            if (userStatus.RTNCD != null || userStatus.MSG != null) {
                return userStatus.toStatus()
            }
        }
        if (RTNCD != null || MSG != null) {
            return SrtUserStatusDto(
                RTNCD = RTNCD,
                MSG = MSG,
                MB_CRD_NO = userMap?.MB_CRD_NO,
            ).toStatus()
        }
        if (strResult != null || msgTxt != null || msgCd != null) {
            return SrtStatusDto(
                strResult = strResult,
                msgTxt = msgTxt,
                msgCd = msgCd,
                MSG = MSG,
                RTNCD = RTNCD,
            ).toStatus()
        }

        val errorCode = errorCode()
        val errorMessage = errorMessage()
        if (errorCode != null || errorMessage != null) {
            val codeText = errorCode ?: "unknown"
            val messageText = errorMessage ?: "Unknown backend error"
            throw SrtProtocolFailure("Undefined result status [${codeText}]: ${messageText}")
        }

        throw SrtProtocolFailure("Missing response status in SRT payload")
    }

    private fun SrtStatusDto.toStatus(): SrtResponseStatus {
        val result = strResult ?: throw SrtProtocolFailure("Response status is not given")
        return when (result) {
            STATUS_SUCCESS -> SrtResponseStatus(
                result = SrtResponseResult.SUCCESS,
                code = msgCd ?: RTNCD,
                message = msgTxt ?: MSG,
            )

            STATUS_FAILURE -> SrtResponseStatus(
                result = SrtResponseResult.FAILURE,
                code = msgCd ?: RTNCD,
                message = msgTxt ?: MSG,
            )

            else -> throw SrtProtocolFailure("Undefined result status \"${result}\"")
        }
    }

    private fun SrtUserStatusDto.toStatus(): SrtResponseStatus {
        val result = RTNCD ?: throw SrtProtocolFailure("Response status is not given")
        return when (result) {
            LOGIN_SUCCESS -> SrtResponseStatus(
                result = SrtResponseResult.SUCCESS,
                code = RTNCD,
                message = MSG,
            )

            LOGIN_FAILURE -> SrtResponseStatus(
                result = SrtResponseResult.FAILURE,
                code = RTNCD,
                message = MSG,
            )

            else -> throw SrtProtocolFailure("Undefined login result status \"${result}\"")
        }
    }

    private fun SrtResponsePayload.errorCode(): String? = ErrorCode ?: ERROR_CODE

    private fun SrtResponsePayload.errorMessage(): String? = ErrorMsg ?: ERROR_MSG

    private companion object {
        private const val STATUS_SUCCESS: String = "SUCC"
        private const val STATUS_FAILURE: String = "FAIL"
        private const val LOGIN_SUCCESS: String = "Y"
        private const val LOGIN_FAILURE: String = "N"
    }
}

internal data class SrtResponseEnvelope(
    val payload: SrtResponsePayload,
    val status: SrtResponseStatus,
)

internal data class SrtResponseStatus(
    val result: SrtResponseResult,
    val code: String?,
    val message: String?,
) {
    val isSuccess: Boolean
        get() = result == SrtResponseResult.SUCCESS
}

internal data class SrtOperationStatus(
    val code: String?,
    val message: String,
)

internal enum class SrtResponseResult {
    SUCCESS,
    FAILURE,
}

@Serializable
internal data class SrtResponsePayload(
    val resultMap: List<SrtStatusDto>? = null,
    val outDataSets: SrtDataSetsDto? = null,
    val dsResultMap: SrtDataSetsDto? = null,
    val commandMap: JsonObject? = null,
    val strResult: String? = null,
    val msgTxt: String? = null,
    val msgCd: String? = null,
    val MSG: String? = null,
    val RTNCD: String? = null,
    val ErrorCode: String? = null,
    val ErrorMsg: String? = null,
    val ERROR_CODE: String? = null,
    val ERROR_MSG: String? = null,
    val userMap: SrtUserStatusDto? = null,
)

@Serializable
internal data class SrtDataSetsDto(
    val dsOutput0: List<SrtStatusDto>? = null,
    val dsOutput1: List<JsonObject>? = null,
)

@Serializable
internal data class SrtStatusDto(
    val strResult: String? = null,
    val msgTxt: String? = null,
    val msgCd: String? = null,
    val MSG: String? = null,
    val RTNCD: String? = null,
)

@Serializable
internal data class SrtUserStatusDto(
    val RTNCD: String? = null,
    val MSG: String? = null,
    val MB_CRD_NO: String? = null,
)
