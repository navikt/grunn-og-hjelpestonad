package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import kotlin.time.Duration

@Service
class StartKonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val statusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingStartdata> {
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingStartdata>) {
        val startdata = kontekst.payload
        if (statusService.erStartet(startdata.transaksjonId)) return
        oppdragClient.konsistensavstem(
            startdata.tomForespørsel(),
            sendStartmelding = true,
            sendAvsluttmelding = false,
            transaksjonId = startdata.transaksjonId,
        )
        statusService.markerStartet(startdata.transaksjonId)
        startdata.behandlingIderPerBatch.forEach { batch ->
            kontekst.opprettNesteTask(
                ForberedKonsistensavstemmingBatchTask.TYPE,
                KonsistensavstemmingBatchData(startdata.transaksjonId, startdata.avstemmingstidspunkt, batch.key, batch.value),
            )
        }
        if (startdata.behandlingIderPerBatch.isEmpty()) {
            kontekst.opprettNesteTask(AvsluttKonsistensavstemmingTask.TYPE, startdata.avsluttData())
        }
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingStartdata>("startKonsistensavstemming")
    }
}
