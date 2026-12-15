package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.LocalDate

@Repository
class KonsistensavstemmingPlanleggingRepository(
    private val jdbcTemplate: JdbcTemplate,
) {
    fun hentSistePlanlagteAvstemmingsdato(): LocalDate? =
        jdbcTemplate
            .query(
                """
                SELECT MAX(CAST(CAST(payload AS jsonb) ->> 'avstemmingstidspunkt' AS TIMESTAMP)) AS avstemmingstidspunkt
                FROM prosessering_task WHERE type = ?
                """,
                { rad, _ -> rad.getTimestamp("avstemmingstidspunkt")?.toLocalDateTime()?.toLocalDate() },
                LagKonsistensavstemmingsplanTask.TYPE.navn,
            ).single()
}
