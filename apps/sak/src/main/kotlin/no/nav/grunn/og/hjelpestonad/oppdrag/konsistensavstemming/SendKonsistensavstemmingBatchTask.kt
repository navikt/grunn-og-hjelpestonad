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
) : TaskStep<KonsistensavstemmingBatchTaskData> {
    private val logger = LoggerFactory.getLogger(SendKonsistensavstemmingBatchTask::class.java)
    override val type = TYPE

    // Undersøk usikker leveringsstatus før manuell omkjøring. Reaper kan fortsatt gjenopprette etter krasj, se ADR-0019.
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingBatchTaskData>) {
        val konsistensavstemmingBatchData = kontekst.payload
        val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForSending(konsistensavstemmingBatchData)
        if (batchstatus == KonsistensavstemmingBatchStatus.FULLFØRT) return
        val konsistensavstemmingRequest = konsistensavstemmingStatusService.hentAvstemmingsgrunnlag(konsistensavstemmingBatchData)
        oppdragClient.konsistensavstem(
            konsistensavstemmingRequest,
            sendStartmelding = false,
            sendAvsluttmelding = false,
            transaksjonId = konsistensavstemmingBatchData.transaksjonId,
        )
        val erAlleBatcherFullført = konsistensavstemmingStatusService.fullførBatch(konsistensavstemmingBatchData)
        if (erAlleBatcherFullført) {
            kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), KonsistensavstemmingAvsluttData(konsistensavstemmingBatchData.transaksjonId))
        }
        logger.info(
            "Sendt konsistensavstemming id=${konsistensavstemmingBatchData.transaksjonId} " +
                "batchnummer=${konsistensavstemmingBatchData.batchnummer} " +
                "antallOppdrag=${konsistensavstemmingRequest.utbetalingsoppdrag.size}",
        )
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingBatchTaskData>("konsistensavstemming")
    }
}
