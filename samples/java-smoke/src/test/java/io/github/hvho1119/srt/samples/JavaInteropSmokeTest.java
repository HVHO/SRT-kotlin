package io.github.hvho1119.srt.samples;

import io.github.hvho1119.srt.Passenger;
import io.github.hvho1119.srt.PassengerType;
import io.github.hvho1119.srt.Reservation;
import io.github.hvho1119.srt.ReservationRequest;
import io.github.hvho1119.srt.SearchRequest;
import io.github.hvho1119.srt.SrtNotLoggedInException;
import io.github.hvho1119.srt.SrtValidationException;
import io.github.hvho1119.srt.SrtClient;
import io.github.hvho1119.srt.Station;
import io.github.hvho1119.srt.Train;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JavaInteropSmokeTest {

    @Test
    void compilesAgainstTheBlockingPublicContract() {
        SrtClient client = new SrtClient();
        Station suseo = new Station("수서");
        Station busan = new Station("부산");
        SearchRequest request = new SearchRequest(
                suseo,
                busan,
                LocalDate.of(2026, 4, 9),
                LocalTime.of(14, 0),
                null,
                true
        );
        Train train = new Train(
                "00123",
                suseo,
                busan,
                LocalDateTime.of(2026, 4, 9, 14, 0),
                LocalDateTime.of(2026, 4, 9, 16, 30),
                true,
                false,
                false
        );
        Reservation reservation = new Reservation(
                "RSV-1",
                train,
                1,
                52300L,
                null,
                false
        );
        ReservationRequest reservationRequest = new ReservationRequest(
                train,
                List.of(new Passenger(PassengerType.ADULT, 1)),
                io.github.hvho1119.srt.SeatPreference.GENERAL_FIRST
        );

        assertFalse(client.isLoggedIn());
        SearchRequest unknownStationRequest = new SearchRequest(
                new Station("없는역"),
                busan,
                LocalDate.of(2026, 4, 9),
                LocalTime.of(14, 0),
                null,
                true
        );
        assertThrows(SrtValidationException.class, () -> client.search(unknownStationRequest));
        assertThrows(SrtNotLoggedInException.class, () -> client.listReservations(true));
        assertThrows(SrtNotLoggedInException.class, () -> client.reserve(reservationRequest));
        assertThrows(SrtNotLoggedInException.class, () -> client.reserveStandby(reservationRequest, "01012341234"));
        assertThrows(SrtNotLoggedInException.class, () -> client.cancel("RSV-1"));
        assertThrows(SrtNotLoggedInException.class, () -> client.cancel(reservation));
        assertThrows(SrtNotLoggedInException.class, () -> client.updateStandbyOptions(reservation, true, true, "01012341234"));
        assertThrows(SrtNotLoggedInException.class, () -> client.updateStandbyOptions("RSV-1", true, true, "01012341234"));
        assertThrows(SrtNotLoggedInException.class, () -> client.getTickets("RSV-1"));
        assertThrows(SrtNotLoggedInException.class, () -> client.getTickets(reservation));

        assertThrows(SrtValidationException.class, () -> client.login("", "password"));
        assertThrows(SrtValidationException.class, () -> client.search(unknownStationRequest));

        client.logout();

        assertFalse(client.isLoggedIn());
    }
}
