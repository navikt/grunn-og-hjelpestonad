package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(propagation = Propagation.MANDATORY)
class KonsistensavstemmingStatusService(
    private val konsistensavstemmingStatusRepository: KonsistensavstemmingStatusRepository,
) {
    fun hentOgLåsAvstemmingsstatus(transaksjonId: UUID): KonsistensavstemmingStatus = konsistensavstemmingStatusRepository.hentOgLåsAvstemming(transaksjonId)

    fun hentAvstemmingstidspunkt(transaksjonId: UUID) = konsistensavstemmingStatusRepository.hentAvstemmingstidspunkt(transaksjonId)

    fun hentBatchnumre(transaksjonId: UUID) = konsistensavstemmingStatusRepository.hentBatchnumre(transaksjonId)

    fun markerStartet(transaksjonId: UUID) = konsistensavstemmingStatusRepository.oppdaterAvstemming(transaksjonId, KonsistensavstemmingStatus.STARTET)

    fun hentOgLåsBatchstatusForKlargjøring(batch: ForberedKonsistensavstemmingBatchTaskData): KonsistensavstemmingBatchStatus {
        konsistensavstemmingStatusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        return konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)
    }

    fun setKonsistensavstemmingBatchTilKlargjort(
        batch: ForberedKonsistensavstemmingBatchTaskData,
        konsistensavstemmingRequest: KonsistensavstemmingRequest,
    ) = konsistensavstemmingStatusRepository.setKonsistensavstemmingBatchTilKlargjort(batch, konsistensavstemmingRequest)

    fun hentAvstemmingsgrunnlag(batch: ForberedKonsistensavstemmingBatchTaskData) = konsistensavstemmingStatusRepository.hentAvstemmingsgrunnlag(batch)

    // Låsen holdes gjennom sendingen. Mottakerens mellomlagring får dermed én datasending om gangen.
    fun hentOgLåsBatchstatusForSending(batch: ForberedKonsistensavstemmingBatchTaskData): KonsistensavstemmingBatchStatus {
        val avstemmingsstatus = konsistensavstemmingStatusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        check(avstemmingsstatus != KonsistensavstemmingStatus.OPPRETTET) { "Konsistensavstemming er ikke startet" }
        val batchstatus = konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)
        check(batchstatus != KonsistensavstemmingBatchStatus.OPPRETTET) { "Avstemmingsbatchen er ikke klargjort" }
        return batchstatus
    }

    fun fullførBatch(batch: ForberedKonsistensavstemmingBatchTaskData): Boolean {
        konsistensavstemmingStatusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        konsistensavstemmingStatusRepository.fullførBatch(batch)
        return konsistensavstemmingStatusRepository.erAlleBatcherFullført(batch.transaksjonId)
    }

    fun kontrollerAtAlleBatcherErFullført(transaksjonId: UUID) {
        check(konsistensavstemmingStatusRepository.erAlleBatcherFullført(transaksjonId)) { "Konsistensavstemming har batcher som ikke er fullført" }
    }

    fun markerAvstemmingFullført(transaksjonId: UUID) = konsistensavstemmingStatusRepository.oppdaterAvstemming(transaksjonId, KonsistensavstemmingStatus.FULLFØRT)
}
