package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.jdbc.support.SqlArrayValue
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper
import java.time.LocalDateTime
import java.util.UUID

enum class KonsistensavstemmingStatus { OPPRETTET, STARTET, FULLFØRT }

enum class KonsistensavstemmingBatchStatus { OPPRETTET, KLARGJORT, FULLFØRT }

@Repository
class KonsistensavstemmingStatusRepository(
    private val jdbcTemplate: NamedParameterJdbcTemplate,
    private val objectMapper: ObjectMapper,
) {
    fun opprett(konsistensavstemmingsplan: Konsistensavstemmingsplan) {
        jdbcTemplate.update(
            """
            INSERT INTO konsistensavstemming (transaksjon_id, antall_batcher, avstemmingstidspunkt)
            VALUES (:transaksjonId, :antallBatcher, :avstemmingstidspunkt)
            """,
            mapOf(
                "transaksjonId" to konsistensavstemmingsplan.transaksjonId,
                "antallBatcher" to konsistensavstemmingsplan.behandlingIderPerBatch.size,
                "avstemmingstidspunkt" to konsistensavstemmingsplan.avstemmingstidspunkt,
            ),
        )
        konsistensavstemmingsplan.behandlingIderPerBatch.forEach { batchMedBehandlingIder ->
            jdbcTemplate.update(
                """
                INSERT INTO konsistensavstemming_batch (transaksjon_id, batchnummer, behandling_ider)
                VALUES (:transaksjonId, :batchnummer, :behandlingIder)
                """,
                mapOf(
                    "transaksjonId" to konsistensavstemmingsplan.transaksjonId,
                    "batchnummer" to batchMedBehandlingIder.key,
                    "behandlingIder" to SqlArrayValue("uuid", *batchMedBehandlingIder.value.toTypedArray()),
                ),
            )
        }
    }

    fun hentAvstemmingstidspunkt(transaksjonId: UUID): LocalDateTime =
        jdbcTemplate
            .query(
                "SELECT avstemmingstidspunkt FROM konsistensavstemming WHERE transaksjon_id = :transaksjonId",
                mapOf("transaksjonId" to transaksjonId),
            ) { rad, _ -> rad.getObject("avstemmingstidspunkt", LocalDateTime::class.java) }
            .single()

    fun hentBatchnumre(transaksjonId: UUID): List<Int> =
        jdbcTemplate.query(
            "SELECT batchnummer FROM konsistensavstemming_batch WHERE transaksjon_id = :transaksjonId ORDER BY batchnummer",
            mapOf("transaksjonId" to transaksjonId),
        ) { rad, _ -> rad.getInt("batchnummer") }

    fun hentBehandlingIder(batch: ForberedKonsistensavstemmingBatchTaskData): List<UUID> =
        jdbcTemplate
            .query(
                """
                SELECT behandling_ider FROM konsistensavstemming_batch
                WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer
                """,
                mapOf("transaksjonId" to batch.transaksjonId, "batchnummer" to batch.batchnummer),
            ) { rad, _ ->
                val behandlingIder = rad.getArray("behandling_ider")
                try {
                    (behandlingIder.array as Array<*>).map { it as UUID }
                } finally {
                    behandlingIder.free()
                }
            }.single()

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

    fun hentOgLåsBatch(batch: ForberedKonsistensavstemmingBatchTaskData): KonsistensavstemmingBatchStatus =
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

    fun hentAvstemmingsgrunnlag(batch: ForberedKonsistensavstemmingBatchTaskData): KonsistensavstemmingRequest =
        checkNotNull(
            jdbcTemplate
                .query(
                    """
                    SELECT avstemmingsgrunnlag FROM konsistensavstemming_batch
                    WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer
                    """,
                    mapOf("transaksjonId" to batch.transaksjonId, "batchnummer" to batch.batchnummer),
                ) { rad, _ -> rad.getString("avstemmingsgrunnlag") }
                .singleOrNull(),
        ) { "Mangler avstemmingsgrunnlag id=${batch.transaksjonId} batchnummer=${batch.batchnummer}" }
            .let { objectMapper.readValue(it, KonsistensavstemmingRequest::class.java) }

    fun setKonsistensavstemmingBatchTilKlargjort(
        batch: ForberedKonsistensavstemmingBatchTaskData,
        konsistensavstemmingRequest: KonsistensavstemmingRequest,
    ) {
        check(
            jdbcTemplate.update(
                """
                UPDATE konsistensavstemming_batch
                SET status = 'KLARGJORT', avstemmingsgrunnlag = CAST(:avstemmingsgrunnlag AS JSONB), endret_tid = LOCALTIMESTAMP
                WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer
                """,
                mapOf(
                    "transaksjonId" to batch.transaksjonId,
                    "batchnummer" to batch.batchnummer,
                    "avstemmingsgrunnlag" to objectMapper.writeValueAsString(konsistensavstemmingRequest),
                ),
            ) == 1,
        ) { "Mangler konsistensavstemmingsbatch id=${batch.transaksjonId} batchnummer=${batch.batchnummer}" }
    }

    fun fullførBatch(batch: ForberedKonsistensavstemmingBatchTaskData) {
        check(
            jdbcTemplate.update(
                """
                UPDATE konsistensavstemming_batch
                SET status = 'FULLFØRT', avstemmingsgrunnlag = NULL, endret_tid = LOCALTIMESTAMP
                WHERE transaksjon_id = :transaksjonId AND batchnummer = :batchnummer
                """,
                mapOf("transaksjonId" to batch.transaksjonId, "batchnummer" to batch.batchnummer),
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
