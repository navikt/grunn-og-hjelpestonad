package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpFagsystem
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Duration

@Service
class AvsluttKonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
    private val konsistensavstemmingPlanleggingService: KonsistensavstemmingPlanleggingService,
) : TaskStep<KonsistensavstemmingAvsluttData> {
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingAvsluttData>) {
        val konsistensavstemmingAvsluttData = kontekst.payload
        val avstemmingsstatus = konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(konsistensavstemmingAvsluttData.transaksjonId)
        if (avstemmingsstatus == KonsistensavstemmingStatus.FULLFØRT) return
        konsistensavstemmingStatusService.kontrollerAtAlleBatcherErFullført(konsistensavstemmingAvsluttData.transaksjonId)
        oppdragClient.konsistensavstem(
            konsistensavstemmingAvsluttData.tilTomForespørsel(),
            sendStartmelding = false,
            sendAvsluttmelding = true,
            transaksjonId = konsistensavstemmingAvsluttData.transaksjonId,
        )
        konsistensavstemmingStatusService.markerAvstemmingFullført(konsistensavstemmingAvsluttData.transaksjonId)
        konsistensavstemmingPlanleggingService.opprettNesteKjøring(konsistensavstemmingAvsluttData.avstemmingstidspunkt.toLocalDate())
        logger.info("Fullført konsistensavstemming id=${konsistensavstemmingAvsluttData.transaksjonId}")
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingAvsluttData>("avsluttKonsistensavstemming")
        private val logger = LoggerFactory.getLogger(AvsluttKonsistensavstemmingTask::class.java)
    }
}

data class KonsistensavstemmingAvsluttData(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
) {
    internal fun tilTomForespørsel() = KonsistensavstemmingRequest(GrunnOgHjelpFagsystem.IT28.kode, emptyList(), avstemmingstidspunkt)
}
