# srt-kotlin

Kotlin/JVM public library surface for the SRT port.

## Coordinates

- Group: io.github.hvho1119
- Artifact: srt-kotlin
- Package root: io.github.hvho1119.srt

## Scope and baseline

- JVM-only / Java 11 baseline.
- Java interoperability with existing samples (samples/java-smoke).
- This module implements: explicit login/logout lifecycle, search-before-login, reserve/standby/list/cancel/getTickets flows that require login, and an experimental payWithCard API (opt-in).
- This repo already includes GitHub Actions CI and release workflow definitions; non-JVM languages and non-Kotlin API surfaces remain out of scope.

## Public API surface (quick reference)

- SrtClient: login(username, password); logout(); isLoggedIn()
- search(request: SearchRequest): List<Train>  // allowed before login
- reserve(request: ReservationRequest): Reservation  // requires login
- reserveStandby(request: ReservationRequest, mobilePhone: String): Reservation // requires login
- listReservations(paidOnly: Boolean = false): List<Reservation> // requires login
- cancel(reservation: Reservation): Boolean // requires login
- cancel(reservationId: String): Boolean // requires login
- updateStandbyOptions(reservation, agreeSms, agreeClassChange, telNo): Boolean // requires login
- updateStandbyOptions(reservationId, agreeSms, agreeClassChange, telNo): Boolean // requires login
- getTickets(reservation: Reservation): List<Ticket> // requires login
- payWithCard(reservation: Reservation, payment: CardPaymentRequest): Boolean // Experimental; requires opt-in

- Note: payWithCard uses an internal transport path and simulates a payment payload; it is not a guaranteed API and is intended for fixture-based testing.

- Each SrtClient instance maintains its own login state (session ownership per client instance).

- Supported vs not-supported scope
  - Supported: authentication, search, reservation, tickets, payment (experimental)
  - Not supported: non-SRT train searches, real payments in production (experimental)

## Quickstart (Kotlin)

```kotlin
import java.time.LocalDate
import java.time.LocalTime
import io.github.hvho1119.srt.Passenger
import io.github.hvho1119.srt.PassengerType
import io.github.hvho1119.srt.ReservationRequest
import io.github.hvho1119.srt.SeatPreference
import io.github.hvho1119.srt.SearchRequest
import io.github.hvho1119.srt.SrtClient
import io.github.hvho1119.srt.Station

fun kotlinQuickstartExample() {
    val client = SrtClient()
    val dep = Station("수서")
    val arr = Station("부산")
    val date = LocalDate.of(2026, 4, 9)
    val req = SearchRequest(dep, arr, date, LocalTime.of(14, 0))

    // Search is available before login.
    val trains = client.search(req)

    client.login("010-1234-1234", "password")

    val train = trains.first()
    val reservationRequest = ReservationRequest(
        train = train,
        passengers = listOf(Passenger(PassengerType.ADULT, 1)),
        seatPreference = SeatPreference.GENERAL_FIRST,
    )
    val reservation = client.reserve(reservationRequest)

    val tickets = client.getTickets(reservation)

    if (train.waitlistAvailable) {
        val standbyReservation = client.reserveStandby(reservationRequest, mobilePhone = "01012341234")
        client.updateStandbyOptions(
            reservationId = standbyReservation.reservationId,
            agreeSms = true,
            agreeClassChange = true,
            telNo = "01012341234",
        )
    }

    client.logout()
}
```

## Quickstart (Java interop)

```java
import io.github.hvho1119.srt.Passenger;
import io.github.hvho1119.srt.PassengerType;
import io.github.hvho1119.srt.Reservation;
import io.github.hvho1119.srt.ReservationRequest;
import io.github.hvho1119.srt.SearchRequest;
import io.github.hvho1119.srt.SeatPreference;
import io.github.hvho1119.srt.SrtClient;
import io.github.hvho1119.srt.Station;
import io.github.hvho1119.srt.Train;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

SrtClient client = new SrtClient();
List<Train> trains = client.search(
        new SearchRequest(
                new Station("수서"),
                new Station("부산"),
                LocalDate.of(2026, 4, 9),
                LocalTime.of(14, 0),
                null,
                true
        )
);

client.login("010-1234-1234", "password");

ReservationRequest request = new ReservationRequest(
        trains.get(0),
        List.of(new Passenger(PassengerType.ADULT, 1)),
        SeatPreference.GENERAL_FIRST
);
Reservation reservation = client.reserve(request);
client.getTickets(reservation);
client.logout();
```

- Note: `samples/java-smoke` is a compile-and-contract smoke test for Java interop, not a live end-to-end network test.

## Experimental APIs

- Card payment is experimental and opt-in. Use @ExperimentalSrtPaymentApi and payWithCard only in fixture contexts.

- The Kotlin payWithCard API path is designed for testing and educational purposes, not production usage.

## Local verification commands

- Build docs and test locally (Java 11 baseline):

cd ../SRT-kotlin && ./gradlew dokkaHtml
cd ../SRT-kotlin && ./gradlew :samples:java-smoke:test
cd ../SRT-kotlin && ./gradlew test

## Publish metadata

- This module is prepared for Maven Central publication. Check:
  - gradle.properties: POM_ARTIFACT_ID, POM_NAME, POM_DESCRIPTION, POM_URL, POM_LICENSE_NAME/URL, POM_DEVELOPER_ID/NAME, POM_SCM_URL/CONNECTION/DEV_CONNECTION
  - build.gradle.kts: MavenPublication, signing, apiValidation wiring
- Java 11 baseline; Kotlin DSL uses toolchains.

## Coordinates and constraints

- Coordinates: io.github.hvho1119:srt-kotlin
- JVM-only / Java 11 baseline
- Explicit login/logout lifecycle
- Search-before-login allowed
- Reserve/Standby/List/Ticket flows require login
- Experimental payment API with opt-in
- Session ownership per client instance
- Unsupported scope / non-goals
- Local verification commands
