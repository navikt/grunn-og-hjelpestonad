package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.util.UUID

enum class KonsistensavstemmingStatus { OPPRETTET, STARTET, FULLFØRT }

enum class KonsistensavstemmingBatchStatus { OPPRETTET, KLARGJORT, FULLFØRT }

@Repository
class KonsistensavstemmingStatusRepository(
    private val jdbcTemplate: NamedParameterJdbcTemplate,
) {
    fun opprett(konsistensavstemmingsplan: Konsistensavstemmingsplan) {
        jdbcTemplate.update(
            "INSERT INTO konsistensavstemming (transaksjon_id, antall_batcher) VALUES (:transaksjonId, :antallBatcher)",
            mapOf("transaksjonId" to konsistensavstemmingsplan.transaksjonId, "antallBatcher" to konsistensavstemmingsplan.behandlingIderPerBatch.size),
        )
        konsistensavstemmingsplan.behandlingIderPerBatch.keys.forEach { batchnummer ->
            jdbcTemplate.update(
                "INSERT INTO konsistensavstemming_batch (transaksjon_id, batchnummer) VALUES (:transaksjonId, :batchnummer)",
                mapOf("transaksjonId" to konsistensavstemmingsplan.transaksjonId, "batchnummer" to batchnummer),
            )
        }
    }

    fun erAvstemmingOpprettet(transaksjonId: UUID): Boolean =
        jdbcTemplate.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM konsistensavstemming WHERE transaksjon_id = :transaksjonId)",
            mapOf("transaksjonId" to transaksjonId),
            Boolean::class.java,
        ) == true

    fun hentOgLåsAvstemming(transaksjonId: UUID): KonsistensavstemmingStatus =
        jdbcTemplate
            .query(
                "SELECT status FROM konsistensavstemming WHERE transaksjon_id = :transaksjonId FOR UPDATE",
                mapOf("transaksjonId" to transaksjonId),
            ) { rad, _ -> KonsistensavstemmingStatus.valueOf(rad.getString("status")) }
            .single()

    fun hentOgLåsBatch(batch: KonsistensavstemmingBatchData): KonsistensavstemmingBatchStatus =
        jdbcTemplate
            .query(
                "SELECT status FROM konsistensavstemming_batch WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer FOR UPDATE",
                mapOf("transaksjonId" to batch.transaksjonId, "batchnummer" to batch.batchnummer),
            ) { rad, _ -> KonsistensavstemmingBatchStatus.valueOf(rad.getString("status")) }
            .single()

    fun oppdaterAvstemming(
        transaksjonId: UUID,
        status: KonsistensavstemmingStatus,
    ) {
        check(
            jdbcTemplate.update(
                "UPDATE konsistensavstemming SET status = :status, endret_tid = LOCALTIMESTAMP WHERE transaksjon_id = :transaksjonId",
                mapOf("transaksjonId" to transaksjonId, "status" to status.name),
            ) == 1,
        ) { "Mangler konsistensavstemming id=$transaksjonId" }
    }

    fun oppdaterBatch(
        batch: KonsistensavstemmingBatchData,
        status: KonsistensavstemmingBatchStatus,
    ) {
        check(
            jdbcTemplate.update(
                "UPDATE konsistensavstemming_batch SET status = :status, endret_tid = LOCALTIMESTAMP WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer",
                mapOf("transaksjonId" to batch.transaksjonId, "batchnummer" to batch.batchnummer, "status" to status.name),
            ) == 1,
        ) { "Mangler konsistensavstemmingsbatch id=${batch.transaksjonId} batchnummer=${batch.batchnummer}" }
    }

    fun erAlleBatcherFullført(transaksjonId: UUID): Boolean =
        jdbcTemplate.queryForObject(
            """
            SELECT antall_batcher = (
                SELECT COUNT(*) FROM konsistensavstemming_batch
                WHERE transaksjon_id = :transaksjonId AND status = 'FULLFØRT'
            ) FROM konsistensavstemming WHERE transaksjon_id = :transaksjonId
            """,
            mapOf("transaksjonId" to transaksjonId),
            Boolean::class.java,
        ) == true
}
