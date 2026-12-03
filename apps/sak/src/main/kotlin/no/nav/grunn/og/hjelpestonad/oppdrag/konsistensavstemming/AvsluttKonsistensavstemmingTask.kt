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
class AvsluttKonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val statusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingAvsluttData> {
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingAvsluttData>) {
        val avsluttData = kontekst.payload
        if (statusService.erAvstemmingFullført(avsluttData.transaksjonId)) return
        statusService.kontrollerAtAlleBatcherErFullført(avsluttData.transaksjonId)
        oppdragClient.konsistensavstem(
            avsluttData.tomForespørsel(),
            sendStartmelding = false,
            sendAvsluttmelding = true,
            transaksjonId = avsluttData.transaksjonId,
        )
        statusService.markerAvstemmingFullført(avsluttData.transaksjonId)
        logger.info("Fullført konsistensavstemming id={}", avsluttData.transaksjonId)
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingAvsluttData>("avsluttKonsistensavstemming")
        private val logger = LoggerFactory.getLogger(AvsluttKonsistensavstemmingTask::class.java)
    }
}
