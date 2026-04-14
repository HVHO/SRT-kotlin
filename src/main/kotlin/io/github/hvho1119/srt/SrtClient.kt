package io.github.hvho1119.srt

import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.SrtDecodeFailure
import io.github.hvho1119.srt.internal.SrtTimeoutFailure
import io.github.hvho1119.srt.internal.SrtTransportFailure
import io.github.hvho1119.srt.internal.client.SrtClientRuntime
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelFailure

/**
 * Blocking, Java-friendly entry point for the SRT public API.
 *
 * Construction is side-effect free. Each client owns an isolated internal session.
 */
public class SrtClient internal constructor(
    internal val runtime: SrtClientRuntime,
) {
    public constructor() : this(SrtClientRuntime())

    /**
     * Logs into SRT with the provided account identifier and password.
     */
    public fun login(username: String, password: String) {
        if (username.isBlank()) {
            throw SrtValidationException("username must not be blank")
        }
        if (password.isBlank()) {
            throw SrtValidationException("password must not be blank")
        }

        runAuthenticationOperation {
            runtime.login(username = username, password = password)
        }
    }

    /**
     * Logs out of the current SRT session.
     */
    public fun logout() {
        runAuthenticationOperation {
            runtime.logout()
        }
    }

    /**
     * Returns whether the client currently holds an authenticated session.
     */
    public fun isLoggedIn(): Boolean = runtime.isLoggedIn

    /**
     * Searches for trains matching the provided request.
     *
     * Search remains available before login.
     */
    public fun search(request: SearchRequest): List<Train> {
        request.validate()
        return runSearchOperation {
            runtime.search(request)
        }
    }

    /**
     * Preloads reservable metadata for a train that did not come from search.
     */
    public fun preloadReservableMetadata(train: Train, snapshot: ReservableTrainSnapshot) {
        runtime.preloadReservableMetadata(train = train, snapshot = snapshot)
    }

    /**
     * Extracts reservable metadata for a train that is already present in the registry.
     */
    public fun extractReservableMetadata(train: Train): ReservableTrainSnapshot {
        return runtime.extractReservableMetadata(train = train)
    }

    /**
     * Creates a reservation for the provided request.
     */
    public fun reserve(request: ReservationRequest): Reservation {
        requireLoggedIn()
        request.validate()
        return runReservationOperation {
            runtime.reserve(request)
        }
    }

    /**
     * Creates a public standby reservation for the provided request.
     */
    public fun reserveStandby(request: ReservationRequest, mobilePhone: String): Reservation {
        requireLoggedIn()
        request.validate()
        if (mobilePhone.isBlank()) {
            throw SrtValidationException("mobilePhone must not be blank")
        }

        return runReservationOperation {
            runtime.reserveStandby(request = request, mobilePhone = mobilePhone)
        }
    }

    /**
     * Lists reservations for the authenticated account.
     */
    public fun listReservations(paidOnly: Boolean = false): List<Reservation> {
        requireLoggedIn()
        return runReservationOperation {
            runtime.listReservations(paidOnly = paidOnly)
        }
    }

    /**
     * Cancels a reservation for the authenticated account.
     */
    public fun cancel(reservation: Reservation): Boolean {
        requireLoggedIn()
        return cancel(reservation.reservationId)
    }

    /**
     * Cancels a reservation by identifier for the authenticated account.
     */
    public fun cancel(reservationId: String): Boolean {
        requireLoggedIn()
        if (reservationId.isBlank()) {
            throw SrtValidationException("reservationId must not be blank")
        }

        return runReservationOperation {
            runtime.cancel(reservationId = reservationId)
        }
    }

    /**
     * Updates standby options for a reservation.
     */
    public fun updateStandbyOptions(
        reservation: Reservation,
        agreeSms: Boolean,
        agreeClassChange: Boolean,
        telNo: String? = null,
    ): Boolean = updateStandbyOptions(
        reservationId = reservation.reservationId,
        agreeSms = agreeSms,
        agreeClassChange = agreeClassChange,
        telNo = telNo,
    )

    /**
     * Updates standby options for a reservation identifier.
     */
    public fun updateStandbyOptions(
        reservationId: String,
        agreeSms: Boolean,
        agreeClassChange: Boolean,
        telNo: String? = null,
    ): Boolean {
        requireLoggedIn()
        if (reservationId.isBlank()) {
            throw SrtValidationException("reservationId must not be blank")
        }
        if (agreeSms && telNo.isNullOrBlank()) {
            throw SrtValidationException("telNo must not be blank when agreeSms is true")
        }

        return runReservationOperation {
            runtime.updateStandbyOptions(
                reservationId = reservationId,
                agreeSms = agreeSms,
                agreeClassChange = agreeClassChange,
                telNo = telNo,
            )
        }
    }

    /**
     * Pays for a reservation with a credit card.
     *
     * This API is experimental and fixture-only.
     */
    @ExperimentalSrtPaymentApi
    public fun payWithCard(reservation: Reservation, payment: CardPaymentRequest): Boolean {
        requireLoggedIn()
        payment.validate()
        return runPaymentOperation {
            runtime.payWithCard(reservation = reservation, payment = payment)
        }
    }

    /**
     * Retrieves ticket details for a reservation.
     */
    public fun getTickets(reservation: Reservation): List<Ticket> {
        requireLoggedIn()
        return getTickets(reservation.reservationId)
    }


    /**
     * Retrieves ticket details by reservation identifier.
     */
    public fun getTickets(reservationId: String): List<Ticket> {
        requireLoggedIn()
        if (reservationId.isBlank()) {
            throw SrtValidationException("reservationId must not be blank")
        }

        return runReservationOperation {
            runtime.getTickets(reservationId = reservationId)
        }
    }

    private fun requireLoggedIn() {
        if (!runtime.isLoggedIn) {
            throw SrtNotLoggedInException("Login required")
        }
    }

    private fun runAuthenticationOperation(operation: () -> Unit) {
        try {
            operation()
        } catch (failure: SrtBackendFailure) {
            throw SrtAuthenticationException(failure.message ?: "SRT authentication failed", failure)
        } catch (failure: SrtTimeoutFailure) {
            throw SrtNetworkException(failure.message ?: "SRT authentication timed out", failure)
        } catch (failure: SrtTransportFailure) {
            throw SrtNetworkException(failure.message ?: "SRT authentication request failed", failure)
        } catch (failure: SrtDecodeFailure) {
            throw SrtProtocolException(failure.message ?: "Failed to decode SRT authentication response", failure)
        }
    }

    private fun <T> runSearchOperation(operation: () -> T): T {
        try {
            return operation()
        } catch (failure: NetFunnelFailure) {
            throw SrtNetFunnelException(failure.message ?: "SRT NetFunnel search failed", failure)
        } catch (failure: SrtBackendFailure) {
            throw SrtOperationException(failure.message ?: "SRT search failed", failure)
        } catch (failure: SrtTimeoutFailure) {
            throw SrtNetworkException(failure.message ?: "SRT search timed out", failure)
        } catch (failure: SrtTransportFailure) {
            throw SrtNetworkException(failure.message ?: "SRT search request failed", failure)
        } catch (failure: SrtDecodeFailure) {
            throw SrtProtocolException(failure.message ?: "Failed to decode SRT search response", failure)
        }
    }

    private fun <T> runReservationOperation(operation: () -> T): T {
        try {
            return operation()
        } catch (failure: NetFunnelFailure) {
            throw SrtNetFunnelException(failure.message ?: "SRT NetFunnel reservation failed", failure)
        } catch (failure: SrtBackendFailure) {
            throw SrtOperationException(failure.message ?: "SRT reservation failed", failure)
        } catch (failure: SrtTimeoutFailure) {
            throw SrtNetworkException(failure.message ?: "SRT reservation timed out", failure)
        } catch (failure: SrtTransportFailure) {
            throw SrtNetworkException(failure.message ?: "SRT reservation request failed", failure)
        } catch (failure: SrtDecodeFailure) {
            throw SrtProtocolException(failure.message ?: "Failed to decode SRT reservation response", failure)
        }
    }

    private fun <T> runPaymentOperation(operation: () -> T): T {
        try {
            return operation()
        } catch (failure: SrtBackendFailure) {
            throw SrtOperationException(failure.message ?: "SRT payment failed", failure)
        } catch (failure: SrtTimeoutFailure) {
            throw SrtNetworkException(failure.message ?: "SRT payment timed out", failure)
        } catch (failure: SrtTransportFailure) {
            throw SrtNetworkException(failure.message ?: "SRT payment request failed", failure)
        } catch (failure: SrtDecodeFailure) {
            throw SrtProtocolException(failure.message ?: "Failed to decode SRT payment response", failure)
        }
    }
}
