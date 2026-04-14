package io.github.hvho1119.srt.internal.client

import io.github.hvho1119.srt.Reservation
import io.github.hvho1119.srt.ReservationRequest
import io.github.hvho1119.srt.ReservableTrainSnapshot
import io.github.hvho1119.srt.SearchRequest
import io.github.hvho1119.srt.Ticket
import io.github.hvho1119.srt.Train
import io.github.hvho1119.srt.CardPaymentRequest
import io.github.hvho1119.srt.ExperimentalSrtPaymentApi
import io.github.hvho1119.srt.internal.SrtBackendFailure
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelConfig
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelCoordinator
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelSleeper
import io.github.hvho1119.srt.internal.netfunnel.NetFunnelTimeSource
import io.github.hvho1119.srt.internal.netfunnel.SystemNetFunnelTimeSource
import io.github.hvho1119.srt.internal.netfunnel.ThreadSleepNetFunnelSleeper
import io.github.hvho1119.srt.internal.payment.SrtPaymentSupport
import io.github.hvho1119.srt.internal.protocol.SrtResponseDecoder
import io.github.hvho1119.srt.internal.reservation.SrtReservationSupport
import io.github.hvho1119.srt.internal.reservation.SrtTrainRegistry
import io.github.hvho1119.srt.internal.search.SrtSearchSupport
import io.github.hvho1119.srt.internal.transport.KtorSrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransport
import io.github.hvho1119.srt.internal.transport.SrtTransportMethod
import io.github.hvho1119.srt.internal.transport.SrtTransportRequest
import io.github.hvho1119.srt.internal.transport.SrtTransportFactory
import java.time.LocalDate

internal class SrtClientRuntime(
    private val transportFactory: SrtTransportFactory = SrtTransportFactory { KtorSrtTransport() },
    timeSource: NetFunnelTimeSource = SystemNetFunnelTimeSource,
    sleeper: NetFunnelSleeper = ThreadSleepNetFunnelSleeper,
    netFunnelConfig: NetFunnelConfig = NetFunnelConfig(),
    private val responseDecoder: SrtResponseDecoder = SrtResponseDecoder(),
    private val paymentDateProvider: () -> LocalDate = LocalDate::now,
) {
    internal var transport: SrtTransport = transportFactory.create()
        private set

    private var authState: SrtAuthState = SrtAuthState()

    internal val netFunnelCoordinator: NetFunnelCoordinator = NetFunnelCoordinator(
        transportProvider = { transport },
        timeSource = timeSource,
        sleeper = sleeper,
        config = netFunnelConfig,
    )

    internal val isLoggedIn: Boolean
        get() = authState.isLoggedIn

    internal val membershipNumber: String?
        get() = authState.membershipNumber

    private val trainRegistry: SrtTrainRegistry = SrtTrainRegistry()

    private val searchSupport: SrtSearchSupport = SrtSearchSupport(
        transportProvider = { transport },
        responseDecoder = responseDecoder,
        netFunnelCoordinator = netFunnelCoordinator,
        trainRegistry = trainRegistry,
    )

    private val reservationSupport: SrtReservationSupport = SrtReservationSupport(
        transportProvider = { transport },
        responseDecoder = responseDecoder,
        netFunnelCoordinator = netFunnelCoordinator,
        trainRegistry = trainRegistry,
    )

    private val paymentSupport: SrtPaymentSupport = SrtPaymentSupport(
        transportProvider = { transport },
        responseDecoder = responseDecoder,
        settlementDateProvider = paymentDateProvider,
    )

    internal fun login(username: String, password: String) {
        val request = SrtLoginRequest.from(identifier = username, password = password)
        try {
            val response = transport.execute(request.toTransportRequest())
            val envelope = responseDecoder.requireSuccess(response.body)
            authState = SrtAuthState(
                isLoggedIn = true,
                membershipNumber = envelope.payload.userMap?.MB_CRD_NO,
            )
        } catch (failure: Throwable) {
            authState = SrtAuthState()
            throw failure
        }
    }

    internal fun logout() {
        if (!authState.isLoggedIn) {
            authState = SrtAuthState()
            return
        }

        val response = transport.execute(
            SrtTransportRequest(
                path = SrtAuthEndpoints.LOGOUT_PATH,
                method = SrtTransportMethod.POST,
            ),
        )
        if (response.statusCode !in 200..299) {
            throw SrtBackendFailure(
                code = response.statusCode.toString(),
                message = "Logout failed with HTTP ${response.statusCode}",
            )
        }

        responseDecoder.requireLogoutSuccess(response.body)

        authState = SrtAuthState()
        resetSession()
    }

    internal fun search(request: SearchRequest): List<Train> = searchSupport.search(request)

    internal fun preloadReservableMetadata(train: Train, snapshot: ReservableTrainSnapshot) {
        trainRegistry.remember(train = train, snapshot = snapshot)
    }

    internal fun extractReservableMetadata(train: Train): ReservableTrainSnapshot =
        trainRegistry.extractReservableMetadata(train = train)

    internal fun reserve(request: ReservationRequest): Reservation = reservationSupport.reserve(request)

    internal fun listReservations(paidOnly: Boolean): List<Reservation> =
        reservationSupport.listReservations(paidOnly = paidOnly)

    internal fun getTickets(reservationId: String): List<Ticket> =
        reservationSupport.getTickets(reservationId = reservationId)

    internal fun cancel(reservationId: String): Boolean =
        reservationSupport.cancel(reservationId = reservationId)

    @OptIn(ExperimentalSrtPaymentApi::class)
    internal fun payWithCard(reservation: Reservation, payment: CardPaymentRequest): Boolean =
        paymentSupport.payWithCard(
            reservation = reservation,
            payment = payment,
            membershipNumber = authState.membershipNumber,
        )

    internal fun reserveStandby(request: ReservationRequest, mobilePhone: String): Reservation =
        reservationSupport.reserveStandby(request = request, mobilePhone = mobilePhone)

    internal fun updateStandbyOptions(
        reservationId: String,
        agreeSms: Boolean,
        agreeClassChange: Boolean,
        telNo: String?,
    ): Boolean = reservationSupport.updateStandbyOptions(
        reservationId = reservationId,
        agreeSms = agreeSms,
        agreeClassChange = agreeClassChange,
        telNo = telNo,
    )

    internal fun resetSession() {
        transport.close()
        transport = transportFactory.create()
        netFunnelCoordinator.invalidateCachedKey()
    }
}
