# Kotlin Advanced Usages (translated from Python parity)

This document provides Kotlin-centric guidance inspired by the Python-based advanced usages in the SRT project. It describes how to compose scenarios using the Kotlin/JVM port and how to reason about experimental APIs.

1) Pay with card (experimental, opt-in)
- The payWithCard API is annotated with @ExperimentalSrtPaymentApi and is fixture-only.
- Usage should be restricted to test fixtures; not recommended for production.
- Example:

```kotlin
@OptIn(ExperimentalSrtPaymentApi::class)
fun payFixtureOnly(client: SrtClient, reservation: Reservation) {
    client.payWithCard(
        reservation = reservation,
        payment = CardPaymentRequest(
            cardNumber = "1111222233334444",
            passwordFragment = "12",
            validationNumber = "900101",
            expiry = "2501",
        ),
    )
}
```

2) Login lifecycle and session ownership
- Each SrtClient instance holds its own session state; login initializes the session, logout clears it.
- Protected APIs require you to be logged in: reserve, listReservations, cancel, getTickets, and payWithCard (opt-in).

3) Searching while not logged in
- You can perform search before login; reservation and ticket-related actions require login.

4) Transport and NetFunnel notes
- The Kotlin port mirrors the transport flow used by the Python repo; some internals use NetFunnel during search/reservation flows.
- Public callers can catch `SrtNetFunnelException` separately when queue acquisition or wait polling fails.
