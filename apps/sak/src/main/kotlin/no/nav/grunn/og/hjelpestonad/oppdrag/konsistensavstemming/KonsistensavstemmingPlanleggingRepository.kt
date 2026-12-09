package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.time.LocalDate

@Repository
class KonsistensavstemmingPlanleggingRepository(
    private val jdbcTemplate: JdbcTemplate,
) {
    /** Transaksjonslåsen serialiserer aktivering og videreføring av kjeden, også før første task finnes. */
    fun hentOgLåsSistePlanlagteAvstemmingsdato(): LocalDate? {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(281027, 1)") { _, _ -> Unit }
        return jdbcTemplate
            .query(
                """
            SELECT MAX(CAST(CAST(payload AS jsonb) ->> 'avstemmingstidspunkt' AS TIMESTAMP)) AS avstemmingstidspunkt
            FROM prosessering_task WHERE type = ?
            """,
                { rad, _ -> rad.getTimestamp("avstemmingstidspunkt")?.toLocalDateTime()?.toLocalDate() },
                LagKonsistensavstemmingsplanTask.TYPE.navn,
            ).single()
    }
}
