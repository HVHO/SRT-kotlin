package io.github.hvho1119.srt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SrtParityMatrixTest {
    @Test
    fun parityMatrixIncludesAllPlannedRows() {
        val rows = FixtureHarness.loadParityRows()
        val expectedRowIds = setOf(
            "login-phone",
            "login-email",
            "login-membership-id",
            "logout",
            "search",
            "reserve",
            "reservations",
            "ticket-detail",
            "cancel",
            "standby-and-options",
            "payment-results",
        )

        assertEquals(expectedRowIds, rows.map { it.id }.toSet())
        assertTrue(rows.all { it.pythonReferences.isNotEmpty() })
        assertTrue(rows.all { it.kotlinTests.isNotEmpty() })
        assertTrue(rows.all { it.fixtures.isNotEmpty() })
        assertTrue(rows.any { it.status == "python-mock-ported" })
        assertTrue(rows.any { it.status == "synthetic-canonical" })
    }

    @Test
    fun parityMatrixReferencesEveryFixtureWithoutOrphans() {
        val rows = FixtureHarness.loadParityRows()
        val referencedFixtures = rows.flatMap { it.fixtures }.toSet()
        val fixturesOnDisk = FixtureHarness.fixturePathsOnDisk().map { "fixtures/$it" }.toSet()

        assertEquals(fixturesOnDisk, referencedFixtures)
        assertFalse(referencedFixtures.isEmpty())
    }

    @Test
    fun parityDocumentationMentionsEveryRowAndFixtureRoot() {
        val rows = FixtureHarness.loadParityRows()
        val document = FixtureHarness.loadParityDocumentation()

        assertTrue(document.contains("src/test/resources/parity/parity-matrix.json"))
        assertTrue(document.contains("src/test/resources/fixtures/python/mock_responses/"))
        assertTrue(document.contains("src/test/resources/fixtures/canonical/"))
        rows.forEach { row ->
            assertTrue(document.contains("`${row.id}`"))
            assertTrue(document.contains(row.feature))
        }
    }
}
