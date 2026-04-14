package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

@Tag("live-smoke")
class LiveSmokeTest {
    @Test
    fun `live smoke covers login search and reservation listing without payment`() {
        val username = requiredEnv("SRT_USERNAME")
        val password = requiredEnv("SRT_PASSWORD")
        val client = SrtClient()
        val request = SearchRequest(
            departureStation = Station(System.getenv("SRT_LIVE_DEPARTURE") ?: "수서"),
            arrivalStation = Station(System.getenv("SRT_LIVE_ARRIVAL") ?: "부산"),
            departureDate = LocalDate.now().plusDays((System.getenv("SRT_LIVE_SEARCH_DAYS_AHEAD") ?: "7").toLong()),
            departureTime = LocalTime.MIDNIGHT,
            availableOnly = false,
        )

        val trains = client.search(request)
        assertFalse(client.isLoggedIn())
        assertFalse(trains.isEmpty(), "Expected at least one live search result")

        client.login(username, password)
        assertTrue(client.isLoggedIn())

        val reservations = client.listReservations()
        assertNotNull(reservations)

        client.logout()
        assertFalse(client.isLoggedIn())
    }

    private fun requiredEnv(name: String): String = System.getenv(name)
        ?.takeIf(String::isNotBlank)
        ?: error("$name must be provided for live smoke tests")
}
