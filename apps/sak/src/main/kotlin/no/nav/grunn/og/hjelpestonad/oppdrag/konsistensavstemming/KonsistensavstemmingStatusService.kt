package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(propagation = Propagation.MANDATORY)
class KonsistensavstemmingStatusService(
    private val statusRepository: KonsistensavstemmingStatusRepository,
) {
    fun erStartet(transaksjonId: UUID): Boolean = statusRepository.hentOgLåsAvstemming(transaksjonId) != KonsistensavstemmingStatus.OPPRETTET

    fun markerStartet(transaksjonId: UUID) = statusRepository.oppdaterAvstemming(transaksjonId, KonsistensavstemmingStatus.STARTET)

    fun erBatchKlargjort(batch: KonsistensavstemmingBatchData): Boolean {
        statusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        return statusRepository.hentOgLåsBatch(batch) != KonsistensavstemmingBatchStatus.OPPRETTET
    }

    fun markerBatchKlargjort(batch: KonsistensavstemmingBatchData) = statusRepository.oppdaterBatch(batch, KonsistensavstemmingBatchStatus.KLARGJORT)

    // Låsen holdes gjennom sendingen. Mottakerens mellomlagring får dermed én datasending om gangen.
    fun erBatchFullført(batch: KonsistensavstemmingBatchData): Boolean {
        val avstemmingsstatus = statusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        check(avstemmingsstatus != KonsistensavstemmingStatus.OPPRETTET) { "Konsistensavstemming er ikke startet" }
        val batchstatus = statusRepository.hentOgLåsBatch(batch)
        check(batchstatus != KonsistensavstemmingBatchStatus.OPPRETTET) { "Avstemmingsbatchen er ikke klargjort" }
        return batchstatus == KonsistensavstemmingBatchStatus.FULLFØRT
    }

    fun fullførBatch(batch: KonsistensavstemmingBatchData): Boolean {
        statusRepository.hentOgLåsAvstemming(batch.transaksjonId)
        statusRepository.oppdaterBatch(batch, KonsistensavstemmingBatchStatus.FULLFØRT)
        return statusRepository.erAlleBatcherFullført(batch.transaksjonId)
    }

    fun erAvstemmingFullført(transaksjonId: UUID): Boolean = statusRepository.hentOgLåsAvstemming(transaksjonId) == KonsistensavstemmingStatus.FULLFØRT

    fun kontrollerAtAlleBatcherErFullført(transaksjonId: UUID) {
        check(statusRepository.erAlleBatcherFullført(transaksjonId)) { "Konsistensavstemming har batcher som ikke er fullført" }
    }

    fun markerAvstemmingFullført(transaksjonId: UUID) = statusRepository.oppdaterAvstemming(transaksjonId, KonsistensavstemmingStatus.FULLFØRT)
}
