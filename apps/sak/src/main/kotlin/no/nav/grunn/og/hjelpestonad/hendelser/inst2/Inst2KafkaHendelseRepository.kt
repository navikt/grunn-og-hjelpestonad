package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class Inst2KafkaHendelseRepository(
    private val namedParameterJdbcTemplate: NamedParameterJdbcTemplate,
) {
    /**
     * Lagrer at hendelsen er behandlet for fagsaken. Returnerer `false` når den er lagret fra før, altså når meldingen
     * er lest på nytt. `ON CONFLICT DO NOTHING` gjør at en duplikat ikke kaster og ruller tilbake transaksjonen.
     */
    fun lagreHvisNy(
        hendelseId: Long,
        fagsakId: UUID,
    ): Boolean {
        val antallNyeRader =
            namedParameterJdbcTemplate.update(
                "INSERT INTO inst2_hendelse (hendelse_id, fagsak_id) VALUES (:hendelseId, :fagsakId) ON CONFLICT DO NOTHING",
                mapOf("hendelseId" to hendelseId, "fagsakId" to fagsakId),
            )
        return antallNyeRader == 1
    }
}
