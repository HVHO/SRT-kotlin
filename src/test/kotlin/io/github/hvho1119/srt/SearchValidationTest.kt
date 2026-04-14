package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SearchValidationTest {
    @Test
    fun `unknown stations fail fast with typed validation errors`() {
        val fixture = searchClient()
        val request = SearchRequest(
            departureStation = Station("없는역"),
            arrivalStation = Station("부산"),
            departureDate = LocalDate.of(2026, 4, 12),
        )

        val failure = assertThrows(SrtValidationException::class.java) {
            fixture.client.search(request)
        }

        assertEquals("Unknown station \"없는역\" for departureStation.name", failure.message)
        assertTrue(fixture.transport.executedRequests.isEmpty())
        assertFalse(fixture.client.isLoggedIn())
    }
}
