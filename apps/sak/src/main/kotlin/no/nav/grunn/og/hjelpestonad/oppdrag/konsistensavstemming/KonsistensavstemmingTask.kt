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
class KonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val statusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingTaskData> {
    override val type = TYPE

    // Undersøk usikker leveringsstatus før manuell omkjøring. Reaper kan fortsatt gjenopprette etter krasj, se ADR-0019.
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingTaskData>) {
        val konsistensavstemmingTaskData = kontekst.payload
        val batch = konsistensavstemmingTaskData.batch
        if (statusService.erBatchFullført(batch)) return
        oppdragClient.konsistensavstem(
            konsistensavstemmingTaskData.konsistensavstemmingRequest,
            sendStartmelding = false,
            sendAvsluttmelding = false,
            transaksjonId = batch.transaksjonId,
        )
        if (statusService.fullførBatch(batch)) {
            kontekst.opprettNesteTask(AvsluttKonsistensavstemmingTask.TYPE, batch.avsluttData())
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
        private val logger = LoggerFactory.getLogger(KonsistensavstemmingTask::class.java)
    }
}
