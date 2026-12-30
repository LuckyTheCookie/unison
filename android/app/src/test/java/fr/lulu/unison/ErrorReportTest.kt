package fr.lulu.unison

import fr.lulu.unison.diag.ErrorReport
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorReportTest {
    @Test
    fun `une adresse du journal ne garde que son serveur`() {
        assertEquals(
            "GET https://example.org/… (401) unison://join/… fin",
            ErrorReport.redact("GET https://user:pw@example.org/key123/search?q=a (401) unison://join?k=secret fin"),
        )
    }
}
