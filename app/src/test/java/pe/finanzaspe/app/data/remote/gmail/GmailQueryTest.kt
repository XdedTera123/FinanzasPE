package pe.finanzaspe.app.data.remote.gmail

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class GmailQueryTest {
    private fun source(start: Long?) = GmailRemoteDataSource(
        GmailApiClient(), GmailMessageMapper(GmailMimeDecoder()), startDate = { start }
    )

    @Test
    fun usesStartDateWhenSet() {
        val start = LocalDate.of(2026, 12, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(
            "after:${start / 1000} -in:spam -in:trash from:notificaciones@notificacionesbcp.com.pe",
            source(start).buildBcpCandidateQuery(90)
        )
    }

    @Test
    fun usesLastNinetyDaysByDefault() {
        assertEquals(
            "newer_than:90d -in:spam -in:trash from:notificaciones@notificacionesbcp.com.pe",
            source(null).buildBcpCandidateQuery(90)
        )
    }
}
