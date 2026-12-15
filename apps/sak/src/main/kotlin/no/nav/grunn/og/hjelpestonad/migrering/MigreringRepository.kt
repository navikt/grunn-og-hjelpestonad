package no.nav.grunn.og.hjelpestonad.migrering

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import tools.jackson.module.kotlin.jacksonObjectMapper
import tools.jackson.module.kotlin.readValue
import java.sql.ResultSet

@Repository
class MigreringRepository(
    private val jdbcTemplate: NamedParameterJdbcTemplate,
) {
    private val migreringMapper = jacksonObjectMapper()

    fun finnStartet(personident: String): Migrering? =
        jdbcTemplate
            .query(
                "SELECT * FROM migrering WHERE personident = :personident AND status = 'STARTET'",
                mapOf("personident" to personident),
                ::tilMigrering,
            ).singleOrNull()

    fun lagreAvvist(migrering: Migrering) {
        jdbcTemplate.update(
            """INSERT INTO migrering (id, personident, status, blokkeringer, opprettet_av)
                VALUES (:id, :personident, :status, CAST(:blokkeringer AS jsonb), :opprettetAv)""",
            parametre(migrering),
        )
    }

    /** En samtidig transaksjon kan ha startet migrering etter at vi validerte. */
    fun lagreStartetHvisLedig(migrering: Migrering): Boolean =
        jdbcTemplate.update(
            """INSERT INTO migrering (id, personident, status, blokkeringer, opprettet_av)
                VALUES (:id, :personident, :status, CAST(:blokkeringer AS jsonb), :opprettetAv)
                ON CONFLICT (personident) WHERE status = 'STARTET' DO NOTHING""",
            parametre(migrering),
        ) == 1

    private fun parametre(migrering: Migrering): MapSqlParameterSource =
        MapSqlParameterSource()
            .addValue("id", migrering.id)
            .addValue("personident", migrering.personident)
            .addValue("status", migrering.status.name)
            .addValue("blokkeringer", migreringMapper.writeValueAsString(migrering.blokkeringer))
            .addValue("opprettetAv", migrering.opprettetAv)

    private fun tilMigrering(
        resultSet: ResultSet,
        @Suppress("UNUSED_PARAMETER") radnummer: Int,
    ): Migrering =
        Migrering(
            id = resultSet.getObject("id", java.util.UUID::class.java),
            personident = resultSet.getString("personident"),
            status = MigreringStatus.valueOf(resultSet.getString("status")),
            blokkeringer = migreringMapper.readValue<List<MigreringBlokkering>>(resultSet.getString("blokkeringer")).toSet(),
            opprettetAv = resultSet.getString("opprettet_av"),
        )
}
