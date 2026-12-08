package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import kotlin.time.Duration

@Service
class SendKonsistensavstemmingBatchTask(
    private val oppdragClient: OppdragClient,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingTaskData> {
    override val type = TYPE

    // Undersøk usikker leveringsstatus før manuell omkjøring. Reaper kan fortsatt gjenopprette etter krasj, se ADR-0019.
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingTaskData>) {
        val konsistensavstemmingTaskData = kontekst.payload
        val batch = konsistensavstemmingTaskData.batch
        val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForSending(batch)
        if (batchstatus == KonsistensavstemmingBatchStatus.FULLFØRT) return
        oppdragClient.konsistensavstem(
            konsistensavstemmingTaskData.konsistensavstemmingRequest,
            sendStartmelding = false,
            sendAvsluttmelding = false,
            transaksjonId = batch.transaksjonId,
        )
        val erAlleBatcherFullført = konsistensavstemmingStatusService.fullførBatch(batch)
        if (erAlleBatcherFullført) { // Vurder hvor den kan legges
            kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), batch.tilAvsluttData())
        }
        logger.info(
            "Sendt konsistensavstemming id={} batchnummer={} antallOppdrag={}",
            batch.transaksjonId,
            konsistensavstemmingTaskData.batch.batchnummer,
            konsistensavstemmingTaskData.konsistensavstemmingRequest.utbetalingsoppdrag.size,
        )
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingTaskData>("konsistensavstemming")
        private val logger = LoggerFactory.getLogger(SendKonsistensavstemmingBatchTask::class.java)
    }
}
